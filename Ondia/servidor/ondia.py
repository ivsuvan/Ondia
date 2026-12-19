#!/usr/bin/env python3
"""Ondia. Servidor personal de música y locución para una red privada."""
from __future__ import annotations

import argparse
import asyncio
import collections
import hmac
import ipaddress
import json
import os
from pathlib import Path
import re
import secrets
import socket
import ssl
import sys
import time
from urllib.parse import urlencode

from aiohttp import web
import qrcode

from biblioteca import MIME, jpeg, read_lyrics, scan
import locucion


def private(ip):
    try:
        addr = ipaddress.ip_address(ip)
        return any(addr in ipaddress.ip_network(block) for block in
                   ("127.0.0.0/8", "192.168.0.0/16", "172.16.0.0/12", "10.0.0.0/8",
                    "100.64.0.0/10", "::1/128", "fc00::/7"))
    except ValueError:
        return False


def token_for(folder, rotate=False):
    folder.mkdir(mode=0o700, parents=True, exist_ok=True)
    file = folder / "token"
    if file.is_symlink():
        raise ValueError("El archivo de emparejamiento no puede ser un enlace.")
    if rotate or not file.exists():
        temp = folder / secrets.token_hex(16)
        with os.fdopen(os.open(temp, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600), "w") as f:
            f.write(secrets.token_urlsafe(20))
        temp.replace(file)
    token = file.read_text(encoding="ascii").strip()
    if not re.fullmatch(r"[a-zA-Z0-9_-]{24,64}", token):
        raise ValueError("Token no válido. Arranca el servidor con --nuevo-token.")
    return token


def pairing(url, token):
    return "ondia://pair#" + urlencode({"url": url, "token": token})


def local_ip():
    # connect() en UDP consulta la ruta local sin enviar un datagrama.
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
        try:
            sock.connect(("192.0.2.1", 9))
            addr = sock.getsockname()[0]
            if private(addr):
                return addr
        except OSError:
            pass
    try:
        return next(a for a in socket.gethostbyname_ex(socket.gethostname())[2]
                    if private(a) and not a.startswith("127."))
    except (OSError, StopIteration):
        return None


def interval(value, size):
    if not value:
        return 0, size - 1
    match = re.fullmatch(r"bytes=([0-9]{0,20})-([0-9]{0,20})", value.strip(), re.I)
    if not match or not any(match.groups()):
        raise ValueError()
    first, last = match.groups()
    if not first:
        start, end = max(0, size - int(last)), size - 1
    else:
        start, end = int(first), min(size - 1, int(last)) if last else size - 1
    if start > end:
        raise ValueError()
    return start, end


def error(code, message, headers=None):
    return web.json_response({"error": message}, status=code, headers=headers)


