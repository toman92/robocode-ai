import os
import sys
import shutil
import tempfile
import unittest
from unittest.mock import patch, MagicMock

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), '..')))

import main


class TestGenerateCommentary(unittest.TestCase):
    def setUp(self):
        self.match_dir = tempfile.mkdtemp()
        self.match_history = [
            {"match_num": 1, "results": {"BotA": 20, "BotB": 5}},
        ]

    def tearDown(self):
        shutil.rmtree(self.match_dir, ignore_errors=True)

    def _write_telemetry(self, lines):
        with open(os.path.join(self.match_dir, "telemetry.log"), "w") as f:
            for line in lines:
                f.write(line + "\n")

    def _make_openai_mock(self, script_text):
        client = MagicMock()
        chat_response = MagicMock()
        chat_response.choices[0].message.content = script_text
        client.chat.completions.create.return_value = chat_response

        stream_ctx = MagicMock()
        stream_ctx.__enter__.return_value = stream_ctx
        stream_ctx.__exit__.return_value = False
        client.audio.speech.with_streaming_response.create.return_value = stream_ctx
        return client, stream_ctx

    def test_writes_cleaned_script_and_audio_from_telemetry(self):
        self._write_telemetry([
            '[TELEMETRY] {"turn": 5, "bot": "BotA", "event": "bullet_hit"}',
            '[TELEMETRY] {"turn": 6, "bot": "BotB", "event": "hit_by_bullet"}',
            '[TELEMETRY] {"turn": 40, "bot": "BotA", "event": "win"}',
        ])
        client, stream_ctx = self._make_openai_mock("Commentator: **BotA** takes the win!")

        with patch("main.OpenAI", return_value=client):
            main.generate_commentary(self.match_dir, 1, "phi4:14b", 1, self.match_history)

        script_path = os.path.join(self.match_dir, "commentary_script.txt")
        self.assertTrue(os.path.exists(script_path))
        with open(script_path) as f:
            script = f.read()
        # Leading "Commentator:" label and markdown bold markers must be stripped
        self.assertNotIn("Commentator:", script)
        self.assertNotIn("**", script)
        self.assertIn("BotA", script)

        stream_ctx.stream_to_file.assert_called_once_with(
            os.path.join(self.match_dir, "commentary.mp3")
        )

    def test_skips_api_calls_when_no_telemetry_log(self):
        with patch("main.OpenAI") as openai_ctor:
            main.generate_commentary(self.match_dir, 1, "phi4:14b", 1, self.match_history)

        openai_ctor.assert_not_called()
        self.assertFalse(os.path.exists(os.path.join(self.match_dir, "commentary_script.txt")))


if __name__ == "__main__":
    unittest.main()
