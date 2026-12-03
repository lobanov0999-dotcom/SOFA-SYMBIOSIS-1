import hashlib
import importlib.util
import json
import tempfile
import unittest
from pathlib import Path

MODULE_PATH = Path(__file__).with_name("sofa_sentinel.py")
SPEC = importlib.util.spec_from_file_location("sofa_sentinel", MODULE_PATH)
sentinel = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(sentinel)


class SentinelTests(unittest.TestCase):
    def test_clean_then_changed_file_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            watched = root / "watched"
            watched.mkdir()
            target = watched / "core.txt"
            target.write_text("unchanged", encoding="utf-8")
            config = {"watch_paths": ["watched"]}
            baseline = root / "state" / "baseline.json"
            log = root / "state" / "events.jsonl"

            self.assertEqual(sentinel.initialize(config, root, baseline, log), 0)
            self.assertEqual(sentinel.check(config, root, baseline, log), 0)

            target.write_text("changed", encoding="utf-8")
            self.assertEqual(sentinel.check(config, root, baseline, log), 1)
            records = [json.loads(line) for line in log.read_text(encoding="utf-8").splitlines()]
            self.assertEqual(records[-1]["event"], "file_changed")
            self.assertEqual(records[-1]["path"], "watched/core.txt")

    def test_event_log_hash_chain_is_linked(self):
        with tempfile.TemporaryDirectory() as directory:
            log = Path(directory) / "events.jsonl"
            sentinel.append_event(log, {"timestamp": 1, "event": "one"})
            sentinel.append_event(log, {"timestamp": 2, "event": "two"})
            records = [json.loads(line) for line in log.read_text(encoding="utf-8").splitlines()]
            self.assertEqual(records[0]["previous_hash"], "0" * 64)
            self.assertEqual(records[1]["previous_hash"], records[0]["record_hash"])
            for record in records:
                expected = record.pop("record_hash")
                canonical = json.dumps(record, sort_keys=True, separators=(",", ":"))
                self.assertEqual(hashlib.sha256(canonical.encode("utf-8")).hexdigest(), expected)

    def test_path_escape_is_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            with self.assertRaises(ValueError):
                sentinel.collect(["../outside"], root)


if __name__ == "__main__":
    unittest.main()