def application(root, token, key="", initial=None, hourly=40):
    index = initial if initial is not None else scan(root, {})
    last_scan = time.monotonic()
    index_lock = asyncio.Lock()
    image_jobs = asyncio.Semaphore(2)
    lyric_jobs = asyncio.Semaphore(4)
    speaking = asyncio.Lock()
    calls = collections.deque()

    @web.middleware
    async def authorize(request, handler):
        if not private(request.remote):
            return error(403, "Conéctate desde la red privada.")
        auth = request.headers.get("Authorization", "")
        if not hmac.compare_digest(auth.encode("utf-8", "replace"), ("Bearer " + token).encode()):
            return error(401, "Comprueba el token de emparejamiento.", {"WWW-Authenticate": "Bearer"})
        try:
            return await handler(request)
        except web.HTTPException as e:
            return error(e.status, "Petición no válida para este servidor.")
        except (ConnectionError, asyncio.CancelledError):
            raise
        except Exception as exc:
            print("Fallo en el servidor:", type(exc).__name__, file=sys.stderr)
            return error(500, "El servidor no pudo completar la petición.")

    async def headers(request, response):
        response.headers["Cache-Control"] = "private, no-store"
        response.headers["X-Content-Type-Options"] = "nosniff"

    async def library(request):
        nonlocal index, last_scan
        async with index_lock:
            if time.monotonic() - last_scan >= 5:
                try:
                    index = await asyncio.to_thread(scan, root, index)
                    last_scan = time.monotonic()
                except OSError:
                    return error(503, "Comprueba que la carpeta de música sigue disponible.")
        payload = {"tracks": [item.data for item in index.values()], "ai": bool(key)}
        data = await asyncio.to_thread(json.dumps, payload, ensure_ascii=False, separators=(",", ":"))
        return web.Response(text=data, content_type="application/json")

    async def audio(request):
        item = index.get(request.match_info["sid"])
        if not item:
            return error(404, "Esa canción no está en la biblioteca.")
        size = item.audio.stamp[2]
        value = request.headers.get("Range")
        try:
            first, last = interval(value, size)
        except ValueError:
            return error(416, "Posición de audio no disponible.",
                         {"Content-Range": f"bytes */{size}", "Accept-Ranges": "bytes"})
        try:
            fp = await asyncio.to_thread(item.audio.open)
        except (OSError, RuntimeError):
            return error(404, "El archivo ha cambiado. Sincroniza la biblioteca.")
        remaining = last - first + 1
        with fp:
            reply = web.StreamResponse(status=206 if value else 200)
            reply.content_type = MIME[item.audio.path.suffix.lower()]
            reply.content_length = remaining
            reply.headers["Accept-Ranges"] = "bytes"
            if value:
                reply.headers["Content-Range"] = f"bytes {first}-{last}/{size}"
            fp.seek(first)
            await reply.prepare(request)
            if request.method != "HEAD":
                while remaining:
                    part = await asyncio.to_thread(fp.read, min(remaining, 128 * 1024))
                    if not part:
                        reply.force_close()
                        break
                    await reply.write(part)
                    remaining -= len(part)
            await reply.write_eof()
        return reply

    async def cover(request):
        item = index.get(request.match_info["sid"])
        if item and item.cover:
            async with image_jobs:
                data = await asyncio.to_thread(jpeg, item.cover)
            if data:
                return web.Response(body=data, content_type="image/jpeg")
        return error(404, "Sin carátula disponible.")

    async def lyrics(request):
        item = index.get(request.match_info["sid"])
        if item and item.lyrics:
            async with lyric_jobs:
                data = await asyncio.to_thread(read_lyrics, item)
            if data:
                return web.Response(body=data, content_type="text/plain", charset="utf-8")
        return error(404, "Sin letra disponible. Actualiza la biblioteca si ha cambiado.")

    async def dj(request):
        if not key:
            return error(503, "Configura OPENAI_API_KEY al iniciar el servidor.")
        if request.content_type != "application/json":
            return error(415, "La petición del DJ debe usar JSON.")
        try:
            data = json.loads(await request.read())
        except (ValueError, RecursionError):
            return error(400, "JSON no válido.")
        if not isinstance(data, dict) or not (data.get("preview") is True or isinstance(data.get("current"), dict)):
            return error(400, "Falta la canción que hay que presentar.")
        note = locucion.style_note(data.get("soul"))
        if note and ((token and token in note) or (key and key in note)):
            return error(400, "Elimina los datos privados de la personalidad del DJ.")
        if speaking.locked():
            return error(429, "Hay otra locución en preparación.")
        async with speaking:
            now = time.monotonic()
            while calls and calls[0] <= now - 3600:
                calls.popleft()
            if len(calls) >= hourly:
                return error(429, "Se alcanzó el límite de locuciones por hora del servidor.")
            calls.append(now)
            try:
                result = await asyncio.to_thread(locucion.generate, key, data)
                return web.json_response(result)
            except locucion.RadioError as exc:
                print(f"DJ · {exc}", flush=True)
                return error(502, str(exc))

    app = web.Application(middlewares=[authorize], client_max_size=24 * 1024,
                          handler_args={"auto_decompress": False})
    app.on_response_prepare.append(headers)
    app.router.add_get("/v1/library", library)
    app.router.add_get("/v1/audio/{sid}", audio)
    app.router.add_get("/v1/cover/{sid}", cover)
    app.router.add_get("/v1/lyrics/{sid}", lyrics)
    app.router.add_post("/v1/dj", dj)
    return app


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("musica", nargs="?", type=Path, help="Carpeta de música. Omítela para usar solo el DJ.")
    parser.add_argument("--host", default="0.0.0.0", help="IP de escucha. Todas las interfaces IPv4 por defecto.")
    parser.add_argument("--port", type=int, default=8787)
    parser.add_argument("--cert", type=Path, help="Certificado TLS en formato PEM.")
    parser.add_argument("--key", type=Path, help="Clave privada del certificado TLS en formato PEM.")
    parser.add_argument("--nombre", help="Dominio local para la URL, por ejemplo musica.tudominio.es")
    parser.add_argument("--sin-qr", action="store_true", help="Oculta el QR de emparejamiento.")
    parser.add_argument("--nuevo-token", action="store_true", help="Reemplaza el token de todos los móviles.")
    parser.add_argument("--limite", type=int, default=40, help="Peticiones de DJ por hora, incluidas las pruebas.")
    args = parser.parse_args()
    root = args.musica.expanduser().resolve() if args.musica else None
    if root and (not root.is_dir() or not os.access(root, os.R_OK)):
        parser.error("No se puede leer esa carpeta de música.")
    if bool(args.cert) != bool(args.key):
        parser.error("Indica tanto --cert como --key para HTTPS.")
    if args.nombre and not args.cert:
        parser.error("Para usar un dominio en Android hace falta HTTPS. Indica --cert y --key.")
    if args.nombre and not re.fullmatch(r"[a-zA-Z0-9.-]+", args.nombre):
        parser.error("Escribe solo el nombre de dominio, sin protocolo ni ruta.")
    if not (1 <= args.port <= 65535) or args.limite < 1:
        parser.error("Puerto o límite incorrecto.")
    tls = None
    if args.cert:
        tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        tls.minimum_version = ssl.TLSVersion.TLSv1_2
        tls.load_cert_chain(args.cert, args.key)
    key = os.environ.get("OPENAI_API_KEY", "").strip()
    token = token_for(Path.home() / ".ondia", args.nuevo_token)
    host = args.nombre or (local_ip() if args.host == "0.0.0.0" else args.host)
    url = f"{'https' if tls else 'http'}://{host or 'IP_DEL_ORDENADOR'}:{args.port}"
    print("Ondia · Preparando la biblioteca...", flush=True)
    initial = scan(root, {})

    def ready(_):
        print(f"\nOndia · {len(initial)} pistas · DJ de OpenAI " + ("configurado" if key else "sin configurar"))
        if not tls:
            print("HTTP sin cifrar. Usa solo tu red privada de confianza o una VPN.")
        if sys.stdout.isatty():
            if not args.sin_qr and host:
                qr = qrcode.QRCode(border=4)
                qr.add_data(pairing(url, token))
                try:
                    qr.print_ascii(tty=os.name != "nt", invert=True)
                except UnicodeEncodeError:
                    pass
            print(f"Servidor    {url}\nToken       {token}\n")
            print("El QR y el token dan acceso a tu música y al DJ. Mantenlos en privado.")
        else:
            print(f"Servidor    {url}\nToken en el archivo .ondia/token de tu carpeta de usuario.")
        print("Deja esta ventana abierta. Pulsa Ctrl+C para apagar la emisora.", flush=True)

    web.run_app(application(root, token, key, initial, args.limite),
                host=args.host, port=args.port, ssl_context=tls, print=ready,
                access_log=None, shutdown_timeout=2, keepalive_timeout=12)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError) as exc:
        raise SystemExit(f"No se pudo iniciar Ondia. {exc}") from None
