"""Writes ios/Athan.xcodeproj/project.pbxproj in the classic format (objectVersion 56) that
Xcode 14.3 and later open, so the iPhone version also builds on older Macs (Xcode 15 on
macOS Ventura). Every file is listed explicitly; rerun after adding or removing files:

    python art/make_xcodeproj.py ios
"""
import os
import sys

ROOT = sys.argv[1] if len(sys.argv) > 1 else "ios"
SKIP = {".DS_Store", "README.md"}

_counter = [0]


def new_id():
    _counter[0] += 1
    return "AB%022X" % _counter[0]


def files_in(folder):
    out = []
    for base, dirs, names in os.walk(os.path.join(ROOT, folder)):
        dirs.sort()
        rel_base = os.path.relpath(base, ROOT).replace(os.sep, "/")
        # Asset catalogs and .lproj folders are single items for Xcode.
        for d in list(dirs):
            if d.endswith(".xcassets") or d.endswith(".lproj"):
                out.append(f"{rel_base}/{d}")
                dirs.remove(d)
        for n in sorted(names):
            if n not in SKIP:
                out.append(f"{rel_base}/{n}")
    return sorted(out)


FILE_TYPES = {
    ".swift": "sourcecode.swift",
    ".ttf": "file",
    ".txt": "text",
    ".mp3": "audio.mp3",
    ".wav": "audio.wav",
    ".plist": "text.plist.xml",
    ".entitlements": "text.plist.entitlements",
    ".xcassets": "folder.assetcatalog",
    ".strings": "text.plist.strings",
}

objects = {}   # id -> text
sections = {}  # isa -> [ids]


def add(isa, oid, body):
    objects[oid] = body
    sections.setdefault(isa, []).append(oid)


def q(s):
    return s if all(c.isalnum() or c in "._/" for c in s) and s else f'"{s}"'


# --- files and groups ---
ref = {}         # path -> file ref id
group_children = {}  # group path -> [child ids]
group_ids = {}


def group_id(path):
    if path not in group_ids:
        group_ids[path] = new_id()
        group_children[path] = []
        parent = os.path.dirname(path)
        if parent:
            group_id(parent)
            group_children[parent].append(group_ids[path])
    return group_ids[path]


variant_groups = {}  # "Athan/InfoPlist.strings" -> (id, [(region, path)])

for top in ["Athan", "Shared", "AthanWidget", "Config"]:
    group_id(top)
    for path in files_in(top):
        parent = os.path.dirname(path)
        name = os.path.basename(path)
        if name.endswith(".lproj"):
            region = name[:-6]
            for f in sorted(os.listdir(os.path.join(ROOT, path))):
                key = f"{parent}/{f}"
                if key not in variant_groups:
                    variant_groups[key] = (new_id(), [])
                    group_id(parent)
                    group_children[parent].append(variant_groups[key][0])
                fid = new_id()
                ext = os.path.splitext(f)[1]
                add("PBXFileReference", fid,
                    f"{{isa = PBXFileReference; lastKnownFileType = {FILE_TYPES.get(ext, 'file')}; "
                    f"name = {region}; path = {region}.lproj/{f}; sourceTree = \"<group>\"; }};")
                variant_groups[key][1].append(fid)
            continue
        fid = new_id()
        ref[path] = fid
        ext = os.path.splitext(name)[1]
        add("PBXFileReference", fid,
            f"{{isa = PBXFileReference; lastKnownFileType = {FILE_TYPES.get(ext, 'file')}; "
            f"path = {q(name)}; sourceTree = \"<group>\"; }};")
        group_id(parent)
        group_children[parent].append(fid)

for key, (vid, kids) in variant_groups.items():
    add("PBXVariantGroup", vid,
        "{isa = PBXVariantGroup; children = (" + "".join(k + ", " for k in kids) +
        f"); name = {os.path.basename(key)}; sourceTree = \"<group>\"; }};")

APP_PRODUCT, WIDGET_PRODUCT = new_id(), new_id()
add("PBXFileReference", APP_PRODUCT,
    "{isa = PBXFileReference; explicitFileType = wrapper.application; includeInIndex = 0; path = Athan.app; sourceTree = BUILT_PRODUCTS_DIR; };")
add("PBXFileReference", WIDGET_PRODUCT,
    '{isa = PBXFileReference; explicitFileType = "wrapper.app-extension"; includeInIndex = 0; path = AthanWidgetExtension.appex; sourceTree = BUILT_PRODUCTS_DIR; };')
