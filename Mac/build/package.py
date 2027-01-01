#!/usr/bin/env python3
"""Crea el ZIP de Ondia para Macs con chip de Apple. Python 3.10 o posterior."""
import argparse
import hashlib
import json
import os
import platform
import plistlib
import shutil
import struct
import subprocess
import sys
import tarfile
import tempfile
from pathlib import Path

sys.dont_write_bytecode = True
from verify_bundle import verify_bundle, verify_zip

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parent
APP_ID = "es.ivsu.ondia.mac"
ELECTRON = "45.7.0"
ELECTRON_FILE = f"electron-v{ELECTRON}-darwin-arm64.zip"
ELECTRON_HASH = "6ccded869a1211225ae94258a0988429fe02aedbdafd979e09fb91c9445a01b3"
RC_FILE = "apple-codesign-0.29.0-x86_64-unknown-linux-musl.tar.gz"
RC_HASH = "dbe85cedd8ee4217b64e9a0e4c2aef92ab8bcaaa41f20bde99781ff02e600002"
NATIVE = platform.system() == "Darwin"


def digest(file):
    h = hashlib.sha256()
    with file.open("rb") as src:
        for chunk in iter(lambda: src.read(1048576), b""):
            h.update(chunk)
    return h.hexdigest()


def verified(cache, url, expected):
    target = cache / url.rsplit("/", 1)[1]
    if not target.is_file():
        temp = target.with_suffix(".part")
        subprocess.run(["curl", "-fLSs", "--retry", "2", "--proto", "=https",
                        "--proto-redir", "=https", url, "-o", str(temp)], check=True)
        if digest(temp) != expected:
            temp.unlink()
            raise ValueError(f"No coincide la suma SHA-256 de {target.name}")
        temp.replace(target)
    if digest(target) != expected:
        raise ValueError(f"Archivo dañado en caché, aparta {target} y vuelve a ejecutar.")
    return target


def icon_from_svg(svg):
    # Cada bloque contiene un PNG. La duplicación de tamaños cubre las escalas Retina.
    blocks = [(b"icp4", 16), (b"icp5", 32), (b"icp6", 64),
              (b"ic07", 128), (b"ic08", 256), (b"ic09", 512), (b"ic10", 1024),
              (b"ic11", 32), (b"ic12", 64), (b"ic13", 256), (b"ic14", 512)]
    images = {}
    out = bytearray()
    for name, size in blocks:
        if size not in images:
            png = subprocess.check_output(["inkscape", str(svg), "--export-type=png",
                                           "--export-filename=-", f"--export-width={size}",
                                           f"--export-height={size}"])
            if png[:8] != b"\x89PNG\r\n\x1a\n" or struct.unpack(">II", png[16:24]) != (size, size):
                raise ValueError("Inkscape no ha generado una imagen válida.")
            images[size] = png
        data = images[size]
        out.extend(struct.pack(">4sI", name, 8 + len(data)))
        out.extend(data)
    return struct.pack(">4sI", b"icns", 8 + len(out)) + out


