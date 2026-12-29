#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Regenera Ondia.xcodeproj sin dependencias y sin tocar los datos de usuario."""
from hashlib import sha256
from pathlib import Path
import json
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
PROJECT = ROOT / "Ondia.xcodeproj"
CONFIGS = ("Debug", "Release", "CarDebug", "CarRelease")
TIPS_CONFIGURATION = "Tests/Propinas.storekit"
TYPES = {
    ".swift": "sourcecode.swift", ".h": "sourcecode.c.h",
    ".xcassets": "folder.assetcatalog", ".plist": "text.plist.xml",
    ".xcprivacy": "text.xml", ".entitlements": "text.plist.entitlements",
    ".jpg": "image.jpeg", ".png": "image.png", ".json": "text.json", ".storekit": "text",
    ".mp3": "audio.mp3", ".ttf": "file", ".txt": "text", ".md": "net.daringfireball.markdown",
}


def plist(value, depth=0):
    """Serializa un plist OpenStep, el formato de project.pbxproj."""
    indent = "\t" * depth
    if isinstance(value, dict):
        lines = [f"{plist(key)} = {plist(v, depth+1)};" for key, v in value.items()]
        if not lines:
            return "{}"
        return "{\n" + "".join(indent + "\t" + line + "\n" for line in lines) + indent + "}"
    if isinstance(value, list):
        return "(" + ", ".join(plist(v) for v in value) + ")"
    if isinstance(value, int):
        return str(value)
    if re.fullmatch(r"[a-zA-Z0-9_./]+", value) and "//" not in value:
        return value
    return json.dumps(value, ensure_ascii=False)


def identifier(name):
    return sha256(("ondia-ios:" + name).encode()).hexdigest()[:24].upper()


def project_settings(name):
    debug = name.endswith("Debug")
    return {
        "ALWAYS_SEARCH_USER_PATHS": "NO",
        "CLANG_ENABLE_MODULES": "YES",
        "CLANG_ENABLE_OBJC_ARC": "YES",
        "COPY_PHASE_STRIP": "NO",
        "DEBUG_INFORMATION_FORMAT": "dwarf" if debug else "dwarf-with-dsym",
        "ENABLE_TESTABILITY": "YES" if debug else "NO",
        "ENABLE_USER_SCRIPT_SANDBOXING": "YES",
        "GCC_C_LANGUAGE_STANDARD": "gnu17",
        "GCC_OPTIMIZATION_LEVEL": 0 if debug else "s",
        "IPHONEOS_DEPLOYMENT_TARGET": "17.0",
        "ONLY_ACTIVE_ARCH": "YES" if debug else "NO",
        "SDKROOT": "iphoneos",
        "SWIFT_COMPILATION_MODE": "incremental" if debug else "wholemodule",
        "SWIFT_OPTIMIZATION_LEVEL": "-Onone" if debug else "-O",
        "VALIDATE_PRODUCT": "NO" if debug else "YES",
    }


def target_settings(name):
    car = name.startswith("Car")
    flags = ["$(inherited)"]
    if name.endswith("Debug"):
        flags.append("DEBUG")
    if car:
        flags.append("CARPLAY")
    result = {
        "ASSETCATALOG_COMPILER_APPICON_NAME": "AppIcon",
        "CODE_SIGN_STYLE": "Automatic",
        "CURRENT_PROJECT_VERSION": "5",
        "GENERATE_INFOPLIST_FILE": "NO",
        "HEADER_SEARCH_PATHS": ["$(inherited)", "$(SRCROOT)/Bridge"],
        "INFOPLIST_FILE": "Apple/Info-CarPlay.plist" if car else "Apple/Info.plist",
        "LD_RUNPATH_SEARCH_PATHS": ["$(inherited)", "@executable_path/Frameworks"],
        "LIBRARY_SEARCH_PATHS": ["$(inherited)", "$(SRCROOT)/Bridge/Libs/$(PLATFORM_NAME)"],
        "MARKETING_VERSION": "2.5.0",
        "OTHER_LDFLAGS": ["$(inherited)", "-londia_ios", "-lc++"],
        "PRODUCT_BUNDLE_IDENTIFIER": "es.ivsu.ondia",
        "PRODUCT_NAME": "$(TARGET_NAME)",
        "SKIP_INSTALL": "NO",
        "SUPPORTED_PLATFORMS": "iphoneos iphonesimulator",
        "SUPPORTS_MACCATALYST": "NO",
        "SUPPORTS_MAC_DESIGNED_FOR_IPHONE_IPAD": "NO",
        "SWIFT_ACTIVE_COMPILATION_CONDITIONS": flags,
        "SWIFT_OBJC_BRIDGING_HEADER": "Apple/Ondia.h",
        "SWIFT_STRICT_CONCURRENCY": "minimal",
        "SWIFT_VERSION": "5.0",
        "TARGETED_DEVICE_FAMILY": "1,2",
        "VERSIONING_SYSTEM": "apple-generic",
    }
    if car:
        result["CODE_SIGN_ENTITLEMENTS"] = "Apple/CarPlay.entitlements"
    return result


