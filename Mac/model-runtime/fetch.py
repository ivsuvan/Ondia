#!/usr/bin/env python3
"""Reconstruye los tres binarios de síntesis de Ondia para macOS arm64."""

import argparse
import hashlib
import http.client
import os
from pathlib import Path
import tarfile
import tempfile
import urllib.request


PACKAGE = "sherpa-onnx-darwin-arm64"
VERSION = "1.13.8"
URL = f"https://registry.npmjs.org/{PACKAGE}/-/{PACKAGE}-{VERSION}.tgz"
ARCHIVE_SIZE = 10_047_754
ARCHIVE_HASH = "e1abc1d9676478996574de922e55714d80b4500b860bc4e7349aa01cd0ea4929"
FILES = {
    "libonnxruntime.dylib": (
        29_006_384, 0o644, "b0613d0ae53199a83b05fa48e169211498e9d40d54beaa372068ebe5ec5b0929"
    ),
    "libsherpa-onnx-c-api.dylib": (
        4_275_368, 0o755, "6baf16572b925c6d4722a3ffdb7d34c3de6477ba6e587baf8c4573cc3f889ca1"
    ),
    "sherpa-onnx.node": (
        644_448, 0o755, "e37e09b2b21e0b07abf0c37d7423884a8ff161fdba8c67407bc99bfe99af8a55"
    ),
}


def verified_copy(source, path, size, digest):
    remaining = size
    checksum = hashlib.sha256()
    with path.open("xb") as target:
        while remaining:
            data = source.read(min(remaining, 256 * 1024))
            if not data:
                raise ValueError(f"{path.name} está incompleto")
            target.write(data)
            checksum.update(data)
            remaining -= len(data)
        if source.read(1) or checksum.hexdigest() != digest:
            raise ValueError(f"Tamaño o SHA-256 incorrectos en {path.name}")
        target.flush()
        os.fsync(target.fileno())


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def prepare(directory, archive):
    path = directory / f"{PACKAGE}-{VERSION}.tgz"
    if archive:
        source = archive.open("rb")
    else:
        # La URL de la versión es directa. No seguir redirecciones a otros orígenes.
        client = urllib.request.build_opener(NoRedirect())
        source = client.open(URL, timeout=60)
    with source:
        verified_copy(source, path, ARCHIVE_SIZE, ARCHIVE_HASH)

    # Leer solo miembros ordinarios con los nombres previstos. No ejecutar npm
    # ni usar rutas, permisos o enlaces del archivo para escribir en el disco.
    with tarfile.open(path, "r:gz") as package:
        for name, (size, mode, digest) in FILES.items():
            member = package.getmember("package/" + name)
            if not member.isfile() or member.size != size:
                raise ValueError(f"Miembro incorrecto en el paquete de npm, {name}")
            with package.extractfile(member) as stream:
                verified_copy(stream, directory / name, size, digest)
            (directory / name).chmod(mode)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--archive", type=Path, help="Paquete .tgz original de npm para trabajar sin conexión")
    parser.add_argument("--dest", type=Path, default=Path(__file__).resolve().parent,
                        help="Carpeta de destino. Por defecto se usa la carpeta de este script")
    args = parser.parse_args()
    try:
        args.dest.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(prefix=".ondia-", dir=args.dest) as temp:
            staging = Path(temp)
            prepare(staging, args.archive)
            # Comprobar el conjunto completo antes de sustituir cada archivo
            # mediante un cambio de nombre atómico en el mismo volumen.
            for name in FILES:
                target = args.dest / name
                if target.is_symlink() or (target.exists() and not target.is_file()):
                    raise ValueError(f"Destino no válido, {target}")
            for name in FILES:
                os.replace(staging / name, args.dest / name)
                print(FILES[name][2], name)
    except (OSError, ValueError, http.client.HTTPException, tarfile.TarError, KeyError) as error:
        parser.exit(1, f"No se ha podido instalar {PACKAGE} {VERSION}. {error}\n")


if __name__ == "__main__":
    main()
