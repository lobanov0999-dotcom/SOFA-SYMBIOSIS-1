import unittest
from phase_scheduler_chunked_experiment import phase_for, simulate, build_report

class ChunkedSchedulerTests(unittest.TestCase):
    def test_core10_phase_mapping_preserved(self):
        self.assertEqual(
            ["6", "9", "3", "6", "9", "3", "6", "9", "3", "3"],
            [phase_for("core10_chunked", i) for i in range(1, 11)]
        )

    def test_chunked_peak_is_bounded(self):
        for items in (30, 100, 1000):
            r = simulate("core10_chunked", items, 60, 0.02)
            self.assertLessEqual(r.peak_inspections_per_tick, (items + 2) // 3)

    def test_all_engines_reach_consistency_after_drain(self):
        for rate in (0.0, 0.02, 0.1, 1.0):
            for engine in ("binary", "strict_369", "core10_original", "core10_chunked"):
                r = simulate(engine, 50, 30, rate)
                self.assertTrue(r.final_consistent, (engine, rate))

    def test_chunked_does_not_exceed_budget_under_heavy_load(self):
        r = simulate("core10_chunked", 100, 100, 1.0)
        self.assertLessEqual(r.peak_inspections_per_tick, 34)
        self.assertTrue(r.final_consistent)

    def test_report_has_nine_workloads_and_all_are_consistent(self):
        report = build_report(ticks=30)
        self.assertEqual(9, len(report["results"]))
        self.assertTrue(all(row["all_finish_consistent"] for row in report["results"]))

if __name__ == "__main__":
    unittest.main()
