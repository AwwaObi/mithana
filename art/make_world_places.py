"""Writes app/src/main/assets/places/world.json: the cities outside Saudi Arabia for the city list,
with their names in the app's languages, country, coordinates, time zone and population.

Source: Wikidata (CC0), queried live:
  - every capital of a country;
  - every city of 1,000,000 people or more;
  - in the member states of the Organisation of Islamic Cooperation (Q47543), every city of
    250,000 people or more.
The time zone is the city's own IANA zone on Wikidata (P421 → P6687) where it has one, else its
country's when the country has a single zone. Cities without either are left out.

    python art/make_world_places.py
"""
import json
import os
import re
import sys
import time
import urllib.parse
import urllib.request

LANGS = {"ar": "ar", "en": "en", "ur": "ur", "in": "id", "tr": "tr", "fr": "fr", "ms": "ms"}
UA = "MithanaPlacesBuild/1.0 (prayer-times app city list)"


_last = [0.0]


def sparql(q):
    """One query, POSTed (long VALUES lists), at most one a minute (the service's current limit)."""
    import hashlib
    cache = os.path.join(os.path.dirname(os.path.abspath(__file__)), ".wd-cache", hashlib.sha1(q.encode()).hexdigest() + ".json")
    if os.path.exists(cache):
        return json.load(open(cache, encoding="utf-8"))
    data = urllib.parse.urlencode({"query": q, "format": "json"}).encode()
    for attempt in range(6):
        wait = 62 - (time.time() - _last[0])
        if wait > 0:
            time.sleep(wait)
        _last[0] = time.time()
        try:
            req = urllib.request.Request("https://query.wikidata.org/sparql", data=data,
                                         headers={"User-Agent": UA, "Accept": "application/sparql-results+json"})
            with urllib.request.urlopen(req, timeout=180) as r:
                rows = json.load(r)["results"]["bindings"]
            os.makedirs(os.path.dirname(cache), exist_ok=True)
            json.dump(rows, open(cache, "w", encoding="utf-8"))
            return rows
        except Exception as e:  # rate limits and timeouts: wait and retry
            print("retry", attempt, e, file=sys.stderr)
    raise SystemExit("query failed")


CITY = "?city wdt:P31/wdt:P279* wd:Q515 ."
BASE = """
SELECT ?city ?country (MAX(?pop) AS ?population) (SAMPLE(?coord) AS ?c) WHERE {
  %s
}
GROUP BY ?city ?country
"""
sets = {
    "capitals": BASE % "?country wdt:P31 wd:Q6256 ; wdt:P36 ?city . FILTER NOT EXISTS { ?country wdt:P576 ?end } ?city wdt:P625 ?coord . OPTIONAL { ?city wdt:P1082 ?pop }",
    "big": BASE % ("?city wdt:P1082 ?pop . FILTER(?pop >= 1000000) " + CITY + " ?city wdt:P17 ?country ; wdt:P625 ?coord . ?country wdt:P31 wd:Q6256 . FILTER NOT EXISTS { ?country wdt:P576 ?end }"),
    "oic": BASE % ("?country wdt:P463 wd:Q47543 ; wdt:P31 wd:Q6256 . ?city wdt:P17 ?country ; wdt:P1082 ?pop . FILTER(?pop >= 250000) " + CITY + " ?city wdt:P625 ?coord ."),
}

cities, oic_countries = {}, set()
for name, q in sets.items():
    rows = sparql(q)
    print(name, len(rows), file=sys.stderr)
    for b in rows:
        qid = b["city"]["value"].rsplit("/", 1)[1]
        country = b["country"]["value"].rsplit("/", 1)[1]
        if country == "Q851":  # Saudi Arabia: its own governorate list
            continue
        if name == "oic":
            oic_countries.add(country)
        pop = int(float(b.get("population", {}).get("value", "0") or 0))
        lng, lat = re.match(r"Point\(([-\d.eE]+) ([-\d.eE]+)\)", b["c"]["value"]).groups()
        old = cities.get(qid)
        if old is None or pop > old["pop"]:
            cities[qid] = {"country": country, "pop": pop, "capital": name == "capitals" or (old or {}).get("capital", False),
                           "lat": round(float(lat), 4), "lng": round(float(lng), 4)}
        elif name == "capitals":
            old["capital"] = True

# Elsewhere than the OIC countries, the capital and the ten biggest cities are enough.
MAX_OTHER = 10
by_c = {}
for qid, c in cities.items():
    by_c.setdefault(c["country"], []).append((qid, c))
for country, cs in by_c.items():
    if country in oic_countries:
        continue
    cs.sort(key=lambda x: -x[1]["pop"])
    for qid, c in cs[MAX_OTHER:]:
        if not c["capital"]:
            del cities[qid]



def values(ids):
    return " ".join("wd:" + i for i in ids)


def chunks(xs, n):
    xs = list(xs)
    for i in range(0, len(xs), n):
        yield xs[i:i + n]


