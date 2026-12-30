"""Exercise the mobile batch request against the gateway without running ComfyUI."""
import copy
import io
import json
import sys
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "gateway"))
import api_v1
import mobile


class BatchRequestTests(unittest.TestCase):
    graph = {
        "1": {"class_type": "CLIPTextEncode", "inputs": {"text": "before"}},
        "2": {"class_type": "KSampler", "inputs": {"seed": 0, "positive": ["1", 0]}},
        "3": {"class_type": "RandomNoise", "inputs": {"noise_seed": 1}},
    }

    def submit(self, text, seed, randomize):
        edits = {"1": {"text": text}, "2": {"seed": seed}, "3": {"noise_seed": seed}}
        body = json.dumps(dict(preset="example", edits=edits, random_seed=randomize)).encode()
        req = SimpleNamespace(command="POST", headers={"Content-Length": len(body)}, rfile=io.BytesIO(body))
        with patch.object(mobile, "load_preset", return_value=copy.deepcopy(self.graph)), \
             patch.object(mobile, "capture_prompt"), \
             patch.object(api_v1, "_submit_prompt", return_value=(200, {"prompt_id": "example"})) as submit, \
             patch.object(api_v1, "_json") as response:
            api_v1.ep_jobs(req, {})
            self.assertTrue(response.call_args.args[1]["ok"], response.call_args)
            return submit.call_args.args[0]

    def test_explicit_seeds_and_prompts(self):
        for index, text in enumerate(["A", "A", "B", "B"]):
            seed = 9_007_199_254_740_988 + index
            graph = self.submit(text, seed, False)
            self.assertEqual(graph["1"]["inputs"]["text"], text)
            self.assertEqual(graph["2"]["inputs"]["seed"], seed)
            self.assertEqual(graph["3"]["inputs"]["noise_seed"], seed)
            self.assertEqual(graph["2"]["inputs"]["positive"], ["1", 0])

    def test_random_seeds(self):
        with patch.object(mobile.random, "randint", side_effect=[102, 103]):
            graph = self.submit("current", 0, True)
        self.assertEqual(graph["2"]["inputs"]["seed"], 102)
        self.assertEqual(graph["3"]["inputs"]["noise_seed"], 103)


if __name__ == "__main__":
    unittest.main()
