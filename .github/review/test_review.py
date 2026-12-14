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

    @patch.object(p, "ready", return_value=False)
    @patch.object(p, "runs", return_value=[])
    @patch.object(p, "run_review")
    @patch.object(p, "gh")
    def test_signal_routing(self, gh, run_review, runs, ready):
        gh.return_value = fixture()
        with patch.dict(os.environ, GITHUB_EVENT_NAME="workflow_run", B1_MODE="review",
                        SIGNAL_SHA="old"):
            p.main()
            run_review.assert_not_called()
            os.environ["SIGNAL_SHA"] = "abc"
            p.main()
            run_review.assert_called_once_with(fixture(), "abc")
            os.environ["B1_MODE"] = "approval"
            p.main()
            runs.assert_called_once_with("abc")
            self.assertEqual(run_review.call_count, 1)
            os.environ["GITHUB_EVENT_NAME"] = "issue_comment"
            os.environ["B1_MODE"] = "review"
            with self.assertRaises(ValueError):
                p.main()
            os.environ["GITHUB_EVENT_NAME"] = "workflow_dispatch"
            p.main()
            self.assertEqual(run_review.call_count, 2)

    @patch.object(p, "runs")
    @patch.object(p, "run_review")
    @patch.object(p, "gh")
    def test_inactive_pr_is_a_noop(self, gh, run_review, runs):
        for change in (dict(state="closed"), dict(draft=True), dict(base={"ref": "dev"})):
            gh.return_value = fixture() | change
            p.main()
        runs.assert_not_called()
        run_review.assert_not_called()

    @patch.object(p, "ready", return_value=False)
    @patch.object(p, "runs", return_value=[])
    @patch.object(p, "run_review")
    @patch.object(p, "gh")
    def test_legacy_run_without_mode(self, gh, run_review, runs, ready):
        gh.return_value = fixture()
        with patch.dict(os.environ, GITHUB_EVENT_NAME="workflow_run"):
            os.environ.pop("B1_MODE", None)
            p.main()
            runs.assert_called_once_with("abc")
            run_review.assert_not_called()
            os.environ["GITHUB_EVENT_NAME"] = "workflow_dispatch"
            p.main()
            run_review.assert_called_once_with(fixture(), "abc")

    def test_target(self):
        self.assertEqual(p.validate(fixture()), "abc")
        for wrong in (dict(number=32), dict(draft=True), dict(state="closed")):
            with self.assertRaises(ValueError):
                p.validate(fixture() | wrong)
        with patch.object(p, "FRONT", False), patch.object(p, "NUMBER", 33):
            with self.assertRaises(ValueError):
                p.validate(fixture() | {"number": 33})

    owner = dict(id=118531320, login="wjdekdns1028", type="User")
    when = "2026-12-13T03:00:00Z"
    later = "2026-12-13T03:01:00Z"

    @patch.object(p, "can_write", return_value=True)
    @patch.object(p, "gh")
    def test_only_maintainer_on_current_revision(self, gh, can_write):
        row = dict(state="APPROVED", commit_id="abc", user=self.owner, submitted_at=self.later)
        gh.return_value = [row]
        self.assertTrue(p.approvals(fixture(), self.when))
        for change in [dict(commit_id="old"), dict(user=self.owner | {"id": 1}),
                       dict(user=self.owner | {"type": "Bot"}), dict(submitted_at=self.when)]:
            gh.return_value = [row | change]
            self.assertFalse(p.approvals(fixture(), self.when))
        for state in ("DISMISSED", "CHANGES_REQUESTED"):
            gh.return_value = [row, row | {"state": state}]
            self.assertFalse(p.approvals(fixture(), self.when))

    @patch.object(p, "can_write", return_value=True)
    @patch.object(p, "gh")
    def test_scoped_self_approval(self, gh, can_write):
        pr = fixture() | {"user": self.owner}
        row = dict(user=self.owner, body="/maintainer-approve", created_at=self.later, updated_at=self.later)
        gh.return_value = [row]
        self.assertTrue(p.approvals(pr, self.when))
        self.assertTrue(gh.call_args.args[0].startswith("/issues/42/comments?"))
        for change in [dict(user=self.owner | {"id": 1}), dict(created_at=self.when, updated_at=self.when),
                       dict(updated_at="changed"), dict(body="> /maintainer-approve")]:
            gh.return_value = [row | change]
            self.assertFalse(p.approvals(pr, self.when))
        gh.return_value = [row]
        can_write.return_value = False
        self.assertFalse(p.approvals(pr, self.when))

    @patch.object(p, "approvals", return_value=True)
    @patch.object(p, "gh")
    def test_ready(self, gh, approvals):
        c = dict(id=9, conclusion="action_required", external_id=p.prefix("abc") + self.when,
                 output={"title": "최종 승인 대기", "summary": "evidence"})
        gh.return_value = fixture()
        self.assertTrue(p.ready(fixture(), "abc", c))
        approvals.assert_called_once_with(fixture(), self.when)
        self.assertEqual(gh.call_args.args[1]["conclusion"], "success")
        for status in ["failure", "neutral", "skipped", None]:
            self.assertFalse(p.ready(fixture(), "abc", c | {"conclusion": status}))
        self.assertFalse(p.ready(fixture(), "abc", c | {"external_id": p.prefix("abc")}))
        self.assertFalse(p.ready(fixture(), "other", c))
        approvals.return_value = False
        self.assertFalse(p.ready(fixture(), "abc", c | {"conclusion": "success"}))
        self.assertEqual(gh.call_args.args[1]["conclusion"], "action_required")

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

    @patch.object(p, "ask")
    @patch.object(p, "gh")
    def test_result_design_duplicate_requires_sql_evidence(self, gh, ask):
        import base64
        name = "DesignQueryService.java"
        line = ".collect(Collectors.toMap(ImageGenerationJob::getResultDesignId,"
        repo = "ImageGenerationJobRepository.java"
        code = {name: line, repo: "+List<ImageGenerationJob> findByResultDesignIdIn(Collection<Long> ids);"}
        finding = dict(level="중", location=name, needs_db=True, evidence="중복 키", action="확인")
        migration = "V7__create_image_generation_jobs.sql"
        sql = (Path(__file__).resolve().parents[2] / p.MIGRATIONS / migration).read_text(encoding="utf-8")
        unique = "UNIQUE KEY uk_image_generation_jobs_result (result_design_id),"
        verdict = dict(index=1, status="refuted", reason="결과 ID 유일", quote=line,
                       migration=migration, sql_quote=unique)
        ask.return_value = dict(checks=[verdict])

        def verify():
            gh.side_effect = [
                dict(type="file", path=name, encoding="base64", content=base64.b64encode(line.encode())),
                [dict(type="file", name=migration, size=len(sql.encode()), sha="v7")],
                dict(type="file", path=p.MIGRATIONS + "/" + migration, encoding="base64",
                     sha="v7", content=base64.b64encode(sql.encode()))]
            return p.verify(dict(findings=[finding], limits=""), code, "abc")

        self.assertTrue(verify()["excluded"])
        self.assertTrue(all(c.args[0].endswith("?ref=abc") for c in gh.call_args_list))
        data = ask.call_args.args[2]
        self.assertIn(unique, data["migrations"][migration])
        self.assertEqual(data["repositories"], {repo: code[repo]})
        verdict.update(status="confirmed", sql_quote="UNIQUE KEY missing (result_design_id)")
        self.assertTrue(verify()["uncertain"])
        verdict.update(sql_quote=unique)
        with patch.object(p, "INPUT_LIMIT", 1000):
            self.assertTrue(verify()["uncertain"])
            self.assertNotIn("migrations", ask.call_args.args[2])

    @patch.object(p, "gh")
    def test_migrations_do_not_use_partial_history(self, gh):
        gh.return_value = [dict(type="file", name="V1__schema.sql", size=40001)]
        self.assertEqual(p.migration_evidence("abc"), {})
        gh.return_value = [dict(type="file", name="../V1__schema.sql", size=5)]
        self.assertEqual(p.migration_evidence("abc"), {})
        gh.side_effect = TimeoutError()
        self.assertEqual(p.migration_evidence("abc"), {})
        self.assertEqual(gh.call_count, 3)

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