WIDGETKIT, SWIFTUI = new_id(), new_id()
add("PBXFileReference", WIDGETKIT,
    "{isa = PBXFileReference; lastKnownFileType = wrapper.framework; name = WidgetKit.framework; path = System/Library/Frameworks/WidgetKit.framework; sourceTree = SDKROOT; };")
add("PBXFileReference", SWIFTUI,
    "{isa = PBXFileReference; lastKnownFileType = wrapper.framework; name = SwiftUI.framework; path = System/Library/Frameworks/SwiftUI.framework; sourceTree = SDKROOT; };")

MAIN, PRODUCTS, FRAMEWORKS = new_id(), new_id(), new_id()

# --- build files per target ---


def build_files(paths, phase_name):
    ids = []
    for p in paths:
        bid = new_id()
        fid = ref[p] if p in ref else variant_groups[p][0]
        add("PBXBuildFile", bid, f"{{isa = PBXBuildFile; fileRef = {fid}; }};")
        ids.append(bid)
    return ids


def sources(folders):
    return [p for f in folders for p in files_in(f) if p.endswith(".swift")]


def resources(folders):
    out = []
    for f in folders:
        for p in files_in(f):
            if p.endswith((".swift", ".txt")):
                continue
            if p.endswith(".lproj"):
                continue
            out.append(p)
    out += [k for k in variant_groups if k.split("/")[0] in folders]
    return out


app_src = build_files(sources(["Athan", "Shared"]), "Sources")
app_res = build_files(resources(["Athan", "Shared"]), "Resources")
wid_src = build_files(sources(["AthanWidget", "Shared"]), "Sources")
wid_res = build_files(resources(["AthanWidget", "Shared"]), "Resources")

EMBED_FILE = new_id()
add("PBXBuildFile", EMBED_FILE,
    f"{{isa = PBXBuildFile; fileRef = {WIDGET_PRODUCT}; settings = {{ATTRIBUTES = (RemoveHeadersOnCopy, ); }}; }};")
WK_FILE, SUI_FILE = new_id(), new_id()
add("PBXBuildFile", WK_FILE, f"{{isa = PBXBuildFile; fileRef = {WIDGETKIT}; }};")
add("PBXBuildFile", SUI_FILE, f"{{isa = PBXBuildFile; fileRef = {SWIFTUI}; }};")

# --- phases ---
APP_T, WID_T, PROJECT = new_id(), new_id(), new_id()


def phase(isa, files, extra=""):
    pid = new_id()
    add(isa, pid, f"{{isa = {isa}; buildActionMask = 2147483647; files = (" +
        "".join(f + ", " for f in files) + f"); {extra}runOnlyForDeploymentPostprocessing = 0; }};")
    return pid


app_phases = [
    phase("PBXSourcesBuildPhase", app_src),
    phase("PBXFrameworksBuildPhase", []),
    phase("PBXResourcesBuildPhase", app_res),
    phase("PBXCopyFilesBuildPhase", [EMBED_FILE],
          'dstPath = ""; dstSubfolderSpec = 13; name = "Embed Foundation Extensions"; '),
]
wid_phases = [
    phase("PBXSourcesBuildPhase", wid_src),
    phase("PBXFrameworksBuildPhase", [WK_FILE, SUI_FILE]),
    phase("PBXResourcesBuildPhase", wid_res),
]

PROXY, DEP = new_id(), new_id()
add("PBXContainerItemProxy", PROXY,
    f"{{isa = PBXContainerItemProxy; containerPortal = {PROJECT}; proxyType = 1; "
    f"remoteGlobalIDString = {WID_T}; remoteInfo = AthanWidgetExtension; }};")
add("PBXTargetDependency", DEP, f"{{isa = PBXTargetDependency; target = {WID_T}; targetProxy = {PROXY}; }};")

