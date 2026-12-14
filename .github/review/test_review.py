import json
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
        env = patch.dict(os.environ, B1_ORG_MEMBERS_TOKEN="")
        env.start()
        self.addCleanup(env.stop)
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
    def test_command_events(self, can_write):
        comment = dict(user=self.owner, body=p.COMMAND)
        for action in ("created", "deleted"):
            self.assertTrue(p.authorized_comment(dict(action=action, comment=comment)))
        for body in ("see " + p.COMMAND, p.COMMAND + " extra", p.COMMAND.upper()):
            self.assertFalse(p.authorized_comment(dict(action="created", comment=comment | dict(body=body))))
        self.assertFalse(p.authorized_comment(dict(action="edited", comment=comment,
                                                  changes={"body": {"from": "old"}})))
        self.assertTrue(p.authorized_comment(dict(action="edited", comment=comment | dict(body="removed"),
                                                 changes={"body": {"from": p.COMMAND}})))
        can_write.return_value = False
        self.assertFalse(p.authorized_comment(dict(action="created", comment=comment)))

    @patch.object(p, "gh")
    def test_unprivileged_command_stops_before_pr_lookup(self, gh):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "event.json"
            comment = dict(user=dict(id=99, login="dev", type="User"), body=p.COMMAND)
            path.write_text(json.dumps(dict(action="created", comment=comment)), encoding="utf-8")
            with patch.dict(os.environ, GITHUB_EVENT_NAME="issue_comment",
                            GITHUB_EVENT_PATH=str(path), B1_MODE="approval"):
                p.main()
        gh.assert_not_called()

    @patch.object(p, "can_write", return_value=True)
    @patch.object(p, "gh")
    def test_latest_decision_across_pages(self, gh, can_write):
        approved = dict(id=7, state="APPROVED", user=self.owner, commit_id="abc", submitted_at=self.later)
        for state in ("CHANGES_REQUESTED", "DISMISSED"):
            for timestamp, expected in [(self.when, True), (self.later, False),
                                        ("2026-12-13T03:02:00Z", False)]:
                denied = approved | dict(id=6, state=state, submitted_at=timestamp)
                for first, second in [(approved, denied), (denied, approved)]:
                    gh.side_effect = [[], [first] + [dict(state="COMMENTED")] * 99, [second]]
                    self.assertEqual(p.approvals(fixture(), self.when), expected)
        stale = approved | dict(commit_id="old", submitted_at="2026-12-13T03:02:00Z")
        gh.side_effect = [[], [stale, approved]]
        self.assertFalse(p.approvals(fixture(), self.when))

    @patch.object(p, "can_write", return_value=True)
    @patch.object(p, "gh")
    def test_designated_maintainer_on_current_revision(self, gh, can_write):
        gh.side_effect = lambda path: [] if path.startswith("/issues/") else gh.return_value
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
        gh.side_effect = lambda path: gh.return_value if path.startswith("/issues/") else []
        pr = fixture() | {"user": self.owner}
        row = dict(user=self.owner, body="/maintainer-approve", created_at=self.later, updated_at=self.later)
        gh.return_value = [row]
        self.assertTrue(p.approvals(pr, self.when))
        self.assertTrue(gh.call_args.args[0].startswith("/issues/42/comments?"))
        gh.return_value = [row | dict(updated_at="changed"), row]
        self.assertTrue(p.approvals(pr, self.when))
        for change in [dict(user=self.owner | {"id": 1}), dict(created_at=self.when, updated_at=self.when),
                       dict(updated_at="changed"), dict(body="> /maintainer-approve")]:
            gh.return_value = [row | change]
            self.assertFalse(p.approvals(pr, self.when))
        gh.return_value = [row]
        can_write.return_value = False
        self.assertFalse(p.approvals(pr, self.when))

    @patch.object(p, "can_write", return_value=True)
    @patch.object(p, "gh")
    def test_mins2269_approval_routes(self, gh, can_write):
        user = dict(id=146416296, login="mins2269", type="User")
        comment = dict(user=user, body=p.COMMAND, created_at=self.later, updated_at=self.later)
        reviews = []
        comments = [comment]
        gh.side_effect = lambda path: comments if path.startswith("/issues/") else reviews
        own = fixture() | {"user": user}
        self.assertTrue(p.approvals(own, self.when))
        can_write.assert_called_with("mins2269")
        self.assertTrue(p.approvals(fixture(), self.when))
        comments.clear()
        reviews.append(dict(user=user, state="APPROVED", commit_id="abc", submitted_at=self.later))
        self.assertTrue(p.approvals(fixture(), self.when))
        can_write.return_value = False
        self.assertFalse(p.approvals(own, self.when))
        self.assertFalse(p.approvals(fixture(), self.when))
        for change in (dict(id=self.owner["id"]), dict(login="other"), dict(type="Bot")):
            self.assertFalse(p.maintainer(user | change))

    @patch.object(p, "can_write", return_value=True)
    @patch.object(p, "gh")
    def test_non_author_command(self, gh, can_write):
        pr = fixture() | {"user": dict(id=76786838, login="ljh8450", type="User")}
        valid = dict(user=self.owner, body=p.COMMAND, created_at=self.later, updated_at=self.later)
        comments = [valid | dict(user=dict(id=99, login="outsider", type="User")),
                    valid | dict(updated_at="edited"), valid | dict(body=p.COMMAND + " more"),
                    valid | dict(created_at=self.when, updated_at=self.when)]
        gh.side_effect = lambda path: comments if path.startswith("/issues/") else []
        self.assertFalse(p.approvals(pr, self.when))
        comments.append(valid)
        self.assertTrue(p.approvals(pr, self.when))
        can_write.assert_called_with(self.owner["login"])
        can_write.return_value = False
        self.assertFalse(p.approvals(pr, self.when))
        can_write.return_value = True
        comments.pop()
        self.assertFalse(p.approvals(pr, self.when))

    @patch.dict(os.environ, B1_ORG_MEMBERS_TOKEN="test")
    @patch.object(p, "request")
    @patch.object(p, "can_write", return_value=True)
    @patch.object(p, "gh")
    def test_org_owner_routes(self, gh, can_write, request):
        user = dict(id=222, login="another-owner", type="User")
        membership = dict(user=user, role="admin", state="active")
        request.return_value = membership
        comment = dict(user=user, body=p.COMMAND, created_at=self.later, updated_at=self.later)
        comments, reviews = [comment], []
        gh.side_effect = lambda path: comments if path.startswith("/issues/") else reviews
        pr = fixture() | {"user": user}
        self.assertTrue(p.approvals(pr, self.when))
        request.assert_called_with("https://api.github.com/orgs/dress-code-team/memberships/another-owner", "test")
        can_write.assert_called_with("another-owner")
        other = fixture() | {"user": self.owner}
        self.assertTrue(p.approvals(other, self.when))
        for change in (dict(role="member"), dict(state="pending"), dict(user=self.owner)):
            request.return_value = membership | change
            self.assertFalse(p.approvals(pr, self.when))
        request.return_value = membership
        comments.clear()
        review = dict(state="APPROVED", commit_id="abc", user=user, submitted_at=self.later)
        reviews.append(review)
        self.assertFalse(p.approvals(pr, self.when))
        self.assertTrue(p.approvals(other, self.when))
        reviews.append(review | dict(state="DISMISSED"))
        self.assertFalse(p.approvals(other, self.when))
        reviews.insert(0, review | dict(user=self.owner))
        self.assertTrue(p.approvals(fixture(), self.when))

    @patch.object(p, "request", side_effect=OSError())
    def test_owner_lookup_fails_closed(self, request):
        user = dict(id=222, login="another-owner", type="User")
        self.assertFalse(p.maintainer(user))
        request.assert_not_called()
        with patch.dict(os.environ, B1_ORG_MEMBERS_TOKEN="test"):
            self.assertFalse(p.maintainer(user))
            self.assertTrue(p.maintainer(self.owner))
            request.assert_called_once()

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
