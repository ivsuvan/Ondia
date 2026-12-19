#!/usr/bin/env python3
"""Descarga y verifica el AAR oficial de Sherpa ONNX para compilar Ondia."""

import hashlib
import os
from http.client import HTTPException
from pathlib import Path
from tempfile import TemporaryDirectory
from urllib.request import urlopen

NAME = "sherpa-onnx-1.12.20.aar"
URL = f"https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.12.20/{NAME}"
SIZE = 38_013_991
SHA256 = "e3905b1258b577d8d374db798618602ceaaff5805cbf9b356ab25267cd98144d"
TARGET = Path(__file__).resolve().parents[1] / "app" / "libs" / NAME
CHUNK = 1024 * 1024


def verify(path):
    if path.stat().st_size != SIZE:
        raise ValueError(f"Tamaño inesperado en {path}. Se esperaban {SIZE} bytes.")
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(CHUNK), b""):
            digest.update(chunk)
    if digest.hexdigest() != SHA256:
        raise ValueError(f"El SHA-256 de {path} no coincide con {SHA256}.")


def main():
    if TARGET.exists():
        verify(TARGET)
        print(f"{NAME} ya está instalado y verificado.")
        return

    TARGET.parent.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(dir=TARGET.parent) as temp:
        staged = Path(temp) / NAME
        with urlopen(URL, timeout=60) as response, staged.open("xb") as output:
            if not response.geturl().startswith("https://"):
                raise ValueError("La descarga requiere HTTPS.")
            for chunk in iter(lambda: response.read(CHUNK), b""):
                if output.tell() + len(chunk) > SIZE:
                    raise ValueError("La descarga supera el tamaño esperado.")
                output.write(chunk)
        verify(staged)
        # Instalación atómica sin sobrescribir un archivo creado durante la descarga.
        try:
            os.link(staged, TARGET)
        except FileExistsError:
            verify(TARGET)
    print(f"{NAME} instalado y verificado.")


if __name__ == "__main__":
    try:
        main()
    except (OSError, HTTPException, ValueError) as error:
        raise SystemExit(f"No se pudo preparar Sherpa ONNX. {error}")
