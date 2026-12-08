import unittest
from phase_scheduler_experiment import simulate, build_report

class PhaseSchedulerTests(unittest.TestCase):
    def test_phases_repeat_3_6_9(self):
        r = simulate("phase369", 30, 9, 0.02)
        self.assertEqual({"3": 3, "6": 3, "9": 3}, r.phase_counts)

    def test_both_engines_finish_consistent(self):
        for rate in (0.0, 0.02, 0.1, 1.0):
            a = simulate("phase369", 50, 30, rate)
            b = simulate("binary", 50, 30, rate)
            self.assertTrue(a.final_consistent)
            self.assertTrue(b.final_consistent)

    def test_full_scan_cadence_is_equal(self):
        a = simulate("phase369", 20, 30, 0.02)
        b = simulate("binary", 20, 30, 0.02)
        self.assertEqual(a.full_scan_inspections, b.full_scan_inspections)

    def test_phase_scheduler_does_not_skip_full_scan(self):
        a = simulate("phase369", 20, 30, 0.02)
        self.assertEqual(10, a.phase_counts["9"])
        self.assertEqual(200, a.full_scan_inspections)

    def test_report_covers_three_volumes_and_three_loads(self):
        r = build_report(ticks=30)
        self.assertEqual(9, len(r["results"]))
        self.assertTrue(all(x["correctness_equal"] for x in r["results"]))

if __name__ == "__main__":
    unittest.main()
