"""Pruebas sin pesos. Ejecuta con python3 -B test/studio_worker.py, NumPy y soundfile."""
import base64
import io
import json
import os
from pathlib import Path
import tempfile
import sys
from types import SimpleNamespace
import unittest
from unittest.mock import patch
import wave
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "studio"))
import worker


def tone(length=1, rate=48000, pitch=221.5, amplitude=.08):
    return (np.sin(2*np.pi*pitch*np.arange(round(length*rate))/rate)*amplitude).astype(np.float32)


class FakeDecoder:
    def __init__(self):
        self.setup_cache(1, 8192, "cpu", "float32")

    def setup_cache(self, batch, size, device, dtype):
        self.kv_cache = SimpleNamespace(max_length=size, kv_cache=SimpleNamespace(dtype=dtype))


class FakeVoice:
    def __init__(self):
        self.calls = []
        self.tts_model = SimpleNamespace(config=SimpleNamespace(max_length=8192),
                                         device="cpu", text_tokenizer=list,
                                         base_lm=FakeDecoder(), residual_lm=FakeDecoder())

    def generate(self, **kw):
        self.calls.append(kw)
        return tone()


class WorkerTests(unittest.TestCase):
    def setUp(self):
        self.model = FakeVoice()
        self.seeds = []

    def run_job(self, **options):
        request = {"id": 5, "text": "¿Quién se apunta al concierto?", **options}
        return worker.reply(self.model, json.dumps(request).encode(), self.seeds.append)

    def test_design(self):
        result = self.run_job(description="warm (medium pitch)", instructions="happy",
                              seed=298, text="¡Menuda canción!")
        self.assertEqual(self.seeds, [298])
        self.assertEqual(result["id"], 5)
        with wave.open(io.BytesIO(base64.b64decode(result["wav"])), "rb") as wav:
            self.assertEqual(wav.getparams()[:4], (1, 2, 48000, 48000))
        self.assertEqual(self.model.calls[0]["text"], "(warm medium pitch, happy)¡Menuda canción!")
        self.assertIsNone(self.model.calls[0]["reference_wav_path"])

    def test_attention(self):
        net = self.model.tts_model
        worker.size_attention(net, "hola", 100, False)
        self.assertEqual(net.base_lm.kv_cache.max_length, 512)
        worker.size_attention(net, "x" * 230, 220, True)
        self.assertEqual(net.base_lm.kv_cache.max_length, 1024)
        self.assertEqual(net.residual_lm.kv_cache.max_length, 1024)
        self.assertRaises(worker.StudioError, worker.size_attention, net, "x" * 8000, 220, True)

    def test_clone(self):
        with tempfile.TemporaryDirectory() as folder:
            filename = str(Path(folder) / "sample.wav")
            with wave.open(filename, "wb") as stream:
                stream.setparams((1, 2, 16000, 0, "NONE", ""))
                stream.writeframes((tone(2, 16000) * 32767).astype("<i2").tobytes())
            out = self.run_job(reference=filename, description="ignored", instructions="intimate",
                               text="(humor) Lo vais a ver.")
            self.assertIn("wav", out)
            self.assertEqual(self.model.calls[0]["text"], "(intimate)humor Lo vais a ver.")
            self.assertEqual(self.model.calls[0]["reference_wav_path"], filename)

    def test_saved_reference_cache(self):
        cache, jobs = [], []
        net = self.model.tts_model

        def build(**kwargs):
            cache.append(kwargs)
            return {"mode": "reference", "id": len(cache)}

        def generate(**kwargs):
            jobs.append(kwargs)
            wave = SimpleNamespace(squeeze=lambda dim: SimpleNamespace(cpu=lambda:
                                   SimpleNamespace(numpy=lambda: tone())))
            return wave, None, None

        net.build_prompt_cache = build
        net.generate_with_prompt_cache = generate
        with tempfile.TemporaryDirectory() as root:
            directory = Path(root) / "voces"
            directory.mkdir()
            name = directory / "propia.wav"

            def record(filename, pitch):
                with wave.open(str(filename), "wb") as stream:
                    stream.setparams((1, 2, 16000, 0, "NONE", ""))
                    stream.writeframes((tone(3, 16000, pitch) * 32767).astype("<i2").tobytes())

            story = "Aquí tienes otra canción para la mañana. " * 8
            record(name, 173)
            self.assertIn("wav", self.run_job(reference=str(name), text=story))
            self.assertGreater(len(jobs), 1)
            self.assertIn("wav", self.run_job(reference=str(name)))
            self.assertEqual(len(cache), 1)
            self.assertTrue(all(job["prompt_cache"] is jobs[0]["prompt_cache"] for job in jobs))
            self.assertTrue(all(job["inference_timesteps"] == 8 for job in jobs))
            record(name, 300)
            self.assertIn("wav", self.run_job(reference=str(name)))
            self.assertEqual(len(cache), 2)
            self.assertEqual(jobs[-1]["prompt_cache"]["id"], 2)
            draft = Path(root) / "temporal.wav"
            record(draft, 245)
            self.assertIn("wav", self.run_job(reference=str(draft), text=story))
            self.assertEqual(len(cache), 3)
            self.assertIsNone(self.model._ondia_reference)
            name.unlink()
            self.assertIn("error", self.run_job(reference=str(name)))

    def test_cancel_pipe_and_reuse(self):
        read_fd, write_fd = os.pipe()
        self.addCleanup(os.close, read_fd)
        self.addCleanup(os.close, write_fd)
        cancel = worker.CancelPipe(read_fd)
        os.write(write_fd, b"descartada\nprim")
        self.assertFalse(cancel("primera"))
        os.write(write_fd, b"era\n")
        self.assertTrue(cancel("primera"))
        self.assertFalse(cancel("primera"))
        hooks, messages = [], []

        def register(hook):
            hooks.append(hook)
            return SimpleNamespace(remove=lambda: hooks.remove(hook))

        def generate(**kwargs):
            self.assertEqual(len(hooks), 1)
            hooks[0](None, None)
            os.write(write_fd, b"anterior\n")
            hooks[0](None, None)
            return tone()

        self.model.tts_model.feat_decoder = SimpleNamespace(register_forward_pre_hook=register)
        self.model.generate = generate

        def run(label):
            line = json.dumps(dict(id=label, text="No divulgar la frase.")).encode()
            return worker.reply(self.model, line, self.seeds.append, messages.append, cancel)

        with patch.object(worker.time, "monotonic", side_effect=range(0, 60, 2)):
            self.assertEqual(run("anterior"), dict(id="anterior", cancelled=True))
            self.assertEqual(hooks, [])
            self.assertIn("wav", run("siguiente"))
            self.assertEqual(hooks, [])
        self.assertTrue(any(m["phase"] == "step" for m in messages))
        self.assertEqual(messages[-1]["phase"], "encode")
        self.assertNotIn("divulgar", str(messages))

    def test_errors_do_not_echo_data(self):
        self.assertNotIn("SECRET", self.run_job(reference="/SECRET/file.wav")["error"])
        for bad in (0, float("nan"), -1, 9.5, "0.85"):
            self.assertIn("error", self.run_job(speed=bad))
        self.assertIn("error", self.run_job(text=""))
        self.assertIn("error", self.run_job(text="a"*2000))
        self.assertIn("error", self.run_job(id={"fake": 7}))
        self.assertIn("error", worker.reply(self.model, b"{x", None))
        self.assertIn("wav", self.run_job(id="uuid_5432"))

    def test_memory_failure(self):
        for exc in (MemoryError(), RuntimeError("MPS backend out of memory /SECRET/location")):
            with patch.object(self.model, "generate", side_effect=exc):
                result = self.run_job()
                self.assertTrue(result["restart"])
                self.assertIn("memoria", result["error"])
                self.assertNotIn("SECRET", result["error"])

    def test_pace(self):
        x = tone()
        for speed in (.8, .85, .95, 1, 1.15, 1.25):
            changed = worker.change_speed(x, speed)
            self.assertEqual(len(changed), round(48000/speed))
            spectrum = np.abs(np.fft.rfft(changed*np.hanning(len(changed))))
            self.assertLess(abs(np.argmax(spectrum)*48000/len(changed)-221.5), 1.5)

    def test_trim_gain_invalid_and_limit(self):
        x = np.concatenate((tone(3)*0, tone(2, amplitude=1.5), tone(8)*0))
        cut = worker.edges(x)
        self.assertLess(len(cut), 48000*2.23)
        self.assertGreaterEqual(len(cut), 48000*2)
        pcm = np.frombuffer(worker.encode([cut], 1), dtype="<i2", offset=44)
        self.assertLess(np.max(np.abs(pcm)), 29000)
        for signal in (np.zeros(48000), np.full(48000, float("nan")), np.ones(90)):
            self.assertRaises(worker.StudioError, worker.edges, signal)
        self.assertRaises(worker.StudioError, worker.encode, [cut]*40, 1)

    def test_phrases(self):
        story = ("¿Y ahora qué toca? Una guitarra con ganas de salir a la calle. " * 12).strip()
        self.assertIn("wav", self.run_job(text=story))
        lines = [obj["text"] for obj in self.model.calls]
        self.assertEqual(" ".join(lines), story)
        self.assertTrue(all(len(line) <= 230 for line in lines))
        self.assertTrue(all(line.endswith((".", "?")) for line in lines))
        self.assertIn("error", self.run_job(text="x"*231))


if __name__ == "__main__":
    unittest.main()
