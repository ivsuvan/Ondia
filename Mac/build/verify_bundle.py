"""Comprobación independiente de Mach-O arm64, recursos y enlaces del ZIP de Ondia."""
import hashlib
import mmap
import os
import plistlib
import stat
import struct
import zipfile
from pathlib import Path


def require(value, message):
    if not value:
        raise ValueError(message)


def sha(data):
    return hashlib.sha256(data).digest()


def read_code_directory(path):
    # La distribución usa binarios Mach-O de una arquitectura con una firma ad hoc.
    with path.open("rb") as source, mmap.mmap(source.fileno(), 0, access=mmap.ACCESS_READ) as data:
        magic, cpu, _, _, count, length = struct.unpack_from("<6I", data)
        require(magic == 0xFEEDFACF and cpu == 0x0100000C, f"Se esperaba arm64 en {path}")
        pos, start, size = 32, 0, 0
        for _ in range(count):
            cmd, n = struct.unpack_from("<II", data, pos)
            if cmd == 0x1D:
                start, size = struct.unpack_from("<II", data, pos + 8)
            pos += n
        require(pos == length + 32 and start >= pos and start + size == len(data),
                f"LC_CODE_SIGNATURE incorrecto en {path}")
        magic, bytes_used, slots = struct.unpack_from(">III", data, start)
        require(magic == 0xFADE0CC0 and bytes_used <= size, f"Contenedor de firma inválido en {path}")
        sections = {}
        for i in range(slots):
            slot, offset = struct.unpack_from(">II", data, start + 12 + i * 8)
            _, length = struct.unpack_from(">II", data, start + offset)
            require(offset + length <= bytes_used, f"Sección de firma truncada en {path}")
            sections[slot] = data[start + offset:start + offset + length]
        cd = sections[0]
        magic, _, _, flags, offset, ident, special, pages, limit, stride, algo, _, exponent = struct.unpack_from(
            ">9I4B", cd)
        require(magic == 0xFADE0C02 and flags & 2 and algo == 2 and stride == 32,
                f"La firma de {path} debe ser ad hoc SHA-256.")
        step = 1 << exponent
        require(limit == start and (limit + step - 1) // step == pages, f"Páginas incompletas en {path}")
        for i in range(pages):
            block = data[i * step:min((i + 1) * step, limit)]
            require(sha(block) == cd[offset + i * stride:offset + (i + 1) * stride],
                    f"La página {i} no concuerda con la firma de {path}.")
        fields = {i: cd[offset - i * stride:offset - (i - 1) * stride] for i in range(1, special + 1)}
        for slot in (2, 5, 7):
            if slot in sections:
                require(sha(sections[slot]) == fields.get(slot), f"Firma auxiliar incorrecta en {path}")
        return sha(cd)[:20], fields, cd[ident:].split(b"\0", 1)[0].decode()


def verify_bundle(app, app_id):
    require(app.name == "Ondia.app", "Nombre incorrecto de la aplicación.")
    trees = list(app.rglob("CodeResources"))
    binaries = {}
    sealed = set()
    for path in app.rglob("*"):
        if path.is_symlink():
            require(not path.readlink().is_absolute() and path.resolve(strict=True).is_relative_to(app),
                    f"Enlace no válido en el paquete, {path}")
            continue
        if not path.is_file():
            continue
        with path.open("rb") as src:
            magic = src.read(4)
        if magic == b"\xcf\xfa\xed\xfe" or path.suffix in {".node", ".dylib"}:
            binaries[path] = read_code_directory(path)
    require(len(trees) >= 9 and len(binaries) >= 14, "Faltan componentes de Electron.")
    for manifest in trees:
        root = manifest.parent.parent
        native = root.name == "Contents"
        info = root / "Info.plist" if native else root / "Resources" / "Info.plist"
        plist = plistlib.loads(info.read_bytes())
        exe = (root / "MacOS" if native else root) / plist["CFBundleExecutable"]
        require(exe.stat().st_mode & 0o111, f"Sin permiso de ejecución en {exe}")
        _, fields, ident = binaries[exe]
        require(fields[1] == sha(info.read_bytes()) and fields[3] == sha(manifest.read_bytes()),
                f"El sello de los recursos o del Info.plist no coincide en {root}.")
        require(ident == plist["CFBundleIdentifier"], f"Identificador erróneo en {exe}")
        if root == app / "Contents":
            require(ident == app_id and plist["CFBundleExecutable"] == "Ondia",
                    "Identidad errónea de la aplicación principal.")
            require((root / "Resources" / plist["CFBundleIconFile"]).read_bytes()[:4] == b"icns",
                    "El icono de macOS no es válido.")
        sealed.update((manifest, info, exe))
        files = plistlib.loads(manifest.read_bytes())["files2"]
        for name, metadata in files.items():
            entry = root / name
            if "cdhash" in metadata:
                if entry.suffix == ".app":
                    entry = entry / "Contents" / "MacOS" / entry.stem
                if entry.suffix == ".framework":
                    entry = (entry / entry.stem).resolve()
                require(metadata["cdhash"] == binaries[entry][0], f"Sello de código anidado erróneo en {entry}")
            elif "symlink" in metadata:
                require(os.readlink(entry) == metadata["symlink"], f"Enlace modificado en {entry}")
            elif "hash2" in metadata:
                require(metadata["hash2"] == sha(entry.read_bytes()), f"Recurso modificado, {entry}")
            else:
                raise ValueError(f"Sello sin SHA-256 en {entry}")
            sealed.add(entry)
    require(set(binaries) <= sealed, "Se han encontrado binarios fuera de la firma del paquete.")
    unsealed = [p for p in (app / "Contents" / "Resources").rglob("*")
                if p.is_file() and not p.is_symlink() and p not in sealed]
    require(not unsealed, f"Hay recursos sin firma, {unsealed[:3]}")
    print(f"Firmas comprobadas en {len(binaries)} binarios arm64 y {len(trees)} conjuntos de recursos.")


def verify_zip(zip_path, app):
    with zipfile.ZipFile(zip_path) as z:
        require(z.testzip() is None, "El archivo ZIP no se puede descomprimir íntegro.")
        links = 0
        for file in app.rglob("*"):
            if file.is_dir() and not file.is_symlink():
                continue
            name = file.relative_to(app.parent).as_posix()
            stat_bits = z.getinfo(name).external_attr >> 16
            if file.is_symlink():
                links += 1
                require(stat.S_ISLNK(stat_bits) and z.read(name) == os.fsencode(os.readlink(file)),
                        f"No se ha conservado el enlace simbólico {name}.")
            else:
                require(stat.S_ISREG(stat_bits) and stat_bits & 0o111 == file.stat().st_mode & 0o111,
                        f"Permisos incorrectos en {name}")
        require(links >= 14, "Faltan enlaces de los frameworks de Electron.")
        print(f"ZIP comprobado con {links} enlaces y {len(z.namelist())} entradas.")
