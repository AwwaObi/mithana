"""Build app cards from the reference's example rows. Requires PyMuPDF."""

import argparse
import json
from pathlib import Path

import pymupdf


def spans(page):
    for block in page.get_text("rawdict")["blocks"]:
        for line in block.get("lines", []):
            for span in line["spans"]:
                chars = [char for char in span["chars"] if not char["c"].isspace()]
                if not chars:
                    continue
                box = pymupdf.Rect(chars[0]["bbox"])
                for char in chars[1:]:
                    box |= pymupdf.Rect(char["bbox"])
                text = "".join(char["c"] for char in chars)
                if not 34 < box.y0 < 805:
                    continue
                if box.y0 > 785 and text.isdecimal() and 260 < box.x0 < 320:
                    continue
                yield box


def save_clip(page, boxes, output, name, top, bottom, x_min=0, x_max=595.32):
    clip = pymupdf.Rect(
        max(x_min, min(box.x0 for box in boxes) - 3),
        max(top, min(box.y0 for box in boxes) - 1),
        min(x_max, max(box.x1 for box in boxes) + 3),
        min(bottom, max(box.y1 for box in boxes) + 1),
    )
    page.get_pixmap(matrix=pymupdf.Matrix(1.8, 1.8), clip=clip, alpha=False).save(output / name)
    return name


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("pdf", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    catalog = []
    with pymupdf.open(args.pdf) as document:
        for index in range(2, len(document)):
            page = document[index]
            boxes = list(spans(page))
            if not boxes:
                raise ValueError(f"No example text on PDF page {index + 1}")
            top = min(box.y0 for box in boxes) - 2
            bottom = max(box.y1 for box in boxes) + 2
            drawings = [item["rect"] for item in page.get_drawings()]
            rules = sorted({round(rect.y0, 1) for rect in drawings
                            if rect.width > 250 and rect.height < 2 and 45 < rect.x0 < 70
                            and top < rect.y0 < bottom})
            if not rules:
                # Prose pages: break at gaps between lines, without cutting a text line.
                limit = top
                line_bottom = top
                for box in sorted(boxes, key=lambda value: value.y0):
                    if box.y0 - limit > 145 and box.y0 > line_bottom:
                        limit = (line_bottom + box.y0) / 2
                        rules.append(limit)
                    line_bottom = max(line_bottom, box.y1)
            boundaries = [top, *rules, bottom]
            cards = []
            for start, end in zip(boundaries, boundaries[1:]):
                row = [box for box in boxes if start <= (box.y0 + box.y1) / 2 < end]
                if not row:
                    continue
                middle = (start + end) / 2
                separators = [rect.x0 for rect in drawings if rect.width < 2 and
                              430 < rect.x0 < 490 and rect.y0 <= middle <= rect.y1]
                divider = min(separators, key=lambda x: abs(x - 459), default=None)
                base = f"p{index:02d}_{len(cards) + 1:02d}"
                if divider is not None:
                    title = [box for box in row if box.x0 >= divider]
                    body = [box for box in row if box.x1 <= divider + 1]
                    if title and body and len(title) + len(body) == len(row):
                        cards.append({
                            "title": save_clip(page, title, args.output, base + "_title.png",
                                               start, end, x_min=divider + 1),
                            "body": save_clip(page, body, args.output, base + ".png",
                                              start, end, x_max=divider - 1),
                        })
                        continue
                cards.append({"body": save_clip(page, row, args.output, base + ".png", start, end)})
            if not cards:
                raise ValueError(f"No example cards on PDF page {index + 1}")
            catalog.append({"page": index, "cards": cards})
    (args.output / "index.json").write_text(json.dumps(catalog, ensure_ascii=False), encoding="utf-8")
    print(f"{len(catalog)} pages, {sum(len(page['cards']) for page in catalog)} cards")


if __name__ == "__main__":
    main()
