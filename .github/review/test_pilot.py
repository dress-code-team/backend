import os
import tempfile
import unittest
from unittest.mock import patch
from pathlib import Path

import pilot as p


def fixture():
    return dict(number=33, head={"sha": "abc"}, state="open", draft=False,
                base={"ref": "main", "repo": {"full_name": p.REPO}}, user={"login": "dev"})


class Pilot(unittest.TestCase):
    def test_target(self):
        for wrong in (dict(number=32), dict(draft=True), dict(state="closed")):
            with self.assertRaises(ValueError):
                p.validate(fixture() | wrong)

    def test_gate(self):
        for levels, consent, expected in [
                ("중상", True, "failure"), ("중", False, "action_required"),
                ("중", True, "success"), ("하", False, "success"), ("", False, "success")]:
            self.assertEqual(p.gate({"findings": [{"level": x} for x in levels]}, consent)[0], expected)

    def test_consent(self):
        r = dict(state="APPROVED", author_association="MEMBER", commit_id="abc",
                 user=dict(login="other", type="User"), body="B1-33 합의 후속 이슈 등록")
        self.assertTrue(p.agreed([r], "dev", "abc"))
        for other in [dict(commit_id="old"), dict(author_association="NONE"), dict(body=""),
                      dict(state="DISMISSED"), dict(user=dict(login="dev", type="User"))]:
            self.assertFalse(p.agreed([r | other], "dev", "abc"))

    @patch.object(p, "ask")
    def test_isolated_inputs(self, ask):
        ask.side_effect = lambda label, *args: label
        self.assertEqual(p.review({"file": "diff"}, {"docs": "private-spec"}), "decision")
        calls = {call.args[0]: call.args[2] for call in ask.call_args_list}
        self.assertEqual(len(calls), 7)
        self.assertIn("context", calls["first-1"])
        for i in (2, 3):
            self.assertEqual(list(calls[f"first-{i}"]), ["patch"])
        for i in (1, 2, 3):
            self.assertEqual(len(calls[f"challenge-{i}"]["reviews"]), 3)

    @patch.object(p, "gh")
    @patch.object(p, "review")
    def test_skip_duplicate(self, review, gh):
        gh.side_effect = [fixture(), {"check_runs": [dict(id=1, name="B1 pilot #33",
                          app=dict(slug="github-actions"), conclusion="success")]}]
        p.main()
        review.assert_not_called()

    @patch.object(p, "collect", return_value=({}, {"pin": "pin"}))
    @patch.object(p, "gh")
    @patch.object(p, "review")
    def test_missing_key(self, review, gh, collect):
        gh.side_effect = [fixture(), {"check_runs": []}, {"id": 1}, {}]
        with tempfile.TemporaryDirectory() as tmp, patch.dict(os.environ, {
                "REVIEW_KEY": "", "GITHUB_STEP_SUMMARY": str(Path(tmp) / "summary")}):
            with self.assertRaises(RuntimeError):
                p.main()
        review.assert_not_called()
        self.assertEqual(gh.call_args.args[1]["conclusion"], "neutral")
