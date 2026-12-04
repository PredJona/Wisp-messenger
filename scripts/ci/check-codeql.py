"""Aplica el umbral de seguridad al SARIF de un único lenguaje de CodeQL."""

import json
import sys
from collections import Counter
from pathlib import Path


def check_report(directory):
    reports = sorted(directory.glob("*.sarif"))
    if not reports:
        raise ValueError("Falta el informe SARIF")
    blocked = Counter()
    for path in reports:
        report = json.loads(path.read_text(encoding="utf-8"))
        if report["version"] != "2.1.0" or not report["runs"]:
            raise ValueError("Informe SARIF vacío o incompatible")
        for run in report["runs"]:
            tool = run["tool"]
            if tool["driver"]["name"] != "CodeQL":
                raise ValueError("Se esperaba un informe de CodeQL")
            if any(not invocation["executionSuccessful"] for invocation in run.get("invocations", [])):
                raise ValueError("CodeQL indicó un error de ejecución")
            components = [tool["driver"], *tool.get("extensions", [])]
            scores = {
                rule["id"]: float(rule.get("properties", {}).get("security-severity", 0))
                for component in components for rule in component.get("rules", [])
            }
            if not scores:
                raise ValueError("Falta el catálogo de reglas de CodeQL")
            for result in run["results"]:
                rule_id = result["ruleId"]
                if scores[rule_id] >= 7.0:
                    blocked[rule_id] += 1
    for rule_id, count in sorted(blocked.items()):
        print(f"{rule_id}: {count}")
    print(f"Hallazgos CodeQL con severidad >= 7.0: {sum(blocked.values())}")
    return bool(blocked)


if __name__ == "__main__":
    sys.exit(check_report(Path(sys.argv[1])))