# --- build settings ---
COMMON = {
    "ALWAYS_SEARCH_USER_PATHS": "NO",
    "CLANG_ENABLE_MODULES": "YES",
    "CLANG_ENABLE_OBJC_ARC": "YES",
    "COPY_PHASE_STRIP": "NO",
    "ENABLE_STRICT_OBJC_MSGSEND": "YES",
    "GCC_C_LANGUAGE_STANDARD": "gnu17",
    "GCC_NO_COMMON_BLOCKS": "YES",
    "IPHONEOS_DEPLOYMENT_TARGET": "17.0",
    "MTL_FAST_MATH": "YES",
    "SDKROOT": "iphoneos",
}
DEBUG = dict(COMMON, **{
    "DEBUG_INFORMATION_FORMAT": "dwarf",
    "ENABLE_TESTABILITY": "YES",
    "GCC_DYNAMIC_NO_PIC": "NO",
    "GCC_OPTIMIZATION_LEVEL": "0",
    "GCC_PREPROCESSOR_DEFINITIONS": '("DEBUG=1", "$(inherited)", )',
    "ONLY_ACTIVE_ARCH": "YES",
    "SWIFT_ACTIVE_COMPILATION_CONDITIONS": "DEBUG",
    "SWIFT_OPTIMIZATION_LEVEL": '"-Onone"',
})
RELEASE = dict(COMMON, **{
    "DEBUG_INFORMATION_FORMAT": '"dwarf-with-dsym"',
    "ENABLE_NS_ASSERTIONS": "NO",
    "SWIFT_COMPILATION_MODE": "wholemodule",
    "VALIDATE_PRODUCT": "YES",
})
APP = {
    "ASSETCATALOG_COMPILER_APPICON_NAME": "AppIcon",
    "ASSETCATALOG_COMPILER_GLOBAL_ACCENT_COLOR_NAME": "AccentColor",
    "CODE_SIGN_ENTITLEMENTS": "Config/Athan.entitlements",
    "CODE_SIGN_STYLE": "Automatic",
    "CURRENT_PROJECT_VERSION": "1",
    "DEVELOPMENT_TEAM": '""',
    "ENABLE_PREVIEWS": "YES",
    "GENERATE_INFOPLIST_FILE": "YES",
    "INFOPLIST_KEY_CFBundleDisplayName": '"الأذان"',
    "INFOPLIST_KEY_LSApplicationCategoryType": '"public.app-category.lifestyle"',
    "INFOPLIST_KEY_NSLocationWhenInUseUsageDescription": '"لحساب أوقات الصلاة لموقعك بالضبط."',
    "INFOPLIST_KEY_UIApplicationSceneManifest_Generation": "YES",
    "INFOPLIST_KEY_UIApplicationSupportsIndirectInputEvents": "YES",
    "INFOPLIST_KEY_UILaunchScreen_Generation": "YES",
    "INFOPLIST_KEY_UISupportedInterfaceOrientations_iPhone": "UIInterfaceOrientationPortrait",
    "LD_RUNPATH_SEARCH_PATHS": '("$(inherited)", "@executable_path/Frameworks", )',
    "MARKETING_VERSION": "1.0",
    "PRODUCT_BUNDLE_IDENTIFIER": "com.awab.athan",
    "PRODUCT_NAME": '"$(TARGET_NAME)"',
    "SWIFT_EMIT_LOC_STRINGS": "YES",
    "SWIFT_VERSION": "5.0",
    "TARGETED_DEVICE_FAMILY": "1",
}
WIDGET = {
    "CODE_SIGN_ENTITLEMENTS": "Config/AthanWidget.entitlements",
    "CODE_SIGN_STYLE": "Automatic",
    "CURRENT_PROJECT_VERSION": "1",
    "DEVELOPMENT_TEAM": '""',
    "GENERATE_INFOPLIST_FILE": "YES",
    "INFOPLIST_FILE": '"Config/AthanWidget-Info.plist"',
    "INFOPLIST_KEY_CFBundleDisplayName": '"الأذان"',
    "INFOPLIST_KEY_NSHumanReadableCopyright": '""',
    "LD_RUNPATH_SEARCH_PATHS": '("$(inherited)", "@executable_path/Frameworks", "@executable_path/../../Frameworks", )',
    "MARKETING_VERSION": "1.0",
    "PRODUCT_BUNDLE_IDENTIFIER": "com.awab.athan.widget",
    "PRODUCT_NAME": '"$(TARGET_NAME)"',
    "SKIP_INSTALL": "YES",
    "SWIFT_EMIT_LOC_STRINGS": "YES",
    "SWIFT_VERSION": "5.0",
    "TARGETED_DEVICE_FAMILY": "1",
}


