"""Índice incremental en memoria. Las URLs solo incluyen identificadores opacos."""
from __future__ import annotations

import base64
import functools
import hashlib
import io
import os
import stat
from dataclasses import dataclass
from pathlib import Path

import mutagen
from mutagen.flac import Picture
from PIL import Image, ImageOps

MIME = {".mp3": "audio/mpeg", ".m4a": "audio/mp4", ".aac": "audio/aac",
        ".flac": "audio/flac", ".ogg": "audio/ogg", ".opus": "audio/ogg",
        ".oga": "audio/ogg", ".wav": "audio/wav"}
ART = [stem + "." + ext for stem in ("cover", "folder", "front", "portada")
       for ext in ("jpg", "jpeg", "png", "webp")]
MAX_LYRICS = 512 * 1024


def safe_text(value):
    return " ".join(str(value).encode("utf-8", "replace").decode().split())[:240]


def raw_tag(tags, *keys):
    for key in keys:
        try:
            value = tags.get(key)
        except ValueError:
            # Vorbis rechaza claves de MP4 con el símbolo ©.
            continue
        if value:
            return value
    return None


def tagged(tags, *keys):
    value = raw_tag(tags, *keys)
    if not value:
        return ""
    return safe_text(value[0] if isinstance(value, (list, tuple)) else value)


def genres(tags):
    # TCON.genres resuelve códigos ID3 numéricos y etiquetas compuestas.
    values = raw_tag(tags, "genre", "TCON", "©gen") or []
    try:
        values = getattr(values, "genres", values)
    except ValueError:
        return ""
    if not isinstance(values, (tuple, list)):
        values = [values]
    names = (safe_text(v) for v in values if v)
    return "; ".join(dict.fromkeys(v for v in names if v.casefold() not in ("", "unknown", "<unknown>")))[:240]


def track_number(tags):
    # MP4 almacena [(pista, total)]. En ID3 y Vorbis suele aparecer "03/12".
    value = raw_tag(tags, "tracknumber", "TRCK", "trkn", "track")
    while isinstance(value, (tuple, list)) and value:
        value = value[0]
    first = str(value).partition("/")[0].strip()
    if not first.isdecimal() or len(first) > 10:
        return 0
    number = int(first)
    return number if number <= 2_147_483_647 else 0


def picture(media):
    pics = getattr(media, "pictures", [])
    tags = getattr(media, "tags", {}) or {}
    if hasattr(tags, "getall"):
        pics = tags.getall("APIC") or pics
    if pics:
        return next((p.data for p in pics if p.type == 3), pics[0].data)
    if tags.get("covr"):
        return bytes(tags["covr"][0])
    if tags.get("metadata_block_picture"):
        return Picture(base64.b64decode(tags["metadata_block_picture"][0])).data
    if tags.get("coverart"):
        return base64.b64decode(tags["coverart"][0])
    return None


def fingerprint(info):
    return (info.st_dev, info.st_ino, info.st_size, info.st_mtime_ns)


@dataclass(frozen=True)
class Local:
    path: Path
    stamp: tuple

    @classmethod
    def validate(cls, path):
        # Incluye todas las carpetas padre, los enlaces y junctions de Windows.
        if path.resolve(strict=True) != path:
            raise OSError("Enlace excluido")
        info = path.lstat()
        if not stat.S_ISREG(info.st_mode) or info.st_size <= 0:
            raise OSError("Fichero inválido")
        return cls(path, fingerprint(info))

    def open(self):
        if self != Local.validate(self.path):
            raise OSError("La biblioteca ha cambiado")
        fp = self.path.open("rb")
        if fingerprint(os.fstat(fp.fileno())) != self.stamp:
            fp.close()
            raise OSError("La biblioteca ha cambiado")
        return fp


@dataclass(frozen=True)
class Song:
    audio: Local
    cover: Local | None
    data: dict
    lyrics: Local | None = None


def sidecar(stem, candidates):
    """Solo pares de la misma carpeta y con el mismo nombre base."""
    for suffix in (".lrc", ".txt"):
        for path in candidates.get((stem, suffix), ()):
            try:
                file = Local.validate(path)
                if file.stamp[2] <= MAX_LYRICS and path.lstat().st_nlink == 1:
                    return file
            except (OSError, RuntimeError):
                continue
    return None