def generate():
    objects = {}

    def add(isa, key, **values):
        uuid = identifier(isa + ":" + key)
        if uuid in objects:
            raise ValueError(f"Referencia duplicada en {isa}: {key}")
        objects[uuid] = dict(isa=isa, **values)
        return uuid

    def configurations(scope, settings):
        configs = [add("XCBuildConfiguration", scope + name, buildSettings=settings(name), name=name)
                   for name in CONFIGS]
        return add("XCConfigurationList", scope, buildConfigurations=configs,
                   defaultConfigurationIsVisible=0, defaultConfigurationName="Release")

    sources, resources, groups = [], [], []

    def reference(path, phase=None):
        ref = add("PBXFileReference", path, lastKnownFileType=TYPES.get(Path(path).suffix, "file"),
                  path=path, sourceTree="SOURCE_ROOT")
        if phase is not None:
            phase.append(add("PBXBuildFile", path, fileRef=ref))
        return ref

    def group(title, children):
        groups.append(add("PBXGroup", title, name=title, children=children, sourceTree="<group>"))

    for folder in ("App", "Core", "UI"):
        paths = sorted((ROOT / folder).rglob("*.swift"))
        group(folder, [reference(p.relative_to(ROOT).as_posix(), sources) for p in paths if p.is_file()])
    assets = [reference("Assets.xcassets", resources)]
    for p in sorted((ROOT / "Resources").iterdir()):
        if p.is_file() and not p.name.startswith("."):
            assets.append(reference("Resources/" + p.name, resources))
    group("Resources", assets)
    group("Apple", [reference("Apple/" + f) for f in ("Info.plist", "Info-CarPlay.plist",
                                                       "CarPlay.entitlements", "Ondia.h")]
          + [reference("Apple/PrivacyInfo.xcprivacy", resources)])
    group("Bridge", [reference("Bridge/Ondia.h")])
    # Solo en el navegador de Xcode. La tienda de pruebas no se copia en Ondia.app.
    group("Tests", [reference(TIPS_CONFIGURATION)])
    product = add("PBXFileReference", "product", explicitFileType="wrapper.application",
                  includeInIndex=0, path="Ondia.app", sourceTree="BUILT_PRODUCTS_DIR")
    group("Products", [product])
    root = add("PBXGroup", "root", children=groups, sourceTree="<group>")
    phases = [
        add("PBX" + key + "BuildPhase", key, buildActionMask=2147483647,
            files=files, runOnlyForDeploymentPostprocessing=0)
        for key, files in (("Sources", sources), ("Frameworks", []), ("Resources", resources))
    ]
    target = add(
        "PBXNativeTarget", "Ondia", name="Ondia", productName="Ondia",
        productType="com.apple.product-type.application", productReference=product,
        buildConfigurationList=configurations("target", target_settings),
        buildPhases=phases, buildRules=[], dependencies=[])
    attributes = {
        "BuildIndependentTargetsInParallel": "YES", "LastSwiftUpdateCheck": "2600",
        "LastUpgradeCheck": "2600", "TargetAttributes": {target: {
            "CreatedOnToolsVersion": "26.0", "ProvisioningStyle": "Automatic",
            "SystemCapabilities": {
                "com.apple.BackgroundModes": {"enabled": 1},
                "com.apple.InAppPurchase": {"enabled": 1},
            },
        }},
    }
    project = add(
        "PBXProject", "root", attributes=attributes,
        buildConfigurationList=configurations("project", project_settings),
        compatibilityVersion="Xcode 14.0", developmentRegion="es", hasScannedForEncodings=0,
        knownRegions=["es", "en", "Base"], mainGroup=root, productRefGroup=groups[-1],
        projectDirPath="", projectRoot="", targets=[target])
    contents = dict(archiveVersion=1, classes={}, objectVersion=56, objects=objects, rootObject=project)
    PROJECT.mkdir(exist_ok=True)
    (PROJECT / "project.pbxproj").write_text("// !$*UTF8*$!\n" + plist(contents) + "\n", encoding="utf-8")
    scheme(target, "Ondia", "Debug", "Release")
    scheme(target, "Ondia CarPlay", "CarDebug", "CarRelease")
    scheme(target, "Ondia Propinas", "Debug", "Release", storekit=TIPS_CONFIGURATION)
    print(f"{PROJECT.name} · {len(sources)} fuentes · {len(resources)} recursos · 3 esquemas")