def config(name, settings):
    cid = new_id()
    body = "".join(f"{k} = {v}; " for k, v in sorted(settings.items()))
    add("XCBuildConfiguration", cid, f"{{isa = XCBuildConfiguration; buildSettings = {{{body}}}; name = {name}; }};")
    return cid


def config_list(debug, release):
    lid = new_id()
    add("XCConfigurationList", lid,
        f"{{isa = XCConfigurationList; buildConfigurations = ({config('Debug', debug)}, {config('Release', release)}, ); "
        "defaultConfigurationIsVisible = 0; defaultConfigurationName = Release; };")
    return lid


proj_list = config_list(DEBUG, RELEASE)
app_list = config_list(APP, APP)
wid_list = config_list(WIDGET, WIDGET)

add("PBXNativeTarget", APP_T,
    f"{{isa = PBXNativeTarget; buildConfigurationList = {app_list}; buildPhases = (" +
    "".join(p + ", " for p in app_phases) + f"); buildRules = (); dependencies = ({DEP}, ); "
    f"name = Athan; productName = Athan; productReference = {APP_PRODUCT}; "
    'productType = "com.apple.product-type.application"; };')
add("PBXNativeTarget", WID_T,
    f"{{isa = PBXNativeTarget; buildConfigurationList = {wid_list}; buildPhases = (" +
    "".join(p + ", " for p in wid_phases) + "); buildRules = (); dependencies = (); "
    f"name = AthanWidgetExtension; productName = AthanWidgetExtension; productReference = {WIDGET_PRODUCT}; "
    'productType = "com.apple.product-type.app-extension"; };')

add("PBXProject", PROJECT,
    "{isa = PBXProject; attributes = {BuildIndependentTargetsInParallel = 1; LastSwiftUpdateCheck = 1500; "
    f"LastUpgradeCheck = 1500; TargetAttributes = {{{APP_T} = {{CreatedOnToolsVersion = 15.0; }}; "
    f"{WID_T} = {{CreatedOnToolsVersion = 15.0; }}; }}; }}; buildConfigurationList = {proj_list}; "
    'compatibilityVersion = "Xcode 14.0"; developmentRegion = ar; hasScannedForEncodings = 0; '
    f"knownRegions = (ar, en, Base, ); mainGroup = {MAIN}; productRefGroup = {PRODUCTS}; "
    f'projectDirPath = ""; projectRoot = ""; targets = ({APP_T}, {WID_T}, ); }};')

# --- groups ---
for path, gid in group_ids.items():
    kids = group_children[path]
    add("PBXGroup", gid,
        "{isa = PBXGroup; children = (" + "".join(k + ", " for k in kids) +
        f"); path = {q(os.path.basename(path))}; sourceTree = \"<group>\"; }};")
add("PBXGroup", FRAMEWORKS,
    f"{{isa = PBXGroup; children = ({WIDGETKIT}, {SWIFTUI}, ); name = Frameworks; sourceTree = \"<group>\"; }};")
add("PBXGroup", PRODUCTS,
    f"{{isa = PBXGroup; children = ({APP_PRODUCT}, {WIDGET_PRODUCT}, ); name = Products; sourceTree = \"<group>\"; }};")
tops = [group_ids[t] for t in ["Athan", "Shared", "AthanWidget", "Config"]]
add("PBXGroup", MAIN,
    "{isa = PBXGroup; children = (" + "".join(t + ", " for t in tops) +
    f"{FRAMEWORKS}, {PRODUCTS}, ); sourceTree = \"<group>\"; }};")

# --- write ---
lines = ["// !$*UTF8*$!", "{", "\tarchiveVersion = 1;", "\tclasses = {", "\t};", "\tobjectVersion = 56;", "\tobjects = {", ""]
for isa in sorted(sections):
    lines.append(f"/* Begin {isa} section */")
    for oid in sorted(sections[isa]):
        lines.append(f"\t\t{oid} = {objects[oid]}")
    lines.append(f"/* End {isa} section */")
    lines.append("")
lines += ["\t};", f"\trootObject = {PROJECT};", "}", ""]
out = os.path.join(ROOT, "Athan.xcodeproj", "project.pbxproj")
with open(out, "w", encoding="utf-8", newline="\n") as f:
    f.write("\n".join(lines))
print(out, len(objects), "objects;", len(app_src), "app sources,", len(wid_src), "widget sources,",
      len(app_res), "app resources,", len(wid_res), "widget resources")
