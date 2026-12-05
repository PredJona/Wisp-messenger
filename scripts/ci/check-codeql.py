"""Aplica el umbral de seguridad al SARIF de un único lenguaje de CodeQL."""

import json
import sys
from collections import Counter
from pathlib import Path


def _extraer_ubicacion(result):
    for location in result.get("locations", []):
        physical = location.get("physicalLocation", {})
        uri = physical.get("artifactLocation", {}).get("uri")
        if uri:
            linea = physical.get("region", {}).get("startLine", 1)
            return uri, linea
    return "<sin-archivo>", 0


def check_report(directory):
    reports = sorted(directory.glob("*.sarif"))
    if not reports:
        raise ValueError("Falta el informe SARIF")
    blocked = Counter()
    findings = []
    for path in reports:
        report = json.loads(path.read_text(encoding="utf-8"))
        if report["version"] != "2.1.0" or not report["runs"]:
            raise ValueError("Informe SARIF vacío o incompatible")
        for run in report["runs"]:
            tool = run["tool"]
            if tool["driver"]["name"] != "CodeQL":
                raise ValueError("Se esperaba un informe de CodeQL")
            if any(
                not invocation["executionSuccessful"]
                for invocation in run.get("invocations", [])
            ):
                raise ValueError("CodeQL indicó un error de ejecución")
            components = [tool["driver"], *tool.get("extensions", [])]
            scores = {
                rule["id"]: float(rule.get("properties", {}).get("security-severity", 0))
                for component in components
                for rule in component.get("rules", [])
            }
            if not scores:
                raise ValueError("Falta el catálogo de reglas de CodeQL")
            for result in run["results"]:
                rule_id = result["ruleId"]
                severity = scores[rule_id]
                if severity >= 7.0:
                    blocked[rule_id] += 1
                    uri, linea = _extraer_ubicacion(result)
                    mensaje = " ".join(
                        result.get("message", {}).get("text", "").split()
                    )
                    findings.append((uri, linea, rule_id, severity, mensaje))
    for uri, linea, rule_id, severity, mensaje in sorted(findings):
        detalle = f" - {mensaje}" if mensaje else ""
        print(f"{uri}:{linea} [{rule_id}] (severidad={severity:.1f}){detalle}")
    for rule_id, count in sorted(blocked.items()):
        print(f"{rule_id}: {count}")
    print(f"Hallazgos CodeQL con severidad >= 7.0: {sum(blocked.values())}")
    return bool(blocked)


if __name__ == "__main__":
    sys.exit(1 if check_report(Path(sys.argv[1])) else 0)
