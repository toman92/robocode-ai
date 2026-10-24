import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), '..')))

import main


class TestVramFootprint(unittest.TestCase):

    def _write_config(self, body):
        f = tempfile.NamedTemporaryFile(mode="w", suffix=".yaml", delete=False)
        f.write(body)
        f.close()
        self.addCleanup(os.remove, f.name)
        return f.name

    def test_warns_when_combined_size_exceeds_threshold(self):
        path = self._write_config(
            "models:\n"
            '  YiCoder_9b: "yi-coder:9b" # 5.0 GB\n'
            '  CodeGemma_7b: "codegemma:7b" # 5.0 GB\n'
        )
        warning = main.check_vram_footprint(path, ["YiCoder_9b", "CodeGemma_7b"])
        self.assertIsNotNone(warning)
        self.assertIn("10.0", warning)
        self.assertIn("YiCoder_9b", warning)
        self.assertIn("CodeGemma_7b", warning)

    def test_no_warning_when_combined_size_fits(self):
        path = self._write_config(
            "models:\n"
            '  Phi4Mini_3_8b: "phi4-mini:3.8b" # 2.5 GB\n'
            '  Nemotron3Nano_4b: "nemotron-3-nano:4b" # 2.8 GB\n'
        )
        warning = main.check_vram_footprint(path, ["Phi4Mini_3_8b", "Nemotron3Nano_4b"])
        self.assertIsNone(warning)

    def test_no_warning_when_size_annotation_missing(self):
        path = self._write_config(
            "models:\n"
            '  YiCoder_9b: "yi-coder:9b" # 5.0 GB\n'
            '  MysteryModel: "mystery:1b"\n'
        )
        warning = main.check_vram_footprint(path, ["YiCoder_9b", "MysteryModel"])
        self.assertIsNone(warning)

    def test_no_warning_when_config_missing(self):
        warning = main.check_vram_footprint("/nonexistent/config.yaml", ["YiCoder_9b", "CodeGemma_7b"])
        self.assertIsNone(warning)


if __name__ == "__main__":
    unittest.main()
