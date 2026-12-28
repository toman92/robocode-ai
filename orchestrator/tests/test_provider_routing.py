import os
import sys
import unittest
from types import SimpleNamespace
from unittest.mock import MagicMock, patch

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
import main as orchestrator


SAMPLE_JAVA = "```java\npublic class TestBot extends Robot { public void run() { ahead(50); } }\n```"


class TestProviderRouting(unittest.TestCase):
    def test_parse_model_spec(self):
        self.assertEqual(orchestrator.parse_model_spec("yi-coder:9b"), ("ollama", "yi-coder:9b"))
        self.assertEqual(orchestrator.parse_model_spec("ollama/qwen3.5:4b"), ("ollama", "qwen3.5:4b"))
        self.assertEqual(orchestrator.parse_model_spec("gemini/gemini-flash-latest"), ("gemini", "gemini-flash-latest"))
        self.assertEqual(
            orchestrator.parse_model_spec("openrouter/anthropic/claude-haiku-4.5"),
            ("openrouter", "anthropic/claude-haiku-4.5"),
        )
        self.assertEqual(orchestrator.parse_model_spec("openai/gpt-4o-mini"), ("openai", "gpt-4o-mini"))

    def test_generate_robot_gemini_uses_header_auth(self):
        mock_resp = MagicMock()
        mock_resp.raise_for_status.return_value = None
        mock_resp.json.return_value = {
            "candidates": [{"content": {"parts": [{"text": SAMPLE_JAVA}]}}]
        }
        with patch.dict(os.environ, {"GEMINI_API_KEY": "test-gem-key"}), \
             patch.object(orchestrator.requests, "post", return_value=mock_resp) as mock_post:
            assembled, _, _ = orchestrator.generate_robot("gemini/gemini-flash-latest", "GemBot", "prompt", 1, "test")

        self.assertIn("package aibots;", assembled)
        self.assertIn("public class GemBot", assembled)
        call_url = mock_post.call_args.args[0]
        call_headers = mock_post.call_args.kwargs["headers"]
        self.assertNotIn("key=", call_url)
        self.assertEqual(call_headers["x-goog-api-key"], "test-gem-key")

    def test_generate_robot_openrouter(self):
        mock_client = MagicMock()
        mock_client.chat.completions.create.return_value = SimpleNamespace(
            choices=[SimpleNamespace(message=SimpleNamespace(content=SAMPLE_JAVA))]
        )
        with patch.dict(os.environ, {"OPENROUTER_API_KEY": "test-or-key"}), \
             patch.object(orchestrator, "OpenAI", return_value=mock_client) as mock_openai:
            assembled, _, _ = orchestrator.generate_robot(
                "openrouter/anthropic/claude-haiku-4.5", "ClaudeBot", "prompt", 1, "test"
            )

        self.assertIn("public class ClaudeBot", assembled)
        mock_openai.assert_called_once_with(base_url="https://openrouter.ai/api/v1", api_key="test-or-key")
        self.assertEqual(
            mock_client.chat.completions.create.call_args.kwargs["model"],
            "anthropic/claude-haiku-4.5",
        )


if __name__ == "__main__":
    unittest.main()
