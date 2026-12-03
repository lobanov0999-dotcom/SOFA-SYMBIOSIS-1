import unittest
from core10_vs_binary import Scenario, build_report, ema, phase, run

class ComparisonTests(unittest.TestCase):
    def test_phase_marker_repeats_three_six_nine(self):
        self.assertEqual([3, 6, 9, 3, 6, 9], [phase(i) for i in range(6)])

    def test_decimal_rollover_has_phase_three_on_nine_and_zero(self):
        # Actual transition 8 -> 9 -> 0: phase(9) and phase(0) are both 3.
        self.assertEqual(3, phase(9))
        self.assertEqual(3, phase(0))

    def test_ema_matches_android_weights(self):
        self.assertAlmostEqual(.4405, ema(.5, .33), places=9)
        self.assertAlmostEqual(.2, ema(-1, .2), places=9)

    def test_both_engines_make_same_policy_and_work(self):
        s = Scenario("mixed", lambda i: (.05, .33, .75, .12)[i % 4])
        a, b = run("core10", s, 1000, 400), run("binary", s, 1000, 400)
        self.assertEqual(a["decisions"], b["decisions"])
        self.assertEqual(a["effective"], b["effective"])
        self.assertEqual(a["estimated_items"], b["estimated_items"])
        self.assertEqual(400, a["phase_calculations"])
        self.assertEqual(0, b["phase_calculations"])

    def test_hold_retains_previous_effective_strategy(self):
        s = Scenario("medium", lambda _: .33)
        result = run("core10", s, 1000, 1000)
        self.assertGreater(result["decisions"]["HOLD"], 0)
        self.assertEqual(1000, sum(result["effective"].values()))
        self.assertGreater(result["estimated_items"], 0)

    def test_all_ten_scenarios_pass_fairness_assertions(self):
        report = build_report(repeats=1, items=100, ticks=100)
        self.assertEqual(10, len(report["results"]))

if __name__ == "__main__":
    unittest.main()
