"""gate.sh가 문서 병합만 건너뛰고, 뒤따른 문서 병합 때문에 코드 배포가 빠지지 않는지 확인한다."""
import subprocess
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).with_name("gate.sh")


class GateTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.repo = Path(tmp.name)
        self.git("init", "-q")
        self.start = self.commit("src/main/java/App.java", "README.md")

    def git(self, *args):
        command = ["git", "-c", "user.name=t", "-c", "user.email=t@example.com", "-c", "commit.gpgsign=false"]
        return subprocess.run([*command, *args], cwd=self.repo, check=True,
                              capture_output=True, text=True).stdout.strip()

    def commit(self, *paths):
        for name in paths:
            path = self.repo / name
            path.parent.mkdir(parents=True, exist_ok=True)
            with path.open("a") as file:
                file.write("change\n")
        self.git("add", "-A")
        self.git("commit", "-q", "-m", "change")
        return self.git("rev-parse", "HEAD")

    def docs_only(self, base, head):
        return subprocess.run(["bash", str(SCRIPT), "docs-only", base, head], cwd=self.repo, check=True,
                              capture_output=True, text=True).stdout.strip()

    def test_code_merge_followed_by_docs_merge_is_still_deployed(self):
        code = self.commit("src/main/java/App.java")
        docs = self.commit("docs/deploy.md", "README.md")
        # 코드 병합의 실행: 자기 변경이 코드라서 배포하고, 뒤의 main이 문서만 달라 최신 확인을 통과한다.
        self.assertEqual(self.docs_only(self.start, code), "false")
        self.assertEqual(self.docs_only(code, docs), "true")
        # 문서 병합의 실행은 건너뛴다.
        self.assertEqual(self.docs_only(code, docs), "true")

    def test_older_code_run_yields_to_newer_code(self):
        first = self.commit("src/main/java/App.java")
        self.commit("docs/a.md")
        latest = self.commit("build.gradle")
        self.assertEqual(self.docs_only(first, latest), "false")

    def test_same_commit_is_latest(self):
        self.assertEqual(self.docs_only(self.start, self.start), "true")

    def test_documents(self):
        for name in ("docs/img/a.png", "docs/한글 문서.md", "AGENTS.md", "context", ".github/pull_request_template.md"):
            base = self.git("rev-parse", "HEAD")
            self.assertEqual(self.docs_only(base, self.commit(name)), "true", name)

    def test_anything_else_is_deployed(self):
        for name in ("src/main/resources/curated/a.md", "deploy/compose.yaml", "deploy/cd/deploy.sh",
                     ".github/workflows/deploy.yml", "Dockerfile", "contextual.txt"):
            base = self.git("rev-parse", "HEAD")
            self.assertEqual(self.docs_only(base, self.commit(name)), "false", name)

    def test_push_with_code_and_docs_is_deployed(self):
        self.commit("src/main/java/App.java")
        head = self.commit("docs/a.md")
        self.assertEqual(self.docs_only(self.start, head), "false")

    def test_moving_code_into_docs_is_deployed(self):
        (self.repo / "docs").mkdir()
        self.git("mv", "src/main/java/App.java", "docs/App.java")
        self.git("commit", "-q", "-m", "move")
        self.assertEqual(self.docs_only(self.start, self.git("rev-parse", "HEAD")), "false")

    def test_unknown_or_unrelated_base_is_deployed(self):
        docs = self.commit("docs/a.md")
        self.assertEqual(self.docs_only("0" * 40, docs), "false")
        self.assertEqual(self.docs_only(docs, self.start), "false")


if __name__ == "__main__":
    unittest.main()
