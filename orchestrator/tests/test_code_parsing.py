import unittest
import sys
import os

# Add parent directory to path so we can import main
sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), '..')))
from main import clean_code, assemble_code

class TestCodeParsing(unittest.TestCase):

    def test_clean_code_with_backticks(self):
        raw = "```java\npackage aibots;\npublic class TestBot extends AdvancedRobot {\n}\n```"
        cleaned = clean_code(raw)
        self.assertIn("public class TestBot", cleaned)
        self.assertNotIn("```", cleaned)

    def test_clean_code_without_backticks(self):
        raw = "Sure, here is the strategy:\nahead(100);\nturnRight(90);"
        cleaned = clean_code(raw)
        self.assertEqual(cleaned, "ahead(100);\nturnRight(90);")

    def test_clean_code_unbalanced_braces(self):
        raw = "```java\npackage aibots;\npublic class TestBot extends Robot {\n  public void run() {\n    ahead(100);\n```"
        cleaned = clean_code(raw)
        # Should auto-balance
        self.assertEqual(cleaned.count('{'), cleaned.count('}'))

    def test_clean_code_strips_think_block_and_its_decoy_fence(self):
        # Reasoning models (DeepSeek-R1, Qwen3, ...) emit a <think> block before
        # the real answer, and often sketch decoy code inside it.
        raw = (
            "<think>\n"
            "Let me sketch an idea first:\n"
            "```java\nclass Scratch { }\n```\n"
            "Okay now the real plan.\n"
            "</think>\n"
            "```java\npackage aibots;\npublic class TestBot extends Robot {\n}\n```"
        )
        cleaned = clean_code(raw)
        self.assertIn("public class TestBot", cleaned)
        self.assertNotIn("Scratch", cleaned)
        self.assertNotIn("<think>", cleaned)

    def test_clean_code_handles_unclosed_think_block(self):
        # Generation cut off (num_predict exhausted) while still "thinking" --
        # there is no real answer to recover.
        raw = "<think>\nStill reasoning about the best opening move and never got to..."
        cleaned = clean_code(raw)
        self.assertEqual(cleaned, "")

    def test_clean_code_prefers_largest_fenced_block(self):
        raw = (
            "Here's a tiny snippet:\n```java\nint x = 1;\n```\n"
            "And here's the full bot:\n"
            "```java\npackage aibots;\npublic class TestBot extends Robot {\n"
            "  public void run() { ahead(10); }\n}\n```"
        )
        cleaned = clean_code(raw)
        self.assertIn("public class TestBot", cleaned)
        self.assertNotIn("int x = 1;", cleaned)

    def test_assemble_code_full_class(self):
        # Current architecture always has the LLM emit the FULL class (see v1-v11
        # prompts); assemble_code's job is just to force the class name/package.
        llm_code = "public class WrongName extends TeamRobot {\n  // Custom base class\n}"
        assembled = assemble_code("MyBot", llm_code)
        # Should rename class to MyBot, but keep TeamRobot
        self.assertIn("public class MyBot extends TeamRobot", assembled)
        self.assertIn("package aibots;", assembled)

if __name__ == '__main__':
    unittest.main()
