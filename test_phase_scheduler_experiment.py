import unittest
from phase_scheduler_experiment import phase_for, simulate, build_report

class PhaseSchedulerTests(unittest.TestCase):
    def test_strict_sequence(self):
        self.assertEqual(["3", "6", "9"] * 3,
                         [phase_for("phase369", i) for i in range(1, 10)])

    def test_exact_core10_sequence_and_rollover_duplicate(self):
        self.assertEqual(
            ["6", "9", "3", "6", "9", "3", "6", "9", "3", "3"],
            [phase_for("core10_actual", i) for i in range(1, 11)]
        )

    def test_actual_core10_phase_counts_per_ten_ticks(self):
        r = simulate("core10_actual", 30, 10, 0.02)
        self.assertEqual({"3": 4, "6": 3, "9": 3}, r.phase_counts)

    def test_actual_cycle_has_nine_full_scans_in_thirty_ticks(self):
        actual = simulate("core10_actual", 20, 30, 0.02)
        strict = simulate("phase369", 20, 30, 0.02)
        binary = simulate("binary", 20, 30, 0.02)
        self.assertEqual(9, actual.full_scan_inspections // 20)
        self.assertEqual(10, strict.full_scan_inspections // 20)
        self.assertEqual(10, binary.full_scan_inspections // 20)

    def test_all_engines_finish_consistent(self):
        for rate in (0.0, 0.02, 0.1, 1.0):
            for engine in ("phase369", "core10_actual", "binary"):
                r = simulate(engine, 50, 30, rate)
                self.assertTrue(r.final_consistent, (engine, rate))

    def test_report_covers_three_volumes_and_loads(self):
        r = build_report(ticks=30)
        self.assertEqual(9, len(r["results"]))
        self.assertTrue(all(x["all_finish_consistent"] for x in r["results"]))

if __name__ == "__main__":
    unittest.main()
