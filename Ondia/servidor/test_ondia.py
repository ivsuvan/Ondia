"""Pruebas locales. No abren sesiones de OpenAI ni requieren clave."""
import base64
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from urllib.parse import urlparse, parse_qs

from aiohttp.test_utils import AioHTTPTestCase
from mutagen.id3 import APIC, TIT2, TPE1, TALB, ID3
from mutagen.mp3 import MP3
from PIL import Image

from biblioteca import scan
import locucion
from ondia import application, interval, pairing, token_for, private


LONG = ("Imagínate que estás recogiendo la tienda de discos. Acabas de apagar las luces del escaparate "
        "y te queda una sola caja por cerrar. Debajo de todas esas fundas transparentes descubres el "
        "vinilo que llevabas meses buscando. ¿Vas a dejarlo ahí hasta mañana? Venga, abre un poquito la "
        "persiana. Que hoy cerramos tarde. Empezamos con Amanecer.")


def make_file(path):
    path.write_bytes(locucion.mp3(bytes(48000)))
    tags = ID3()
    tags.add(TIT2(encoding=3, text=["Por la tarde"]))
    tags.add(TPE1(encoding=3, text=["El Trío"]))
    tags.add(TALB(encoding=3, text=["Mañanas"]))
    buf = io.BytesIO()
    Image.new("RGB", (1700, 1700), "purple").save(buf, "JPEG")
    tags.add(APIC(encoding=3, mime="image/jpeg", type=3, desc="Cover", data=buf.getvalue()))
    tags.save(path)