def labels(ids):
    out = {}
    for part in chunks(ids, 500):
        rows = sparql("SELECT ?i ?l WHERE { VALUES ?i { %s } ?i rdfs:label ?l . FILTER(lang(?l) IN (%s)) }"
                      % (values(part), ",".join('"%s"' % w for w in LANGS.values())))
        for b in rows:
            out.setdefault(b["i"]["value"].rsplit("/", 1)[1], {})[b["l"]["xml:lang"]] = b["l"]["value"]

    return out


def zones(ids):
    out = {}
    for part in chunks(ids, 500):
        rows = sparql("SELECT ?i ?z WHERE { VALUES ?i { %s } ?i wdt:P421 ?tz . ?tz wdt:P6687 ?z . }" % values(part))
        for b in rows:
            out.setdefault(b["i"]["value"].rsplit("/", 1)[1], set()).add(b["z"]["value"])

    return out


countries = {c["country"] for c in cities.values()}
city_labels, country_labels = labels(cities.keys()), labels(countries)
city_zones, country_zones = zones(cities.keys()), zones(countries)

iso = {b["i"]["value"].rsplit("/", 1)[1]: b["c"]["value"] for b in
       sparql("SELECT ?i ?c WHERE { VALUES ?i { %s } ?i wdt:P297 ?c . }" % values(countries))}

# IANA's zone.tab: each country's zones with the place each is named after. A city with no zone
# of its own on Wikidata takes its country's zone nearest to it (exact for one-zone countries).
tab = os.path.join(os.path.dirname(os.path.abspath(__file__)), ".wd-cache", "zone.tab")
if not os.path.exists(tab):
    urllib.request.urlretrieve("https://raw.githubusercontent.com/eggert/tz/main/zone.tab", tab)


def iso6709(s):
    m = re.match(r"([+-]\d+)([+-]\d+)", s)
    def deg(x, width):
        sign = -1 if x[0] == "-" else 1
        d = x[1:]
        return sign * (int(d[:width]) + int(d[width:width + 2]) / 60)
    return deg(m.group(1), 2), deg(m.group(2), 3)


by_country = {}
for line in open(tab, encoding="utf-8"):
    if line.startswith("#") or not line.strip():
        continue
    cc, coord, zone = line.split("\t")[:3]
    by_country.setdefault(cc, []).append((iso6709(coord), zone.strip()))


def nearest_zone(country, lat, lng):
    import math
    zs = by_country.get(iso.get(country, ""), [])
    if not zs:
        return set()
    def dist(p):
        (a, b), _ = p
        return (a - lat) ** 2 + ((b - lng) * math.cos(math.radians(lat))) ** 2
    return {min(zs, key=dist)[1]}


# Cities whose own zone Wikidata lacks and whose nearest zone.tab place is across a zone line.
ZONE_FIXES = {
    "Goiânia": "America/Sao_Paulo",
    "Calgary": "America/Edmonton",
    "Kananga": "Africa/Lubumbashi",
    "Kisangani": "Africa/Lubumbashi",
    "Tshikapa": "Africa/Lubumbashi",
    "Ambon": "Asia/Jayapura",
    "Kazan": "Europe/Moscow",
    "Nizhny Novgorod": "Europe/Moscow",
    "Odesa": "Europe/Kiev",
    "Kyiv": "Europe/Kiev",  # the older name: phones before 2022 know no Europe/Kyiv
    "Kharkiv": "Europe/Kiev",
    "Ciudad Juárez": "America/Denver",  # the same clock; its own zone is as new
    "El Paso–Juárez": "America/Denver",
    "Dallas": "America/Chicago",
}

out, dropped = [], []
for qid, c in cities.items():
    # The city's own zone when Wikidata gives exactly one, else the country's nearest from zone.tab.
    z = city_zones.get(qid) or set()
    if len(z) != 1:
        z = nearest_zone(c["country"], c["lat"], c["lng"])
    names = {k: city_labels.get(qid, {}).get(w) for k, w in LANGS.items()}
    if names["en"] in ZONE_FIXES:
        z = {ZONE_FIXES[names["en"]]}
    if len(z) != 1 or not names["en"]:
        dropped.append(names["en"] or qid)
        continue
    cn = {k: country_labels.get(c["country"], {}).get(w) for k, w in LANGS.items()}
    out.append({
        "name": {k: v for k, v in names.items() if v},
        "country": {k: v for k, v in cn.items() if v},
        "cc": c["country"], "lat": c["lat"], "lng": c["lng"], "zone": next(iter(z)), "pop": c["pop"],
    })

out.sort(key=lambda x: (x["country"].get("en", ""), -x["pop"]))
dest = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "assets", "places")
os.makedirs(dest, exist_ok=True)
with open(os.path.join(dest, "world.json"), "w", encoding="utf-8", newline="\n") as f:
    json.dump(out, f, ensure_ascii=False, separators=(",", ":"))
print(len(out), "cities;", len(dropped), "without a single time zone:", ", ".join(sorted(dropped)[:60]), file=sys.stderr)
