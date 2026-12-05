"""Validate the reports produced by this job and export numeric metrics for Actions."""

import json
import os
from pathlib import Path
import sys
import xml.etree.ElementTree as ET


def report(key, value):
    print(f"{key}={value}")
    if "GITHUB_OUTPUT" in os.environ:
        with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
            print(f"{key}={value}", file=output)


def count_tests(paths):
    cases = [case for path in paths for case in ET.parse(path).iter("testcase")]
    failed = sum(any(case.find(tag) is not None for tag in ("failure", "error")) for case in cases)
    skipped = sum(case.find("skipped") is not None for case in cases)
    report("tests", f"{len(cases) - failed - skipped}/{len(cases)}")
    if not cases or failed or skipped:
        raise SystemExit("La suite debe ejecutar al menos una prueba y aprobarlas todas.")


def main(suite):
    if suite == "e2e":
        count_tests([Path("reports/e2e-junit.xml")])
        return
    if suite == "java":
        count_tests(Path("target/surefire-reports").glob("TEST-*.xml"))
        root = ET.parse("target/site/jacoco/jacoco.xml").getroot()
        line = root.find("./counter[@type='LINE']")
        if line is None:
            raise SystemExit("Falta el total de líneas en el informe JaCoCo.")
        covered, missed = int(line.attrib["covered"]), int(line.attrib["missed"])
    elif suite == "frontend":
        count_tests([Path("reports/vitest-junit.xml")])
        summary = json.loads(Path("coverage/coverage-summary.json").read_text(encoding="utf-8"))
        line = summary["total"]["lines"]
        covered, missed = int(line["covered"]), int(line["total"]) - int(line["covered"])
    else:
        raise SystemExit("Elige java, frontend o e2e.")
    if min(covered, missed) < 0 or covered + missed == 0:
        raise SystemExit("El informe debe incluir líneas instrumentadas.")
    report("lines", f"{100 * covered / (covered + missed):.2f}%")


if __name__ == "__main__":
    main(sys.argv[1])