def configure(contents, version):
    info = contents / "Info.plist"
    fields = plistlib.loads(info.read_bytes())
    original = fields["CFBundleExecutable"]
    executable = contents / "MacOS" / original
    executable.rename(executable.with_name("Ondia"))
    for name in list(fields):
        if name.endswith("UsageDescription") or name == "ElectronAsarIntegrity":
            del fields[name]
    fields.update(
        CFBundleName="Ondia", CFBundleDisplayName="Ondia", CFBundleExecutable="Ondia",
        CFBundleShortVersionString=version, CFBundleVersion=version,
        CFBundleIdentifier=APP_ID, CFBundleIconFile="Ondia.icns",
        CFBundleDevelopmentRegion="es", LSApplicationCategoryType="public.app-category.music",
        NSLocalNetworkUsageDescription="Ondia busca receptores Google Cast y envía la música al que elijas. También conecta con tus servidores de música y voz y comparte el DJ con tu móvil si lo activas.",
        NSBonjourServices=["_googlecast._tcp"],
        NSAppTransportSecurity={"NSAllowsLocalNetworking": True},
        CFBundleDocumentTypes=[{
            "CFBundleTypeName": "Archivo de audio", "CFBundleTypeRole": "Viewer",
            "CFBundleTypeExtensions": ["mp3", "mp2", "m4a", "m4b", "alac", "aac", "flac",
                                     "wav", "wave", "ogg", "oga", "opus", "aif", "aiff"],
            "LSHandlerRank": "Alternate",
        }],
    )
    for folder in ("DocumentsFolder", "DownloadsFolder", "DesktopFolder",
                   "NetworkVolumes", "RemovableVolumes"):
        fields[f"NS{folder}UsageDescription"] = "Ondia lee la música, las carátulas y las letras que elijas."
    info.write_bytes(plistlib.dumps(fields))
    for helper in sorted((contents / "Frameworks").glob("Electron Helper*.app")):
        name = helper.stem.replace("Electron", "Ondia", 1)
        binary = helper / "Contents" / "MacOS" / helper.stem
        binary.rename(binary.with_name(name))
        subtype = name.split("(", 1)[1][:-1].lower() if "(" in name else ""
        identifier = APP_ID + ".helper" + ("." + subtype if subtype else "")
        plist = helper / "Contents" / "Info.plist"
        fields = plistlib.loads(plist.read_bytes())
        fields.update(CFBundleName=name, CFBundleExecutable=name, CFBundleDisplayName=name,
                      CFBundleIdentifier=identifier, CFBundleVersion=version, CFBundleShortVersionString=version)
        plist.write_bytes(plistlib.dumps(fields))
        helper.rename(helper.with_name(name + ".app"))


def install_app(project, payload, icon, cache):
    runtime = verified(cache, f"https://github.com/electron/electron/releases/download/v{ELECTRON}/"
                              + ELECTRON_FILE, ELECTRON_HASH)
    subprocess.run(["unzip", "-q", str(runtime), "-d", str(payload)], check=True)
    app = payload / "Ondia.app"
    (payload / "Electron.app").rename(app)
    resources = app / "Contents" / "Resources"
    (resources / "default_app.asar").unlink()
    (resources / "electron.icns").unlink()
    (resources / "Ondia.icns").write_bytes(icon)
    (payload / "LICENSE").rename(resources / "LICENSE.electron.txt")
    (payload / "LICENSES.chromium.html").rename(resources / "LICENSES.chromium.html")
    package = json.loads((project / "package.json").read_text(encoding="utf-8"))
    configure(app / "Contents", package["version"])

    def ignored(directory, files):
        relative = Path(directory).relative_to(project)
        exclude = {".git", ".DS_Store", ".bin", ".package-lock.json", "__pycache__", ".cache", ".npmrc"}
        if not relative.parts:
            exclude |= {"build", "test", "tests", "dist", "out", "package-lock.json", "README.md"}
        for file in files:
            if file.startswith(".env") or file.endswith((".key", ".p12", ".pfx", ".pem", ".log")):
                exclude.add(file)
        return exclude

    for lib in ("libonnxruntime.dylib", "libsherpa-onnx-c-api.dylib", "sherpa-onnx.node"):
        if not (project / "model-runtime" / lib).is_file():
            raise ValueError(f"Falta {lib}. Ejecuta python3 model-runtime/fetch.py antes de empaquetar.")
    if not (project / "ui" / "ondia-engine.js").is_file():
        raise ValueError("Compila el motor de audio con bash ../engine/build-mac.sh antes de empaquetar.")
    target = resources / "app"
    shutil.copytree(project, target, ignore=ignored, symlinks=True)
    if not (target / package["main"]).is_file():
        raise ValueError("Falta el fichero principal de Ondia.")
    for module in ("ui/queue-motion.js", "ui/LICENSE-motion.txt",
                   "accounts.cjs", "ai.cjs", "ui/accounts.css", "ui/accounts.js", "backup.cjs", "backup-files.cjs", "backup-codec.cjs", "history.cjs", "history-sync.cjs", "history-recovery.cjs", "history-actions.cjs"):
        if not (target / module).is_file():
            raise ValueError(f"Falta el componente {module}.")
    for name in package.get("dependencies", {}):
        if not (target / "node_modules" / name / "package.json").is_file():
            raise ValueError(f"Falta {name}. Instala las dependencias con npm ci --omit=dev.")
    for item in target.rglob("*"):
        if item.is_symlink() and (item.readlink().is_absolute() or
                                  not item.resolve(strict=True).is_relative_to(target)):
            raise ValueError(f"Enlace externo no permitido en la app, {item}")
    return app