def scheme(target, name, debug, release, *, storekit=None):
    def reference(parent):
        ET.SubElement(parent, "BuildableReference", BuildableIdentifier="primary",
                      BlueprintIdentifier=target, BuildableName="Ondia.app",
                      BlueprintName="Ondia", ReferencedContainer="container:Ondia.xcodeproj")

    xml = ET.Element("Scheme", LastUpgradeVersion="2600", version="1.7")
    build = ET.SubElement(xml, "BuildAction", parallelizeBuildables="YES", buildImplicitDependencies="YES")
    entries = ET.SubElement(build, "BuildActionEntries")
    reference(ET.SubElement(entries, "BuildActionEntry", buildForTesting="YES", buildForRunning="YES",
                            buildForProfiling="YES", buildForArchiving="YES", buildForAnalyzing="YES"))
    lldb = dict(selectedDebuggerIdentifier="Xcode.DebuggerFoundation.Debugger.LLDB",
                selectedLauncherIdentifier="Xcode.DebuggerFoundation.Launcher.LLDB")
    test = ET.SubElement(xml, "TestAction", buildConfiguration=debug,
                         shouldUseLaunchSchemeArgsEnv="YES", **lldb)
    ET.SubElement(test, "Testables")
    launch = ET.SubElement(xml, "LaunchAction", buildConfiguration=debug, launchStyle="0",
                           useCustomWorkingDirectory="NO", debugDocumentVersioning="YES",
                           allowLocationSimulation="NO", **lldb)
    profile = ET.SubElement(xml, "ProfileAction", buildConfiguration=release,
                            shouldUseLaunchSchemeArgsEnv="YES", useCustomWorkingDirectory="NO",
                            debugDocumentVersioning="YES")
    for action in (launch, profile):
        reference(ET.SubElement(action, "BuildableProductRunnable", runnableDebuggingMode="0"))
    if storekit:
        # La referencia de StoreKit parte de Ondia.xcodeproj/xcshareddata.
        ET.SubElement(launch, "StoreKitConfigurationFileReference", identifier="../../" + storekit)
    ET.SubElement(xml, "AnalyzeAction", buildConfiguration=debug)
    ET.SubElement(xml, "ArchiveAction", buildConfiguration=release, revealArchiveInOrganizer="YES")
    folder = PROJECT / "xcshareddata" / "xcschemes"
    folder.mkdir(parents=True, exist_ok=True)
    ET.indent(xml, space="   ")
    ET.ElementTree(xml).write(folder / (name + ".xcscheme"), encoding="UTF-8", xml_declaration=True)


if __name__ == "__main__":
    generate()
