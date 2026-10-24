import os
import sys
import json
import copy
import unittest
from unittest.mock import patch, MagicMock

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), '..')))

import main


def _fake_response(body):
    resp = MagicMock()
    resp.raise_for_status.return_value = None
    resp.json.return_value = body
    return resp


class TestGenerateRobot(unittest.TestCase):

    def test_sends_think_false_to_avoid_reasoning_preamble(self):
        body = {"response": "```java\npackage aibots;\npublic class Bot1 extends Robot {}\n```", "done_reason": "stop"}
        with patch("main.requests.post", return_value=_fake_response(body)) as post:
            main.generate_robot("qwen2.5-coder:7b", "Bot1", "prompt", 1, "Initial strategy generation.")
        _, kwargs = post.call_args
        self.assertEqual(kwargs["json"]["think"], False)

    def test_single_call_when_generation_completes_normally(self):
        body = {"response": "```java\npackage aibots;\npublic class Bot1 extends Robot {}\n```", "done_reason": "stop"}
        with patch("main.requests.post", return_value=_fake_response(body)) as post:
            assembled, llm_code, raw = main.generate_robot("qwen2.5-coder:7b", "Bot1", "prompt", 1, "Initial strategy generation.")
        self.assertEqual(post.call_count, 1)
        self.assertIn("public class Bot1", assembled)

    def test_retries_with_larger_budget_when_truncated(self):
        responses = [
            {"response": "", "done_reason": "length"},
            {"response": "```java\npackage aibots;\npublic class Bot1 extends Robot {}\n```", "done_reason": "stop"},
        ]
        sent_payloads = []

        def fake_post(url, json):
            sent_payloads.append(copy.deepcopy(json))
            return _fake_response(responses[len(sent_payloads) - 1])

        with patch("main.requests.post", side_effect=fake_post) as post:
            assembled, llm_code, raw = main.generate_robot("deepseek-r1:7b", "Bot1", "prompt", 1, "Initial strategy generation.")

        self.assertEqual(post.call_count, 2)
        first_predict = sent_payloads[0]["options"]["num_predict"]
        second_predict = sent_payloads[1]["options"]["num_predict"]
        self.assertGreater(second_predict, first_predict)
        self.assertIn("public class Bot1", assembled)

    def test_does_not_retry_more_than_once_when_still_truncated(self):
        truncated = _fake_response({"response": "", "done_reason": "length"})
        with patch("main.requests.post", side_effect=[truncated, truncated]) as post:
            assembled, llm_code, raw = main.generate_robot("deepseek-r1:7b", "Bot1", "prompt", 1, "Initial strategy generation.")

        self.assertEqual(post.call_count, 2)
        self.assertTrue(assembled.startswith("GENERATION_FAILED"))

    def test_sets_a_generous_num_ctx_so_the_prompt_is_not_silently_truncated(self):
        # The prompt grows every match (template + API cheat sheet + full
        # previous code + compile errors); Ollama defaults num_ctx far below
        # that, which silently drops context instead of erroring.
        body = {"response": "```java\npackage aibots;\npublic class Bot1 extends Robot {}\n```", "done_reason": "stop"}
        with patch("main.requests.post", return_value=_fake_response(body)) as post:
            main.generate_robot("qwen2.5-coder:7b", "Bot1", "prompt", 1, "Initial strategy generation.")
        _, kwargs = post.call_args
        self.assertGreaterEqual(kwargs["json"]["options"]["num_ctx"], 8192)

    def test_sets_keep_alive_so_models_are_not_idle_evicted_between_matches(self):
        # A battle round can run longer than Ollama's default 5-minute
        # keep_alive, forcing an avoidable full model reload next match.
        body = {"response": "```java\npackage aibots;\npublic class Bot1 extends Robot {}\n```", "done_reason": "stop"}
        with patch("main.requests.post", return_value=_fake_response(body)) as post:
            main.generate_robot("qwen2.5-coder:7b", "Bot1", "prompt", 1, "Initial strategy generation.")
        _, kwargs = post.call_args
        self.assertIn("keep_alive", kwargs["json"])
        self.assertNotEqual(kwargs["json"]["keep_alive"], 0)


if __name__ == "__main__":
    unittest.main()
