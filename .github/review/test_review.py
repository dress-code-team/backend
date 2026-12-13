import os
import tempfile
import unittest
from unittest.mock import patch
from pathlib import Path

import review as p


def fixture():
    return dict(number=42, head={"sha": "abc"}, state="open", draft=False,
                base={"ref": "main", "repo": {"full_name": p.REPO}}, user={"login": "dev"})


class Review(unittest.TestCase):
    def setUp(self):
        number = patch.object(p, "NUMBER", 42)
        number.start()
        self.addCleanup(number.stop)

    def test_target(self):
        self.assertEqual(p.validate(fixture()), "abc")
        for wrong in (dict(number=32), dict(draft=True), dict(state="closed")):
            with self.assertRaises(ValueError):
                p.validate(fixture() | wrong)
        with patch.object(p, "FRONT", False), patch.object(p, "NUMBER", 33):
            with self.assertRaises(ValueError):
                p.validate(fixture() | {"number": 33})

    @patch.object(p, "can_write", return_value=True)
    @patch.object(p, "gh")
    def test_approval(self, gh, can_write):
        row = dict(state="APPROVED", commit_id="abc", user=dict(login="other", type="User"),
                   submitted_at="2026-12-12")
        gh.return_value = [row]
        self.assertTrue(p.approvals(fixture(), "2026-12-11"))
        self.assertFalse(p.approvals(fixture(), "2026-12-13"))
        for change in [dict(commit_id="old"), dict(user=dict(login="dev", type="User")),
                       dict(user=dict(login="bot", type="Bot"))]:
            gh.return_value = [row | change]
            self.assertFalse(p.approvals(fixture()))
        gh.return_value = [row, row | {"state": "DISMISSED"}]
        self.assertFalse(p.approvals(fixture()))
        gh.return_value = [row]
        can_write.return_value = False
        self.assertFalse(p.approvals(fixture()))

    @patch.object(p, "approvals", return_value=True)
    @patch.object(p, "gh")
    def test_ready(self, gh, approvals):
        c = dict(id=9, conclusion="action_required", completed_at="now",
                 output={"title": "중 · 팀원 합의 필요", "summary": "evidence"})
        gh.return_value = fixture()
        self.assertTrue(p.ready(fixture(), "abc", c))
        approvals.assert_called_once_with(fixture(), "now")
        self.assertEqual(gh.call_args.args[1]["conclusion"], "success")
        for status in ["failure", "neutral", "skipped", None]:
            self.assertFalse(p.ready(fixture(), "abc", c | {"conclusion": status}))
        c["output"]["title"] = "원문 근거 미확인"
        self.assertFalse(p.ready(fixture(), "abc", c))

    @patch.object(p, "runs", return_value=[{"conclusion": "success"}])
    @patch.object(p, "review")
    def test_no_charge(self, review, runs):
        p.run_review(fixture(), "abc")
        review.assert_not_called()

    @patch.object(p, "can_write", return_value=True)
    @patch.object(p, "runs", return_value=[])
    @patch.object(p, "gh")
    def test_missing_key_blocks(self, gh, runs, can_write):
        gh.return_value = {"id": 1}
        with tempfile.TemporaryDirectory() as tmp, patch.dict(os.environ, {
                "REVIEW_KEY": "", "GITHUB_STEP_SUMMARY": str(Path(tmp) / "summary")}):
            with self.assertRaises(RuntimeError):
                p.run_review(fixture(), "abc")
        self.assertEqual(gh.call_args.args[1]["conclusion"], "failure")

    @patch.object(p, "ask")
    @patch.object(p, "gh")
    def test_source_verification(self, gh, ask):
        import base64
        name = "src/Service.java"
        source = "class Service {\n    @Transactional\n    public Result get() {\n        expire();\n    }\n}"
        gh.return_value = dict(type="file", path=name, encoding="base64",
                               content=base64.b64encode(source.encode()))
        finding = dict(level="상", location=name, evidence="@Transactional(readOnly = true)", action="fix")
        report = dict(findings=[finding], limits="")
        def verify(status, excerpt):
            ask.return_value = {"checks": [dict(index=1, status=status, reason="대조", quote=excerpt)]}
            return p.verify(report, {name: "diff"}, "abc")
        block = "@Transactional\npublic Result get() {"
        self.assertTrue(verify("refuted", block)["excluded"])
        self.assertTrue(verify("confirmed", block)["uncertain"])
        bad = verify("confirmed", "@Transactional(readOnly=true)")
        self.assertEqual(p.gate(bad, True)[0], "action_required")
        finding["evidence"] = "state update"
        good = verify("confirmed", block)
        self.assertTrue(good["findings"][0]["url"].endswith("/abc/src/Service.java#L2"))
        gh.assert_called_with("/contents/src/Service.java?ref=abc")
        self.assertEqual(p.gate(good, False)[0], "failure")

    def test_ambiguous_quote(self):
        self.assertIsNone(p.source_line("expire(job);\nexpire(job);", "expire(job);"))

    def test_gate(self):
        for levels, consent, expected in [
                ("중상", True, "failure"), ("중", False, "action_required"),
                ("중", True, "success"), ("하", False, "success"), ("", False, "success")]:
            self.assertEqual(p.gate({"findings": [{"level": x} for x in levels]}, consent)[0], expected)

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
