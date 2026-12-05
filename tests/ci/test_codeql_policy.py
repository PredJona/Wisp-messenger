"""Regression tests for the real SARIF severity policy and its diagnostic output."""
import contextlib
import importlib.util
import io
import json
from pathlib import Path
import tempfile
import unittest

SPEC = importlib.util.spec_from_file_location(
    "codeql_policy", Path(__file__).resolve().parents[2] / "scripts/ci/check-codeql.py")
POLICY = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(POLICY)


class CodeqlPolicyTest(unittest.TestCase):
    def test_reports_location_rule_severity_and_blocks(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            report = {"version": "2.1.0", "runs": [{
                "tool": {"driver": {"name": "CodeQL", "rules": [{
                    "id": "js/incomplete-multi-character-sanitization",
                    "properties": {"security-severity": "7.8"}}]}},
                "results": [{"ruleId": "js/incomplete-multi-character-sanitization",
                             "message": {"text": "Unsafe replacement"}, "locations": [{
                                 "physicalLocation": {"artifactLocation": {"uri": "tests/frontend/ui.test.js"},
                                                      "region": {"startLine": 270}}}]}]}]}
            (root / "javascript.sarif").write_text(json.dumps(report), encoding="utf-8")
            output = io.StringIO()
            with contextlib.redirect_stdout(output):
                self.assertTrue(POLICY.check_report(root))
            self.assertIn("tests/frontend/ui.test.js:270", output.getvalue())
            self.assertIn("js/incomplete-multi-character-sanitization", output.getvalue())
            self.assertIn("severidad=7.8", output.getvalue())
            report["runs"][0]["results"] = []
            (root / "javascript.sarif").write_text(json.dumps(report), encoding="utf-8")
            self.assertFalse(POLICY.check_report(root))

    def test_missing_sarif_fails_closed(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaises(ValueError):
                POLICY.check_report(Path(directory))


if __name__ == "__main__":
    unittest.main()