def sign(app, cache):
    if NATIVE:
        def apple(path):
            subprocess.run(["/usr/bin/codesign", "--force", "--sign", "-", "--timestamp=none",
                            str(path)], check=True)
        frameworks = app / "Contents" / "Frameworks"
        for path in sorted(app.rglob("*")):
            if path.is_file() and not path.is_symlink():
                if path.suffix in {".node", ".dylib"} or path.name in {
                        "ShipIt", "chrome_crashpad_handler", "app_shim_loader"}:
                    apple(path)
        for framework in sorted(frameworks.glob("*.framework")):
            apple(framework)
        for helper in sorted(frameworks.glob("*.app")):
            apple(helper)
        apple(app)
        subprocess.run(["/usr/bin/codesign", "--verify", "--deep", "--strict", "--verbose=2",
                        str(app)], check=True)
    elif platform.system() == "Linux" and platform.machine() == "x86_64":
        archive = verified(cache, "https://github.com/indygreg/apple-platform-rs/releases/download/"
                                  "apple-codesign/0.29.0/" + RC_FILE, RC_HASH)
        tool = app.parent / "rcodesign"
        with tarfile.open(archive, "r:gz") as src:
            member = src.getmember(RC_FILE.removesuffix(".tar.gz") + "/rcodesign")
            if not member.isfile():
                raise ValueError("El ejecutable de firma no es válido.")
            with src.extractfile(member) as data, tool.open("wb") as out:
                shutil.copyfileobj(data, out)
        tool.chmod(0o700)
        proc = subprocess.run([str(tool), "-C", "/dev/null", "sign", "--timestamp-url", "none", str(app)],
                              capture_output=True, text=True)
        if proc.returncode or "could not find main executable" in proc.stderr:
            raise RuntimeError(proc.stderr)
    else:
        raise SystemExit("Ejecuta este script en macOS o en Linux x86_64.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=PROJECT)
    parser.add_argument("--cache", type=Path, default=HERE / "cache")
    parser.add_argument("--dest", type=Path, default=PROJECT.parent / "Ondia-Mac-2.5.5-arm64.zip")
    parser.add_argument("--new-icon", action="store_true", help="Regenerar el icono con Inkscape")
    args = parser.parse_args()
    cache = args.cache.resolve()
    cache.mkdir(parents=True, exist_ok=True)
    project = args.source.resolve()
    output = args.dest.resolve()
    output.parent.mkdir(parents=True, exist_ok=True)
    if output.is_relative_to(project) or output.suffix != ".zip":
        raise ValueError("Guarda el ZIP fuera del directorio del proyecto.")
    icon = HERE / "Ondia.icns"
    if args.new_icon or not icon.exists():
        icon.write_bytes(icon_from_svg(project / "icon.svg"))
    with tempfile.TemporaryDirectory(dir=cache) as tmp:
        app = install_app(project, Path(tmp), icon.read_bytes(), cache)
        sign(app, cache)
        verify_bundle(app, APP_ID)
        result = Path(tmp) / "Ondia.zip"
        subprocess.run(["zip", "-q", "-r", "-y", "-X", "-6", str(result), app.name],
                       cwd=tmp, check=True)
        verify_zip(result, app)
        shutil.copyfile(result, output)
    print(f"{output.name}  SHA-256 {digest(output)}")


if __name__ == "__main__":
    main()
