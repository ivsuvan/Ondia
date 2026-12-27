"""Contrato de salida del servidor. Sin llamadas de red ni síntesis de audio."""
from pathlib import Path
import sys
import types
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "servidor"))
# Los tests de cabina sustituyen la red y el codificador. Solo hacen falta
# las clases de excepción que la función generate usa al manejar un error.
sys.modules["lameenc"] = types.ModuleType("lameenc")
ws = sys.modules["websocket"] = types.ModuleType("websocket")
for exc in ("WebSocketTimeoutException", "WebSocketBadStatusException", "WebSocketException"):
    setattr(ws, exc, type(exc, (Exception,), {}))

import locucion
import test_soul


class BridgePrompt(unittest.TestCase):
    def test_outro(self):
        data = {"outro": True, "moment": "now", "kind": "short", "length": "long",
                "soul": "Tono tranquilo. Sin bromas.",
                "current": {"title": "Empieza aquí", "artist": "Aurora"},
                "upcoming": {"title": "Previsión caducada"}}
        ctx = locucion.context(data)
        self.assertEqual(ctx["length"], "short")
        self.assertEqual(ctx["moment"], "outro")
        self.assertIsNone(ctx["upcoming"])
        request = locucion.request(ctx, "Cercano")
        self.assertIn("está terminando", request["instructions"])
        self.assertNotIn("aún no ha empezado", request["instructions"])
        self.assertNotIn("caducada", request["input"])
        phrase = "Ahí queda Empieza aquí."
        reply = test_soul.Personality.reply
        self.assertEqual(locucion.extract(reply(phrase), ctx)["text"], phrase)
        for bad in ("La siguiente es Luna.", "Y ahora llega Nube.", "Te dejo con Sol."):
            with self.assertRaises(locucion.RejectedScript):
                locucion.extract(reply(bad), ctx)
        self.assertEqual(locucion.backup_credit(ctx)["text"], phrase)


if __name__ == "__main__":
    suite = unittest.defaultTestLoader
    tests = suite.loadTestsFromModule(test_soul)
    tests.addTests(suite.loadTestsFromTestCase(BridgePrompt))
    if not unittest.TextTestRunner().run(tests).wasSuccessful():
        sys.exit(1)
