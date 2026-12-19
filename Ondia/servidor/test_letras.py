"""Letras asociadas a música propia, consultadas solo desde un móvil enlazado."""
from pathlib import Path
import tempfile
import unittest

from aiohttp.test_utils import AioHTTPTestCase

from biblioteca import MAX_LYRICS, read_lyrics, scan
from ondia import application
from test_ondia import make_file


SAMPLE = "[ar:El Trío]\n[00:00.10]Íbamos despacio.\n[00:01.00]¡Ahora a por el sol!\n"


class LyricsTests(AioHTTPTestCase):
    async def get_application(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name).resolve()
        folder = self.root / "Álbum de prueba"
        folder.mkdir()
        self.track = folder / "04. Canción.mp3"
        self.text = self.track.with_suffix(".txt")
        self.lrc = self.track.with_suffix(".LRC")
        make_file(self.track)
        self.text.write_bytes("Prueba de letra sin tiempos.".encode("utf-16"))
        self.lrc.write_bytes(SAMPLE.encode("utf-8-sig"))
        self.auth = {"Authorization": "Bearer token-local"}
        self.index = scan(self.root, {})
        self.sid, self.song = next(iter(self.index.items()))
        self.url = "/v1/lyrics/" + self.sid
        return application(self.root, "token-local", initial=self.index)

    async def test_library_and_lyrics(self):
        resp = await self.client.get("/v1/library", headers=self.auth)
        data = await resp.json()
        self.assertNotIn(str(self.root), str(data))
        self.assertNotIn(SAMPLE, str(data))
        track = data["tracks"][0]
        self.assertEqual(track["title"], "Por la tarde")
        self.assertEqual(track["artist"], "El Trío")
        self.assertEqual(track["lyrics"], self.url)
        self.assertEqual(track["cover"], "/v1/cover/" + self.sid)
        self.assertEqual(track["stream"], "/v1/audio/" + self.sid)
        resp = await self.client.get(self.url, headers=self.auth)
        self.assertEqual(resp.status, 200)
        self.assertEqual(resp.content_type, "text/plain")
        self.assertEqual(resp.charset, "utf-8")
        self.assertEqual(resp.headers["Cache-Control"], "private, no-store")
        self.assertEqual(resp.headers["X-Content-Type-Options"], "nosniff")
        self.assertEqual(await resp.read(), SAMPLE.encode())

    async def test_auth_and_unknown(self):
        for headers in ({}, {"Authorization": "Bearer equivocado"}):
            resp = await self.client.get(self.url, headers=headers)
            self.assertEqual(resp.status, 401)
            self.assertNotIn(SAMPLE, await resp.text())
        resp = await self.client.get("/v1/lyrics/otro.txt", headers=self.auth)
        self.assertEqual(resp.status, 404)
        self.assertNotIn(str(self.root), await resp.text())
        self.assertEqual((await self.client.head(self.url)).status, 401)

    async def test_incremental_scan(self):
        self.assertIs(scan(self.root, self.index)[self.sid], self.song)
        self.lrc.unlink()
        self.assertEqual((await self.client.get(self.url, headers=self.auth)).status, 404)
        updated = scan(self.root, self.index)
        self.assertEqual(read_lyrics(updated[self.sid]).decode(), "Prueba de letra sin tiempos.")
        self.assertEqual(updated[self.sid].data, self.song.data)
        self.text.unlink()
        # Ni archivos de otras carpetas ni letras con nombres parecidos.
        (self.root / self.text.name).write_text("Otra letra", encoding="utf-8")
        (self.track.parent / "04. Canción (copia).txt").write_text("Copia", encoding="utf-8")
        empty = scan(self.root, updated)
        self.assertNotIn("lyrics", empty[self.sid].data)
        self.assertEqual(empty[self.sid].data["artist"], "El Trío")
        self.lrc.write_bytes(SAMPLE.encode("utf-16"))
        fresh = scan(self.root, empty)
        self.assertEqual(fresh[self.sid].data, self.song.data)
        self.assertEqual(read_lyrics(fresh[self.sid]), SAMPLE.encode())

    async def test_unavailable_audio_and_changed_sidecar(self):
        self.track.unlink()
        self.assertEqual((await self.client.get(self.url, headers=self.auth)).status, 404)
        make_file(self.track)
        new = scan(self.root, self.index)[self.sid]
        self.lrc.write_bytes(b"distinto")
        self.assertIsNone(read_lyrics(new))

    async def test_limits_and_encoding(self):
        self.text.unlink()
        for invalid in (b"", b"x" * (MAX_LYRICS + 1), b"\x00\x01", b"\xfc\x81", b"\xff\xfe\xff",
                        b"\n\t ", ("界" * 200000).encode("utf-16")):
            with self.subTest(length=len(invalid)):
                self.lrc.write_bytes(invalid)
                entry = scan(self.root, self.index)[self.sid]
                self.assertIsNone(read_lyrics(entry))
        self.lrc.write_bytes(b"x" * MAX_LYRICS)
        self.assertEqual(len(read_lyrics(scan(self.root, self.index)[self.sid])), MAX_LYRICS)

    async def test_symlink(self):
        self.lrc.unlink()
        try:
            self.lrc.symlink_to(self.text)
        except OSError:
            self.skipTest("Faltan permisos para crear enlaces")
        self.assertEqual((await self.client.get(self.url, headers=self.auth)).status, 404)
        self.assertEqual(scan(self.root, self.index)[self.sid].lyrics.path, self.text)
        self.text.unlink()
        self.assertNotIn("lyrics", scan(self.root, self.index)[self.sid].data)

    async def test_hardlink(self):
        import os
        self.text.unlink()
        try:
            os.link(self.lrc, self.root / "copia.txt")
        except OSError:
            self.skipTest("Sistema de archivos sin enlaces duros")
        self.assertEqual((await self.client.get(self.url, headers=self.auth)).status, 404)
        self.assertNotIn("lyrics", scan(self.root, self.index)[self.sid].data)


if __name__ == "__main__":
    unittest.main()
