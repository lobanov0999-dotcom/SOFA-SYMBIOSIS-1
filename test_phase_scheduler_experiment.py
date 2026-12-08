import unittest
from phase_scheduler_experiment import simulate, build_report

class PhaseSchedulerTests(unittest.TestCase):
    def test_strict_phases_repeat_3_6_9(self):
        r = simulate("phase369", 30, 9, 0.02)
        self.assertEqual({"3": 3, "6": 3, "9": 3}, r.phase_counts)

    def test_actual_core10_phase_sequence_includes_rollover_duplicate(self):
        phases = []
        for tick in range(1, 11):
            state = tick % 10
            phases.append({0: 3, 1: 6, 2: 9}[state % 3])
        self.assertEqual([6, 9, 3, 6, 9, 3, 6, 9, 3, 3], phases)

    def test_actual_core10_phase_counts_per_ten_ticks(self):
        r = simulate("core10_actual", 30, 10, 0.02)
        self.assertEqual({"3": 4, "6": 3, "9": 3}, r.phase_counts)

    def test_all_engines_finish_consistent(self):
        for rate in (0.0, 0.02, 0.1, 1.0):
            for engine in ("phase369", "core10_actual", "binary"):
                r = simulate(engine, 50, 30, rate)
                self.assertTrue(r.final_consistent, (engine, rate))

    def test_full_scan_cadence_count_is_equal(self):
        for engine in ("phase369", "core10_actual", "binary"):
            r = simulate(engine, 20, 30, 0.02)
            self.assertEqual(10, r.full_scan_inspections // 20)

    def test_report_covers_three_volumes_and_three_loads(self):
        r = build_report(ticks=30)
        self.assertEqual(9, len(r["results"]))
        self.assertTrue(all(x["correctness_equal"] for x in r["results"]))

if __name__ == "__main__":
    unittest.main()
