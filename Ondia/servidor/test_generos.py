"""Comprobaciones locales de las etiquetas que utiliza el DJ para las tandas."""
from pathlib import Path
import tempfile
import unittest

from mutagen.flac import VCFLACDict
from mutagen.id3 import ID3, TCON, TRCK

from biblioteca import genres, scan, tagged, track_number
from locucion import mp3


class GenreTests(unittest.TestCase):
    def test_mp3_and_rescan(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp).resolve()
            path = root / "07 - Metal.mp3"
            path.write_bytes(mp3(bytes(48000)))
            old = scan(root, {})
            sid, song = next(iter(old.items()))
            self.assertEqual(song.data["genre"], "")
            self.assertEqual(song.data["trackNumber"], 0)
            tags = ID3()
            tags.add(TCON(encoding=3, text=["(9)", "Heavy Metal"]))
            tags.add(TRCK(encoding=3, text=["03/12"]))
            tags.save(path)
            current = scan(root, old)
            self.assertEqual(current[sid].data["genre"], "Metal; Heavy Metal")
            self.assertEqual(current[sid].data["trackNumber"], 3)
            self.assertIs(current[sid], scan(root, current)[sid])

    def test_mp4_and_vorbis(self):
        for tags, style, number in [
            ({"©gen": ["Latin Jazz"], "trkn": [(12, 14)]}, "Latin Jazz", 12),
            ({"genre": ["Rock", "Punk"], "tracknumber": [" 02 / 10"]}, "Rock; Punk", 2),
            ({"genre": ["<unknown>"], "tracknumber": ["A1"]}, "", 0),
            ({"tracknumber": ["-1"]}, "", 0),
            ({"trkn": [(0, 3)]}, "", 0),
            ({"tracknumber": ["9999999999"]}, "", 0),
        ]:
            with self.subTest(tags=tags):
                self.assertEqual(genres(tags), style)
                self.assertEqual(track_number(tags), number)

    def test_partial_flac_tags(self):
        tags = VCFLACDict()
        tags["AlbumArtist"] = "La banda"
        tags["TrackNumber"] = "5"
        self.assertEqual(tagged(tags, "artist", "TPE1", "©ART", "aART", "albumartist"), "La banda")
        self.assertEqual(genres(tags), "")
        self.assertEqual(track_number(tags), 5)


if __name__ == "__main__":
    unittest.main()
