import json
import os
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "video")))
import produce_episode  # noqa: E402
import render_vs_card  # noqa: E402
import upload_youtube  # noqa: E402


class TestVideoPipeline(unittest.TestCase):
    def test_is_interesting_match_filters_duds_and_disabled(self):
        good_rows = [
            {"bullet_dmg": "200", "ram_dmg": "10"},
            {"bullet_dmg": "50", "ram_dmg": "0"},
        ]
        dud_rows = [
            {"bullet_dmg": "0", "ram_dmg": "0"},
            {"bullet_dmg": "0", "ram_dmg": "0"},
        ]
        self.assertTrue(render_vs_card.is_interesting_match(good_rows, 20))
        self.assertFalse(render_vs_card.is_interesting_match(dud_rows, 20))

        with tempfile.NamedTemporaryFile("w", suffix=".log", delete=False) as tf:
            tf.write("aibots.DeepseekCoder_6_7b has been disabled because of errors\n")
            log_path = Path(tf.name)
        try:
            self.assertFalse(render_vs_card.is_interesting_match(good_rows, 20, log_path))
        finally:
            log_path.unlink(missing_ok=True)

    def test_build_default_slug(self):
        slug = produce_episode.build_default_slug("GPTLuna", "ClaudeHaiku", date_str="20261228")
        self.assertEqual(slug, "20261228_GPTLuna_vs_ClaudeHaiku")

    def test_upload_skips_when_receipt_exists(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            ep_dir = Path(tmpdir)
            receipt = {"episode_video_id": "abc123", "episode_url": "https://youtu.be/abc123"}
            (ep_dir / "youtube_upload.json").write_text(json.dumps(receipt), encoding="utf-8")

            with patch.object(upload_youtube, "upload_video") as mock_upload:
                result = upload_youtube.upload_episode_bundle(ep_dir, youtube=object())

            mock_upload.assert_not_called()
            self.assertEqual(result["episode_video_id"], "abc123")


if __name__ == "__main__":
    unittest.main()