def read_lyrics(song):
    """Devuelve texto UTF-8 acotado y únicamente para la pista indexada."""
    source = song.lyrics
    if source is None:
        return None
    try:
        if Local.validate(song.audio.path) != song.audio:
            return None
        # Comprobar la identidad antes y después de abrir. Rechazar también los
        # enlaces duros añadidos tras el último análisis de la biblioteca.
        if Local.validate(source.path) != source:
            return None
        flags = (os.O_RDONLY | getattr(os, "O_NOFOLLOW", 0) |
                 getattr(os, "O_NONBLOCK", 0) | getattr(os, "O_BINARY", 0))
        with os.fdopen(os.open(source.path, flags), "rb") as fp:
            info = os.fstat(fp.fileno())
            if not stat.S_ISREG(info.st_mode) or info.st_nlink != 1 or fingerprint(info) != source.stamp:
                return None
            raw = fp.read(MAX_LYRICS + 1)
            if len(raw) != info.st_size or len(raw) > MAX_LYRICS:
                return None
        encoding = "utf-16" if raw.startswith((b"\xff\xfe", b"\xfe\xff")) else "utf-8-sig"
        text = raw.decode(encoding)
        if not text.strip() or "\x00" in text:
            return None
        data = text.encode("utf-8")
        return data if len(data) <= MAX_LYRICS else None
    except (OSError, RuntimeError, UnicodeError):
        return None


def index(audio, cover, sid):
    duration, title, artist, album = 0, "", "", ""
    genre, track = "", 0
    try:
        with audio.open() as fp:
            media = mutagen.File(fp)
            if media is not None:
                duration = max(0, round(media.info.length * 1000))
                tags = media.tags or {}
                title = tagged(tags, "title", "TIT2", "©nam")
                artist = tagged(tags, "artist", "TPE1", "©ART", "aART", "albumartist")
                album = tagged(tags, "album", "TALB", "©alb")
                track = track_number(tags)
                genre = genres(tags)
                if picture(media):
                    cover = audio
    except Exception:
        # Una etiqueta mal escrita no debe impedir el acceso al resto del disco.
        pass
    return Song(audio, cover, {
        "id": sid, "title": title or safe_text(audio.path.stem),
        "artist": artist or "Artista desconocido", "album": album, "duration": duration,
        "genre": genre, "trackNumber": track,
        "stream": f"/v1/audio/{sid}", "cover": f"/v1/cover/{sid}" if cover else "",
    })


def scan(root, old):
    new = {}
    if root is None:
        return new
    if not root.is_dir():
        raise OSError("No se puede leer la carpeta de música")
    for folder, dirs, names in os.walk(root, followlinks=False):
        folder = Path(folder)
        dirs[:] = sorted(d for d in dirs if not d.startswith(".") and
                          not (folder / d).is_symlink() and
                          not getattr(folder / d, "is_junction", lambda: False)())
        covers = {n.lower(): folder / n for n in names if n.lower() in ART}
        lyrics_files = {}
        for name in sorted(names):
            stem, suffix = os.path.splitext(name)
            if not name.startswith(".") and suffix.lower() in (".lrc", ".txt"):
                lyrics_files.setdefault((stem, suffix.lower()), []).append(folder / name)
        external = None
        for match in ART:
            if match in covers:
                try:
                    external = Local.validate(covers[match])
                    break
                except (OSError, RuntimeError):
                    pass
        for name in sorted(names, key=str.casefold):
            path = folder / name
            if name.startswith(".") or path.suffix.lower() not in MIME:
                continue
            try:
                local = Local.validate(path)
            except (OSError, RuntimeError):
                continue
            sid = hashlib.sha256(os.fsencode(str(path))).hexdigest()[:32]
            prev = old.get(sid)
            if prev and prev.audio == local and prev.cover in (local, external):
                song = prev
            else:
                song = index(local, external, sid)
            lyrics = sidecar(path.stem, lyrics_files)
            if song.lyrics != lyrics:
                # Mantener los metadatos de audio aunque cambie únicamente la letra.
                data = song.data.copy()
                if lyrics:
                    data["lyrics"] = f"/v1/lyrics/{sid}"
                else:
                    data.pop("lyrics", None)
                song = Song(song.audio, song.cover, data, lyrics)
            new[sid] = song
    return new


@functools.lru_cache(maxsize=48)
def jpeg(source):
    try:
        with source.open() as fp:
            if source.path.suffix.lower() in MIME:
                raw = picture(mutagen.File(fp))
            else:
                raw = fp.read(12_000_001)
        if not raw or len(raw) > 12_000_000:
            return None
        with Image.open(io.BytesIO(raw), formats=("JPEG", "PNG", "WEBP")) as img:
            if img.width * img.height > 25_000_000:
                return None
            img.thumbnail((960, 960), Image.Resampling.LANCZOS)
            out = io.BytesIO()
            ImageOps.exif_transpose(img).convert("RGB").save(out, "JPEG", quality=86)
            return out.getvalue()
    except Exception:
        return None
