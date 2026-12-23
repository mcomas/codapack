import datetime as dt
import hashlib
import contextlib
import io
import importlib.machinery
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

SCRIPT = Path(__file__).resolve().parents[1] / "publish-imae-server"
loader = importlib.machinery.SourceFileLoader("codapack_publisher", str(SCRIPT))
spec = importlib.util.spec_from_loader(loader.name, loader)
publisher = importlib.util.module_from_spec(spec)
loader.exec_module(publisher)


class PublicationTest(unittest.TestCase):
    def setUp(self):
        self.output = contextlib.redirect_stdout(io.StringIO())
        self.output.__enter__()
        self.addCleanup(self.output.__exit__, None, None, None)
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.source = Path(self.temp.name) / "updates"
        folder = self.source / "linux-x64"
        release = folder / "releases/2.04.1"
        release.mkdir(parents=True)
        archive = release / "application.zip"
        archive.write_bytes(b"controlled release fixture")
        self.metadata = {"schema": 1, "version": "2.04.1", "platform": "linux-x64",
                         "archive": "releases/2.04.1/application.zip", "archiveSize": archive.stat().st_size,
                         "archiveSha256": hashlib.sha256(archive.read_bytes()).hexdigest(),
                         "expires": (dt.datetime.now(dt.timezone.utc) + dt.timedelta(days=1)).isoformat()}
        self.folder = folder
        self.release = release
        self.write_metadata()
        self.key = Path(self.temp.name) / "public.der"
        self.deployment = publisher.Deployment("example.org", "publisher", 2222, "~/www/site", "https://example.org/updates/")

    def write_metadata(self):
        data = json.dumps(self.metadata).encode()
        (self.folder / "latest.json").write_bytes(data)
        (self.release / "manifest.json").write_bytes(data)
        (self.folder / "latest.json.sig").write_bytes(b"fixture signature")
        (self.release / "manifest.sig").write_bytes(b"fixture signature")

    def collect(self):
        with patch.object(publisher, "verify_signature"):
            return publisher.collect(self.source, self.key)

    def test_only_complete_signed_platforms_are_selected(self):
        (self.source / "windows-x64").mkdir()
        (self.source / "windows-x64/README.txt").write_text("not built")
        self.assertEqual([r["platform"] for r in self.collect()], ["linux-x64"])

    def test_archive_bytes_must_match_signed_metadata(self):
        (self.release / "application.zip").write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "Archive does not match"):
            self.collect()

    def test_path_traversal_and_expiry_are_rejected(self):
        self.metadata["archive"] = "../../private-key.pk8"
        self.write_metadata()
        with self.assertRaisesRegex(ValueError, "archive path"):
            self.collect()
        self.metadata["archive"] = "releases/2.04.1/application.zip"
        self.metadata["expires"] = "2020-01-01T00:00:00+00:00"
        self.write_metadata()
        with self.assertRaisesRegex(ValueError, "expired"):
            self.collect()

    def test_versioned_and_latest_signature_pairs_must_agree(self):
        (self.release / "manifest.sig").write_bytes(b"different")
        with self.assertRaisesRegex(ValueError, "pairs differ"):
            self.collect()

    def test_signature_verification_is_required(self):
        with patch.object(publisher, "verify_signature", side_effect=ValueError("invalid signature")):
            with self.assertRaisesRegex(ValueError, "invalid signature"):
                publisher.collect(self.source, self.key)

    def test_phase_order_and_scope(self):
        phases = publisher.phase_files(self.collect())
        self.assertTrue(all(p.endswith("application.zip") for p in phases[0][1]))
        self.assertIn("linux-x64/latest.json.sig", phases[1][1])
        self.assertNotIn("linux-x64/latest.json", phases[1][1])
        self.assertEqual(phases[2][1], ["linux-x64/latest.json"])
        self.assertEqual(sum(len(files) for label, files in phases), 5)

    def test_dry_run_never_creates_remote_lock_or_changes_files(self):
        calls = []
        def remote(deployment, command):
            calls.append(command)
            if "pwd -P" in command:
                return "/srv/www/codapack"
            return self.metadata["archiveSha256"] + "  archive.zip"
        with patch.object(publisher, "remote", side_effect=remote), patch.object(publisher, "sync_phase") as sync, patch.object(publisher, "verify_public") as public:
            publisher.publish(self.source, self.collect(), self.deployment, True)
            self.assertEqual(sync.call_count, 3)
            self.assertTrue(all(call.args[-1] for call in sync.call_args_list))
            public.assert_not_called()
        self.assertFalse(any("mkdir" in call or "rmdir" in call or "printf" in call for call in calls))

    def test_changed_published_archive_blocks_all_transfers(self):
        def remote(deployment, command):
            return "/srv/www/codapack" if "pwd -P" in command else "different  archive.zip"
        with patch.object(publisher, "remote", side_effect=remote), patch.object(publisher, "sync_phase") as sync:
            with self.assertRaisesRegex(ValueError, "Refusing to overwrite"):
                publisher.publish(self.source, self.collect(), self.deployment, True)
            sync.assert_not_called()

    def test_successful_publication_checks_archive_before_metadata_and_unlocks(self):
        calls = []
        def remote(deployment, command):
            calls.append(command)
            if "pwd -P" in command:
                return "/srv/www/codapack"
            return self.metadata["archiveSha256"] + "  archive.zip" if "sha256sum" in command else ""
        with patch.object(publisher, "remote", side_effect=remote), patch.object(publisher, "sync_phase") as sync, patch.object(publisher, "verify_public") as public:
            publisher.publish(self.source, self.collect(), self.deployment, False)
            self.assertEqual(sync.call_count, 3)
            self.assertTrue(all(not call.args[-1] for call in sync.call_args_list))
            public.assert_called_once()
        self.assertTrue(any("mkdir" in call for call in calls))
        self.assertTrue(any("rmdir" in call for call in calls))
        self.assertEqual(sum("then sha256sum" in call for call in calls), 2)

    def test_rsync_forces_public_permissions_without_deletions(self):
        commands = []
        def run(command, **kwargs):
            commands.append(command)
            file_list = next(arg.split("=", 1)[1] for arg in command if arg.startswith("--files-from="))
            self.assertEqual(Path(file_list).read_text().splitlines(), ["linux-x64/latest.json"])
        with patch.object(publisher.subprocess, "run", side_effect=run):
            publisher.sync_phase(self.source, "/srv/www/codapack", ["linux-x64/latest.json"], self.deployment, True)
        command = commands[0]
        self.assertIn("--dry-run", command)
        self.assertIn("--chmod=D755,F644", command)
        self.assertFalse(any(arg.startswith("--delete") for arg in command))
        self.assertEqual(command[-1], "publisher@example.org:/srv/www/codapack/updates/")

    def test_missing_local_configuration_does_not_choose_a_production_destination(self):
        with self.assertRaisesRegex(ValueError, "local and ignored"):
            publisher.load_configuration(Path(self.temp.name) / "missing.json")

    def test_local_configuration_is_validated_and_not_executed_as_shell_code(self):
        file = Path(self.temp.name) / "config.json"
        data = {"host": "example.org", "user": "publisher", "port": 2222,
                "path": "~/www/site", "public_url": "https://example.org/updates/"}
        file.write_text(json.dumps(data))
        self.assertEqual(publisher.load_configuration(file), self.deployment)
        for field, value in [("host", "-oProxyCommand=bad"), ("port", 0), ("path", "~/../other"),
                             ("public_url", "http://example.org/updates/")]:
            broken = dict(data); broken[field] = value; file.write_text(json.dumps(broken))
            with self.assertRaises(ValueError):
                publisher.load_configuration(file)
        data["password"] = "not allowed"; file.write_text(json.dumps(data))
        with self.assertRaisesRegex(ValueError, "Keep credentials in SSH"):
            publisher.load_configuration(file)


if __name__ == "__main__":
    unittest.main()