class MusicTests(AioHTTPTestCase):
    async def get_application(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.folder = Path(self.temp.name).resolve()
        self.path = self.folder / "tema.mp3"
        self.headers = {"Authorization": "Bearer token-de-prueba"}
        make_file(self.path)
        self.entry = next(iter(scan(self.folder, {}).values())).data
        return application(self.folder, "token-de-prueba")

    async def test_auth(self):
        for path in ("/v1/library", self.entry["stream"], self.entry["cover"]):
            resp = await self.client.get(path)
            self.assertEqual(resp.status, 401)
            self.assertIn("error", await resp.json())
        self.assertEqual((await self.client.post("/v1/dj", json={})).status, 401)
        self.assertEqual((await self.client.get("/v1/audio/no-existe", headers=self.headers)).status, 404)
        wrong = {"Authorization": "Bearer otro"}
        self.assertEqual((await self.client.get("/v1/library", headers=wrong)).status, 401)

    async def test_library(self):
        result = await self.client.get("/v1/library", headers=self.headers)
        self.assertEqual(result.status, 200)
        info = await result.json()
        self.assertFalse(info["ai"])
        self.assertEqual(len(info["tracks"]), 1)
        song = info["tracks"][0]
        self.assertEqual(song["title"], "Por la tarde")
        self.assertEqual(song["artist"], "El Trío")
        self.assertEqual(song["album"], "Mañanas")
        self.assertAlmostEqual(song["duration"], 1000, delta=120)
        self.assertNotIn(str(self.folder), str(info))

    async def test_illustration(self):
        resp = await self.client.get(self.entry["cover"], headers=self.headers)
        self.assertEqual(resp.content_type, "image/jpeg")
        self.assertEqual(Image.open(io.BytesIO(await resp.read())).size, (960, 960))

    async def test_stream(self):
        audio = self.path.read_bytes()
        path = self.entry["stream"]
        resp = await self.client.get(path, headers=self.headers)
        self.assertEqual(resp.content_type, "audio/mpeg")
        self.assertEqual(resp.headers["Accept-Ranges"], "bytes")
        self.assertEqual(await resp.read(), audio)
        resp = await self.client.head(path, headers=self.headers)
        self.assertEqual(resp.content_length, len(audio))
        self.assertEqual(await resp.read(), b"")
        for spec, first, last in [("300-529", 300, 529), ("-49", len(audio) - 49, len(audio) - 1),
                                  ("658-", 658, len(audio) - 1), ("0-0", 0, 0)]:
            resp = await self.client.get(path, headers={**self.headers, "Range": "bytes=" + spec})
            self.assertEqual(resp.status, 206)
            self.assertEqual(resp.headers["Content-Range"], f"bytes {first}-{last}/{len(audio)}")
            self.assertEqual(await resp.read(), audio[first:last+1])
        resp = await self.client.get(path, headers={**self.headers, "Range": "bytes=9999999-"})
        self.assertEqual(resp.status, 416)
        self.assertEqual(resp.headers["Content-Range"], f"bytes */{len(audio)}")

    async def test_no_keys(self):
        resp = await self.client.post("/v1/dj", headers=self.headers, json={"preview": True})
        self.assertEqual(resp.status, 503)

    async def test_changed_media(self):
        self.path.write_bytes(b"otro contenido")
        resp = await self.client.get(self.entry["stream"], headers=self.headers)
        self.assertEqual(resp.status, 404)

    async def test_symlink(self):
        self.path.unlink()
        (self.folder / "otro.txt").write_text("privado")
        try:
            self.path.symlink_to(self.folder / "otro.txt")
        except OSError:
            self.skipTest("Sin permiso para crear un enlace simbólico")
        self.assertFalse(scan(self.folder, {}))
        self.assertEqual((await self.client.get(self.entry["stream"], headers=self.headers)).status, 404)


class DjTests(AioHTTPTestCase):
    async def get_application(self):
        self.auth = {"Authorization": "Bearer prueba"}
        return application(None, "prueba", "sin-gasto", hourly=1)

    async def test_only_dj(self):
        resp = await self.client.get("/v1/library", headers=self.auth)
        self.assertEqual(await resp.json(), {"tracks": [], "ai": True})
        resp = await self.client.post("/v1/dj", headers=self.auth, json={})
        self.assertEqual(resp.status, 400)
        resp = await self.client.post("/v1/dj", headers=self.auth, json={"x": "x"*30000})
        self.assertEqual(resp.status, 413)

    @patch("locucion.websocket.create_connection")
    @patch("locucion.http.client.HTTPSConnection")
    async def test_dj(self, http, ws):
        phrase = "Después de la tarde, nos quedamos con El Trío."
        response = http.return_value.getresponse.return_value
        response.status = 200
        response.read.return_value = json.dumps({
            "status": "completed", "output": [
                {"type": "message", "content": [{"type": "output_text", "text": phrase}]}]})
        ws.return_value.recv.side_effect = [
            json.dumps({"type": "session.created"}),
            json.dumps({"type": "response.output_audio.delta", "delta": base64.b64encode(bytes(48000)).decode()}),
            json.dumps({"type": "response.output_audio_transcript.done", "transcript": phrase}),
            json.dumps({"type": "response.done", "response": {"status": "completed"}})]
        payload = {"voice": "cedar", "style": "Enérgico", "current": {"title": "Por la tarde", "file": "privado"}}
        resp = await self.client.post("/v1/dj", headers=self.auth, json=payload)
        self.assertEqual(resp.status, 200)
        result = await resp.json()
        self.assertEqual(result["text"], phrase)
        self.assertGreater(MP3(io.BytesIO(base64.b64decode(result["audio"]))).info.length, .9)
        args = http.return_value.request.call_args.args
        self.assertEqual(args[1], "/v1/responses")
        self.assertNotIn("privado", str(args))
        self.assertFalse(json.loads(args[2])["store"])
        event = json.loads(ws.return_value.send.call_args.args[0])
        self.assertEqual(event["response"]["audio"]["output"]["voice"], "cedar")
        self.assertEqual(event["type"], "response.create")
        self.assertIn(locucion.KINDS["intro"].delivery, event["response"]["instructions"])
        self.assertEqual((await self.client.post("/v1/dj", headers=self.auth, json=payload)).status, 429)

    @patch("locucion.speak", return_value=(locucion.SAMPLE, b"mp3"))
    @patch("locucion.script")
    async def test_preview(self, script, speak):
        data = {"preview": True, "research": True, "kind": "story"}
        resp = await self.client.post("/v1/dj", headers=self.auth, json=data)
        self.assertEqual(resp.status, 200)
        script.assert_not_called()
        speak.assert_called_once()

    @patch("locucion.speak")
    @patch("locucion.http.client.HTTPSConnection")
    async def test_cited_story(self, http, speak):
        phrase = "El Trío grabó la primera toma en un garaje."
        url = "https://noticias.example/musica/entrevista?tema=aire"
        speak.return_value = (phrase, b"mp3")
        response = http.return_value.getresponse.return_value
        response.status = 200
        response.read.return_value = json.dumps(story(phrase + f" ([Revista]({url}))", url))
        track = {"artist": "El Trío", "title": "Por la tarde", "album": "Mañanas"}
        payload = {
            "current": {**track, "path": "privado"}, "research": True, "kind": "story",
            "previous": {"title": "privado"}, "upcoming": {"artist": "privado"},
            "listener": "privado", "station": "privado", "slot": "privado", "recent": ["privado"],
            "intent": "privado", "fact": "privado",
        }
        resp = await self.client.post("/v1/dj", headers=self.auth, json=payload)
        self.assertEqual(resp.status, 200)
        result = await resp.json()
        self.assertEqual(result["sourceUrl"], url)
        self.assertEqual(result["sourceTitle"], "Revista de música")
        self.assertEqual(result["text"], phrase)
        self.assertEqual(base64.b64decode(result["audio"]), b"mp3")
        http.return_value.request.assert_called_once()
        body = json.loads(http.return_value.request.call_args.args[2])
        self.assertNotIn("privado", str(body))
        self.assertEqual(json.loads(body["input"]), track)
        self.assertEqual(body["max_tool_calls"], 1)
        self.assertEqual(body["tool_choice"], "required")
        self.assertEqual(body["tools"][0]["type"], "web_search")
        self.assertFalse(body["store"])
        speak.assert_called_once()
        self.assertEqual(speak.call_args.args[1], phrase)
        self.assertIn(locucion.KINDS["story"].delivery, speak.call_args.args[3])

    @patch("locucion.speak")
    @patch("locucion.http.client.HTTPSConnection")
    async def test_uncited_story_costs_no_voice(self, http, speak):
        response = http.return_value.getresponse.return_value
        response.status = 200
        response.read.return_value = json.dumps(story("Sin fuente. [1]", "http://privado.example"))
        payload = {"current": {"artist": "El Trío"}, "research": True, "kind": "story"}
        resp = await self.client.post("/v1/dj", headers=self.auth, json=payload)
        self.assertEqual(resp.status, 502)
        detail = await resp.text()
        self.assertIn("fuente", detail)
        self.assertNotIn("privado", detail)
        http.return_value.request.assert_called_once()
        speak.assert_not_called()

    @patch("locucion.websocket.create_connection")
    async def test_too_long(self, ws):
        ws.return_value.recv.side_effect = [
            json.dumps({"type": "session.created"}),
            json.dumps({"type": "response.output_audio.delta", "delta": base64.b64encode(bytes(960002)).decode()})]
        resp = await self.client.post("/v1/dj", headers=self.auth, json={"preview": True})
        self.assertEqual(resp.status, 502)
        ws.return_value.close.assert_called_once()

    @patch("locucion.websocket.create_connection")
    async def test_wrong_transcript(self, ws):
        ws.return_value.recv.side_effect = [
            json.dumps({"type": "session.created"}),
            json.dumps({"type": "response.output_audio.delta", "delta": base64.b64encode(bytes(10000)).decode()}),
            json.dumps({"type": "response.output_audio_transcript.done", "transcript": "Muy distinto"}),
            json.dumps({"type": "response.done", "response": {"status": "completed"}})]
        resp = await self.client.post("/v1/dj", headers=self.auth, json={"preview": True})
        self.assertEqual(resp.status, 502)
        self.assertNotIn("sin-gasto", await resp.text())

    @patch("locucion.websocket.create_connection")
    @patch("locucion.http.client.HTTPSConnection")
    async def test_full_length_block(self, http, ws):
        response = http.return_value.getresponse.return_value
        response.status = 200
        response.read.return_value = json.dumps({
            "status": "completed", "output": [
                {"type": "message", "content": [{"type": "output_text", "text": LONG}]}]})
        chunk = base64.b64encode(bytes(48000 * 16)).decode("ascii")
        ws.return_value.recv.side_effect = [
            json.dumps({"type": "session.created"}),
            json.dumps({"type": "response.output_audio.delta", "delta": chunk}),
            json.dumps({"type": "response.output_audio.delta", "delta": chunk}),
            json.dumps({"type": "response.output_audio_transcript.done", "transcript": LONG + "…"}),
            json.dumps({"type": "response.done", "response": {"status": "completed"}})]
        payload = {"current": {"title": "Amanecer"}, "kind": "block", "length": "long",
                   "blockReason": "genre", "blockLabel": "Pop", "blockCount": 3}
        resp = await self.client.post("/v1/dj", headers=self.auth, json=payload)
        self.assertEqual(resp.status, 200)
        result = await resp.json()
        self.assertEqual(result["text"], LONG)
        self.assertAlmostEqual(MP3(io.BytesIO(base64.b64decode(result["audio"]))).info.length, 32, delta=.15)
        command = json.loads(ws.return_value.send.call_args.args[0])["response"]
        self.assertGreater(command["max_output_tokens"], 700)
        self.assertEqual(command["input"][0]["content"][0]["text"], LONG)
        self.assertIn(locucion.LENGTHS["long"].delivery, command["instructions"])
        self.assertIn(locucion.KINDS["block"].delivery, command["instructions"])
        ws.return_value.close.assert_called_once()


def story(text, url):
    return {"status": "completed", "output": [
        {"type": "web_search_call", "status": "completed"},
        {"type": "message", "content": [{"type": "output_text", "text": text, "annotations": [
            {"type": "url_citation", "url": url, "title": "Revista de música"}]}]}]}


class UnitTests(unittest.TestCase):
    def test_lengths(self):
        def words(n):
            return " ".join(["sol"] * n)

        data = {"current": {"title": "Amanecer", "artist": "La Banda"}, "recent": [LONG],
                "blockLabel": "Pop", "blockReason": "genre"}
        styles = set()
        for mode, low, high in [("short", 3, 9), ("medium", 12, 29), ("long", 38, 60)]:
            for kind in ("block", "joke", "link", "story", "detail"):
                info = locucion.context({**data, "kind": kind, "length": mode})
                self.assertEqual(info["length"], mode)
                self.assertEqual(info["recent"], [LONG])
                body = locucion.request(info, "")
                self.assertIn(f"entre {low} y {high} palabras", body["instructions"])
                self.assertNotIn("cita web", body["instructions"])
                for n in (low, high):
                    self.assertEqual(locucion.extract(story(words(n), ""), info)["text"], words(n))
                for n in (low-1, high+1):
                    self.assertRaises(locucion.RadioError, locucion.extract, story(words(n), ""), info)
            styles.add(locucion.LENGTHS[mode].delivery)
        self.assertEqual(len(styles), 3)
        long_info = locucion.context({"kind": "block", "length": "long"})
        edge = words(60).ljust(415, "a")
        self.assertEqual(locucion.extract(story(edge, ""), long_info)["text"], edge)
        self.assertRaises(locucion.RadioError, locucion.extract, story(edge+"a", ""), long_info)
        for invalid in ("extra privado", 4, None, [], {}, True):
            info = locucion.context({"kind": "block", "length": invalid})
            self.assertNotIn("length", info)
            self.assertIn("Máximo 32 palabras", locucion.request(info, "")["instructions"])
            self.assertRaises(locucion.RadioError, locucion.extract, story(LONG, ""), info)

    def test_long_research(self):
        data = {"current": {"title": "Amanecer", "artist": "La Banda", "album": "Mañanas"},
                "listener": "privado", "recent": ["privado"], "kind": "story", "length": "long",
                "research": True}
        info = locucion.context(data)
        body = locucion.request(info, "privado")
        self.assertEqual(json.loads(body["input"]), data["current"])
        self.assertEqual(body["max_tool_calls"], 1)
        self.assertNotIn("privado", str(body))
        self.assertIn("entre 38 y 60 palabras", body["instructions"])
        url = "https://noticias.example/historia"
        article = locucion.extract(story(LONG+" [1]", url), info)
        self.assertEqual(article["text"], LONG)
        self.assertEqual(article["sourceUrl"], url)
        self.assertRaises(locucion.RadioError, locucion.extract, story(LONG, ""), info)

    @patch("locucion.websocket.create_connection")
    def test_long_voice_limit(self, ws):
        ws.return_value.recv.side_effect = [
            json.dumps({"type": "session.created"}),
            json.dumps({"type": "response.output_audio.delta", "delta": base64.b64encode(bytes(48000 * 20)).decode()}),
            json.dumps({"type": "response.output_audio.delta", "delta": base64.b64encode(bytes(48000 * 12 + 2)).decode()})]
        self.assertRaises(locucion.RadioError, locucion.speak, "sin-gasto", LONG, "cedar", "")
        ws.return_value.close.assert_called_once()

    def test_performances(self):
        versions = set()
        scripts = set()
        for voice in locucion.VOICES:
            scripts.add(locucion.writing({}, "Tono", voice))
            for dialect in ("es-ES", "sur", "canarias", "libre"):
                for expression in ("natural", "soft", "bold"):
                    data = {"voice": voice, "dialect": dialect, "expression": expression, "preview": True,
                            "current": {"artist": "privado"}, "station": "privado", "research": True}
                    with patch("locucion.speak", return_value=(locucion.SAMPLE, b"mp3")) as speak, \
                            patch("locucion.script") as write:
                        locucion.generate("sin-gasto", data)
                        write.assert_not_called()
                        self.assertEqual(speak.call_args.args[1:3], (locucion.SAMPLE, voice))
                        read = speak.call_args.args[3]
                        self.assertIn(locucion.PROFILES[voice].sound, read)
                        self.assertIn(locucion.DIALECTS[dialect], read)
                        self.assertIn(locucion.EXPRESSIONS[expression], read)
                        self.assertNotIn("privado", read)
                        versions.add(read)
        self.assertEqual(len(versions), 120)
        self.assertEqual(len(scripts), 10)
        default = locucion.performance({}, "", "marin")
        self.assertIn("España peninsular", default)
        self.assertIn("Distingue", default)
        for bad in ("privado", [], None, {}, 92.4, True):
            payload = {"dialect": bad, "expression": bad, "voicePace": bad}
            self.assertEqual(locucion.performance(payload, "", "marin"), default)
            self.assertEqual(locucion.pace_of(payload), 100)
        self.assertEqual(locucion.pace_of({"voicePace": 130}), 115)
        self.assertEqual(locucion.pace_of({"voicePace": -1}), 85)

    @patch("locucion.websocket.create_connection")
    def test_speed(self, ws):
        for pace in (85, 95, 101, 115):
            ws.reset_mock()
            chunk = {"type": "response.output_audio.delta", "delta": base64.b64encode(bytes(48000)).decode()}
            ws.return_value.recv.side_effect = [
                json.dumps(event) for event in (
                    {"type": "session.updated"}, {"type": "session.created"}, {"type": "session.created"},
                    chunk, {"type": "session.updated"}, {"type": "session.updated"}, chunk,
                    {"type": "response.output_audio_transcript.done", "transcript": locucion.SAMPLE},
                    {"type": "response.done", "response": {"status": "completed"}})]
            result = locucion.generate("sin-gasto", {"voice": "ash", "preview": True, "voicePace": pace})
            self.assertAlmostEqual(MP3(io.BytesIO(base64.b64decode(result["audio"]))).info.length, 1, delta=.15)
            update, response = [json.loads(c.args[0]) for c in ws.return_value.send.call_args_list]
            self.assertEqual(update["type"], "session.update")
            self.assertEqual(update["session"]["type"], "realtime")
            audio = update["session"]["audio"]["output"]
            self.assertEqual(audio["voice"], "ash")
            self.assertEqual(audio["speed"], pace/100)
            self.assertEqual(audio["format"]["rate"], 24000)
            self.assertEqual(response["type"], "response.create")
            self.assertNotIn("audio", response["response"])
            self.assertEqual(response["response"]["input"][0]["content"][0]["text"], locucion.SAMPLE)
            ws.return_value.close.assert_called_once()

    @patch("locucion.websocket.create_connection")
    def test_model_preference(self, ws):
        mini, full = "gpt-realtime-2.1-mini", "gpt-realtime-2.1"
        for override, selection, expected in (("", None, mini), ("", "mini", mini), ("", "full", full),
                                               ("", "full&privado", mini), ("", [], mini), ("", True, mini),
                                               (mini, "full", mini), (full, "mini", full)):
            ws.reset_mock()
            ws.return_value.recv.side_effect = [json.dumps({"type": "error"})]
            data = {"voiceModel": selection, "preview": True}
            with patch.dict("os.environ", {"ONDIA_VOICE_MODEL": override}):
                self.assertRaises(locucion.RadioError, locucion.generate, "sin-gasto", data)
            self.assertEqual(ws.call_args.args[0], "wss://api.openai.com/v1/realtime?model=" + expected)
            ws.return_value.close.assert_called_once()

    def test_strict_opt_in(self):
        for config in ({"research": "true"}, {"research": 1}, {"preview": True}, {"kind": "joke"},
                       {"research": None}, {"kind": "story "}, {"research": False}):
            info = locucion.context({"kind": "story", "research": True, **config})
            self.assertNotIn("tools", locucion.request(info, ""))

    def test_citation_validation(self):
        info = locucion.context({"kind": "story", "research": True})
        url = "https://noticias.example/articulo"
        phrase = "El Trío grabó la primera toma en un garaje."
        for marker in ("", " [1]", " ([Texto](https://noticias.example/articulo))",
                       " \uE200cite\uE202turn4\uE201", " 【12†Texto】"):
            self.assertEqual(locucion.extract(story(phrase + marker, url), info)["text"], phrase)
        for bad in ("http://noticias.example", "https://privado@test.example", "javascript:alert(1)",
                    "https://localhost", "https://127.0.0.1/a", "https://foo bar.es/", "https://revista.es/%"):
            self.assertRaises(locucion.RadioError, locucion.extract, story(phrase, bad), info)
        for bad in ("SIN_FUENTE", "Una prueba [marcador]", " [1] ", "Prueba en https://noticias.example/"):
            self.assertRaises(locucion.RadioError, locucion.extract, story(bad, url), info)
        mismatch = story(phrase, url)
        mismatch["output"][1]["phase"] = "commentary"
        mismatch["output"].append({"type": "message", "content": [{"type": "output_text", "text": phrase}]})
        self.assertRaises(locucion.RadioError, locucion.extract, mismatch, info)
        info["recent"] = [phrase]
        self.assertRaises(locucion.RadioError, locucion.extract, story(phrase + " [1]", url), info)

    def test_editorial(self):
        data = {"kind": "block", "intent": "x"*500, "fact": "Apunte", "moment": "now",
                "blockReason": "genre", "blockCount": 4, "blockLabel": "Rock"}
        info = locucion.context(data)
        self.assertEqual(info["intent"], "x"*420)
        self.assertEqual(info["fact"], "Apunte")
        self.assertEqual(info["blockCount"], 4)
        self.assertEqual(info["blockLabel"], "Rock")
        self.assertEqual(info["blockReason"], "genre")
        self.assertIn("en pausa", locucion.request(info, "")["instructions"])
        info = locucion.context({**data, "blockReason": "otro"})
        self.assertEqual(info["blockReason"], "mix")
        self.assertEqual(info["blockLabel"], "")
        short = locucion.context({"kind": "short", "moment": "before"})
        self.assertNotIn("blockReason", short)
        self.assertIn("aún no ha empezado", locucion.request(short, "")["instructions"])
        self.assertRaises(locucion.RadioError, locucion.extract, story("uno dos tres cuatro " * 3, ""), short)

    def test_personalities(self):
        data = {"kind": "block", "current": {"title": "Mañana", "artist": "La Banda"},
                "previous": {"title": "Ayer"}, "intent": "Sigue el guiño del calendario.",
                "blockLabel": "medio tiempo", "blockCount": 3, "blockReason": "pulse"}
        seen = set()
        for name, persona in locucion.PERSONAS.items():
            info = locucion.context({**data, "persona": name})
            body = locucion.request(info, "Tono")
            script = body["instructions"]
            self.assertIn(persona.idea, script)
            self.assertIn("pulso aproximado", script)
            self.assertIn("recuento blockCount es opcional", script)
            self.assertNotIn(script, seen)
            seen.add(script)
            labels = json.loads(body["input"])
            self.assertEqual(labels["previous"]["title"], "Ayer")
            self.assertIn("calendario", labels["intent"])
            self.assertEqual(labels["persona"], name)
            with patch("locucion.speak", return_value=(locucion.SAMPLE, b"mp3")) as speak:
                locucion.generate("sin-gasto", {**data, "persona": name, "preview": True})
                self.assertEqual(speak.call_args.args[1], locucion.SAMPLE)
                self.assertIn(persona.delivery, speak.call_args.args[3])
        self.assertEqual(len(seen), 4)
        for wrong in (None, {}, "custom persona", [], 6):
            self.assertEqual(locucion.context({"persona": wrong})["persona"], "complice")
        self.assertEqual(locucion.context({})["persona"], "complice")

    def test_block_reasons(self):
        data = {"kind": "block", "blockReason": "pulse"}
        for label in ("ritmo tranquilo", "medio tiempo", "ritmo intenso"):
            info = locucion.context({**data, "blockLabel": label})
            self.assertEqual(info["blockReason"], "pulse")
            self.assertEqual(info["blockLabel"], label)
        for invalid in ("", "123 BPM", "metal", "/storage/privado"):
            info = locucion.context({**data, "blockLabel": invalid})
            self.assertEqual(info["blockReason"], "mix")
            self.assertEqual(info["blockLabel"], "")
        for legacy in ("artist", "album", "genre"):
            info = locucion.context({**data, "blockReason": legacy, "blockLabel": "Ejemplo"})
            self.assertEqual(info["blockReason"], legacy)
            self.assertEqual(info["blockLabel"], "Ejemplo")

    def test_personal_metadata(self):
        data = {"kind": "block", "persona": {"instrucción": "privado"}, "blockReason": "genre",
                "blockLabel": "https://privado.example", "intent": "/storage/privado",
                "fact": "mailto:privado@example.org", "recent": ["https://privado.example"]}
        self.assertNotIn("privado", str(locucion.context(data)))
        data.update(persona="canalla", fact="Primera toma.", current={"artist": "La Banda"})
        with patch("locucion.speak", return_value=("Primera toma.", b"mp3")) as speak, \
                patch("locucion.script", return_value={"text": "Primera toma."}):
            locucion.generate("sin-gasto", data)
            self.assertIn(locucion.PERSONAS["canalla"].delivery, speak.call_args.args[3])
            self.assertIn(locucion.KINDS["story"].delivery, speak.call_args.args[3])
        data.update(kind="story", research=True)
        body = locucion.request(locucion.context(data), "privado")
        for extra in ("privado", "canalla", "Primera toma.", locucion.PERSONAS["canalla"].idea):
            self.assertNotIn(extra, str(body))

    def test_ranges(self):
        for bad in ["abc", "bytes=-0", "bytes=-", "bytes=10-", "bytes=4-1", "bytes=0-1,4-6"]:
            self.assertRaises(ValueError, interval, bad, 10)
        self.assertEqual(interval("bytes=-99", 10), (0, 9))
        self.assertEqual(interval("bytes=7-9999", 10), (7, 9))

    def test_token_and_pairing(self):
        with tempfile.TemporaryDirectory() as d:
            folder = Path(d)
            token = token_for(folder)
            self.assertEqual(token, token_for(folder))
            self.assertNotEqual(token, token_for(folder, True))
            url = "http://192.168.10.2:8787"
            link = urlparse(pairing(url, token))
            self.assertEqual((link.scheme, link.netloc), ("ondia", "pair"))
            self.assertEqual(parse_qs(link.fragment), {"url": [url], "token": [token]})

    def test_lan(self):
        self.assertTrue(private("192.168.0.34"))
        self.assertTrue(private("10.0.0.1"))
        self.assertTrue(private("127.0.0.1"))
        self.assertFalse(private("1.1.1.1"))
        self.assertFalse(private("169.254.1.1"))


if __name__ == "__main__":
    unittest.main()
