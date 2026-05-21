
import unittest
import json
import re

# Mocking the part of generate_commentary that parses events and calculates stats
def extract_stats_from_events(events):
    stats = {}
    for e in events:
        bot = e.get("bot", "Unknown")
        if bot not in stats:
            stats[bot] = {"hits_landed": 0, "hits_received": 0, "rams": 0, "wall_crashes": 0, "wins": 0}
        
        evt = e.get("event")
        if evt == "bullet_hit":
            stats[bot]["hits_landed"] += 1
        elif evt == "hit_by_bullet":
            stats[bot]["hits_received"] += 1
        elif evt == "hit_robot":
            stats[bot]["rams"] += 1
        elif evt == "hit_wall":
            stats[bot]["wall_crashes"] += 1
        elif evt == "win":
            stats[bot]["wins"] += 1
    return stats

class TestCommentaryLogic(unittest.TestCase):
    def test_stats_extraction(self):
        events = [
            {"turn": 10, "bot": "BotA", "event": "bullet_hit", "target": "BotB"},
            {"turn": 11, "bot": "BotB", "event": "hit_by_bullet", "shooter": "BotA"},
            {"turn": 20, "bot": "BotB", "event": "hit_robot", "target": "BotA"},
            {"turn": 25, "bot": "BotA", "event": "hit_wall"},
            {"turn": 30, "bot": "BotA", "event": "win"}
        ]
        stats = extract_stats_from_events(events)
        
        self.assertEqual(stats["BotA"]["hits_landed"], 1)
        self.assertEqual(stats["BotA"]["wall_crashes"], 1)
        self.assertEqual(stats["BotA"]["wins"], 1)
        self.assertEqual(stats["BotB"]["hits_received"], 1)
        self.assertEqual(stats["BotB"]["rams"], 1)

if __name__ == "__main__":
    unittest.main()
