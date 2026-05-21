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

    def test_assemble_code_strategy_only(self):
        template = "public class [NAME] extends AdvancedRobot {\n    // SECTION 2: YOUR STRATEGY LOGIC GOES HERE\n    // END OF STRATEGY LOGIC\n}"
        llm_code = "ahead(50);\nfire(1);"
        assembled = assemble_code("MyBot", llm_code, template)
        self.assertIn("ahead(50);\nfire(1);", assembled)
        self.assertIn("public class MyBot", assembled)
        
    def test_assemble_code_full_class(self):
        template = "public class [NAME] extends AdvancedRobot {}"
        llm_code = "public class WrongName extends TeamRobot {\n  // Custom base class\n}"
        assembled = assemble_code("MyBot", llm_code, template)
        # Should rename class to MyBot, but keep TeamRobot
        self.assertIn("public class MyBot extends TeamRobot", assembled)

if __name__ == '__main__':
    unittest.main()
