"""deploy.sh의 분기 확인. docker와 aws는 호출을 기록하는 대역으로 바꾼다."""
import hashlib
import os
import stat
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).with_name("deploy.sh")
DIGEST = "sha256:" + "a" * 64
SHA = "b" * 40
NEW, OLD = "1" * 64, "2" * 64

DOCKER = """
a = sys.argv[1:]
log("docker " + " ".join(a))
if a[0] == "login": sys.stdin.read()
elif a[0] == "pull": fail("PULL")
elif a[:2] == ["image", "inspect"]:
    if ".Id" in a[3]: print("sha256:new")
    else: print(NEW if "@" in a[-1] else os.environ.get("OLD_MIGRATIONS", NEW))
elif a[0] == "inspect": print("sha256:old")
elif a[0] == "compose":
    if a[1] == "config": fail("CONFIG")
    elif a[1] == "ps": print("container")
    elif a[1] == "exec":
        env = open(".env").read()
        down = os.environ.get("UNHEALTHY")
        if down == "all" or down == "new" and "API_IMAGE=repo" in env: sys.exit(1)
        print('{"status":"UP"}')
elif a[0] == "images": print("sha256:new\\nsha256:old\\nsha256:older")
"""
AWS = """
a = sys.argv[1:]
log("aws " + " ".join(a))
if a[:2] == ["ecr", "get-login-password"]: print("token")
elif a[:2] == ["rds", "create-db-snapshot"]: fail("SNAPSHOT")
"""
PRELUDE = """#!%s
import os, sys
NEW = "%s"
def log(line): open(os.environ["CALLS"], "a").write(line + "\\n")
def fail(name):
    if os.environ.get("FAIL") == name: sys.exit(1)
""" % (sys.executable, NEW)


class DeployTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        root = Path(tmp.name)
        self.app, self.state, self.calls = root / "app", root / "state", root / "calls"
        bin_dir = root / "bin"
        for directory in (self.app, bin_dir):
            directory.mkdir()
        for name, body in (("docker", PRELUDE + DOCKER), ("aws", PRELUDE + AWS), ("flock", "#!/bin/sh\n")):
            path = bin_dir / name
            path.write_text(body)
            path.chmod(path.stat().st_mode | stat.S_IXUSR)
        (self.app / "compose.yaml").write_text("compose\n")
        (self.app / "Caddyfile").write_text("caddy\n")
        (self.app / ".env").write_text("IMAGE_TAG=4b21ead\nSECRET=do-not-print")
        (self.app / ".env").chmod(0o600)
        conf = root / "deploy.conf"
        conf.write_text(f"APP_DIR={self.app}\nECR_REPOSITORY=repo.example/app\nRDS_INSTANCE_ID=db\n"
                        f"AWS_REGION=region\nSTATE_DIR={self.state}\nLOG_DIR={root / 'log'}\nHEALTH_TIMEOUT=1\n")
        self.env = dict(os.environ, PATH=f"{bin_dir}:{os.environ['PATH']}", DEPLOY_CONF=str(conf),
                        CALLS=str(self.calls))
        lines = "".join(f"{hashlib.sha256((self.app / n).read_bytes()).hexdigest()}  {n}\n"
                        for n in ("compose.yaml", "Caddyfile"))
        self.config = hashlib.sha256(lines.encode()).hexdigest()

    def run_deploy(self, *args, **env):
        args = args or (DIGEST, SHA, self.config)
        return subprocess.run(["bash", str(SCRIPT), *args], env=dict(self.env, **env),
                              capture_output=True, text=True, timeout=60)

    def called(self):
        return self.calls.read_text() if self.calls.exists() else ""

    def assert_result(self, result, code):
        self.assertIn(f"RESULT={code}\n", result.stdout, result.stdout + result.stderr)
        self.assertEqual(result.returncode == 0, code == "DEPLOYED")
        self.assertNotIn("do-not-print", result.stdout + result.stderr)

    def env_file(self):
        return (self.app / ".env").read_text()

    def test_deploys_without_snapshot_when_migrations_unchanged(self):
        self.assert_result(self.run_deploy(), "DEPLOYED")
        self.assertNotIn("create-db-snapshot", self.called())
        self.assertNotIn("compose stop", self.called())
        self.assertIn(f"API_IMAGE=repo.example/app@{DIGEST}\n", self.env_file())
        self.assertIn("IMAGE_TAG=4b21ead\n", self.env_file())
        self.assertEqual(stat.S_IMODE((self.app / ".env").stat().st_mode), 0o600)
        self.assertIn("docker rmi -f sha256:older", self.called())
        self.assertNotIn("rmi -f sha256:old\n", self.called())

    def test_stops_api_then_snapshots_before_start_when_migrations_changed(self):
        self.assert_result(self.run_deploy(OLD_MIGRATIONS=OLD), "DEPLOYED")
        calls = self.called()
        order = [calls.index(s) for s in ("compose stop api", "create-db-snapshot",
                                          "wait db-snapshot-available", "compose up -d")]
        self.assertEqual(order, sorted(order))

    def test_image_without_label_counts_as_changed(self):
        self.assert_result(self.run_deploy(OLD_MIGRATIONS=""), "DEPLOYED")
        self.assertIn("create-db-snapshot", self.called())

    def test_restarts_old_api_when_snapshot_fails(self):
        self.assert_result(self.run_deploy(OLD_MIGRATIONS=OLD, FAIL="SNAPSHOT"), "SNAPSHOT_FAILED")
        self.assertIn("compose start api", self.called())
        self.assertNotIn("compose up", self.called())
        self.assertNotIn("API_IMAGE", self.env_file())

    def test_fails_before_touching_api(self):
        for failure, code in (("PULL", "PULL_FAILED"), ("CONFIG", "ENV_INVALID")):
            self.assert_result(self.run_deploy(FAIL=failure), code)
        self.assert_result(self.run_deploy(DIGEST, SHA, "0" * 64), "CONFIG_MISMATCH")
        self.assertNotIn("compose stop", self.called())
        self.assertNotIn("compose up", self.called())

    def test_rejects_unexpected_arguments(self):
        for args in ((DIGEST, SHA), ("latest", SHA, self.config), (DIGEST, "main;id", self.config)):
            self.assert_result(self.run_deploy(*args), "BAD_ARGUMENTS")
        self.assertEqual(self.called(), "")

    def test_rolls_back_when_unhealthy_without_migration(self):
        self.assert_result(self.run_deploy(UNHEALTHY="new"), "ROLLED_BACK")
        self.assertNotIn("API_IMAGE", self.env_file())
        self.assertEqual(self.called().count("compose up -d"), 2)
        self.assertFalse((self.state / "blocked").exists())

    def test_blocks_when_rollback_is_also_unhealthy(self):
        self.assert_result(self.run_deploy(UNHEALTHY="all"), "ROLLBACK_FAILED")
        self.assert_result(self.run_deploy(), "BLOCKED")

    def test_stops_and_blocks_without_rollback_after_migration(self):
        self.assert_result(self.run_deploy(OLD_MIGRATIONS=OLD, UNHEALTHY="new"), "MIGRATION_DEPLOY_FAILED")
        calls = self.called()
        self.assertEqual(calls.count("compose up -d"), 1)
        self.assertGreater(calls.rindex("compose stop api"), calls.index("compose up -d"))
        self.assertNotIn("compose start api", calls)
        self.assertIn("snapshot=dresscode-predeploy-", (self.state / "blocked").read_text())
        self.assert_result(self.run_deploy(), "BLOCKED")


if __name__ == "__main__":
    unittest.main()
