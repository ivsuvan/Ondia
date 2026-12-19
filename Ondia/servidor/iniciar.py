#!/usr/bin/env python3
"""Arranque guiado sin escribir la clave de la API en el historial de la terminal."""
import getpass
import hashlib
import warnings
import os
from pathlib import Path
import shlex
import subprocess
import sys
import venv

BASE = Path(__file__).resolve().parent


def setup(env):
    directory = BASE / ".venv"
    exe = directory / ("Scripts/python.exe" if os.name == "nt" else "bin/python")
    requirements = BASE / "requirements.txt"
    digest = hashlib.sha256(requirements.read_bytes()).hexdigest()
    marker = directory / ".ondia-deps"
    if not exe.is_file():
        print("Creando el entorno privado de Python…", flush=True)
        venv.create(directory, with_pip=True)
    if not marker.is_file() or marker.read_text() != digest:
        print("Instalando los componentes de Ondia…", flush=True)
        subprocess.run([str(exe), "-m", "pip", "install", "--disable-pip-version-check", "-r",
                        str(requirements)], env=env, check=True)
        marker.write_text(digest)
    return exe


def choose():
    while True:
        value = input("\nPulsa Intro para elegir una carpeta, escribe su ruta o pulsa 0 para usar solo el DJ.\n> ").strip()
        if value == "0":
            return []
        if not value:
            try:
                from tkinter import Tk, filedialog
                win = Tk()
                win.withdraw()
                value = filedialog.askdirectory(title="Elige la carpeta de música para Ondia")
                win.destroy()
                if not value:
                    continue
            except Exception:
                print("No hay selector gráfico. Escribe la ruta de la carpeta.")
                continue
        path = Path(value.strip('"')).expanduser()
        if not value.strip("\"'"):
            continue
        if not path.is_dir() and os.name != "nt":
            try:
                path = Path(" ".join(shlex.split(value))).expanduser()
            except ValueError:
                pass
        if path.is_dir():
            return [str(path.resolve())]
        print("No encuentro esa carpeta. Vuelve a intentarlo.")


def main():
    if sys.version_info < (3, 10):
        raise SystemExit("Instala Python 3.10 o posterior. Se recomienda Python 3.12.")
    print("Ondia · Tu emisora\n\nPor defecto se usa HTTP sin cifrar. Usa una red privada de confianza.")
    env = os.environ.copy()
    inherited = env.pop("OPENAI_API_KEY", "").strip()
    os.environ.pop("OPENAI_API_KEY", None)
    exe = setup(env)
    args = sys.argv[1:] or choose()
    print("\nSi activas las voces de OpenAI, las locuciones y las pruebas consumen saldo de la API.")
    if inherited:
        if input("Hay una clave de API en el entorno. ¿Quieres activarla para el DJ? [s/N] ").lower() in ("s", "sí", "si"):
            env["OPENAI_API_KEY"] = inherited
    else:
        with warnings.catch_warnings():
            warnings.simplefilter("error", getpass.GetPassWarning)
            try:
                key = getpass.getpass("Clave de OpenAI para esta sesión (oculta). Intro para continuar sin ella: ").strip()
            except getpass.GetPassWarning:
                print("El terminal no puede ocultar la clave. Continúo sin OpenAI.")
                key = ""
        if key:
            env["OPENAI_API_KEY"] = key
    return subprocess.call([str(exe), str(BASE / "ondia.py"), *args], env=env)


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except KeyboardInterrupt:
        print("\nOndia se ha detenido.")
    except (OSError, subprocess.CalledProcessError) as exc:
        raise SystemExit(f"No se pudo iniciar Ondia. {exc}\nConsulta la instalación manual en README.md.") from None
