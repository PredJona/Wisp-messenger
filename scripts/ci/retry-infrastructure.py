"""Retry transient download failures only; never retry a failed quality/security policy."""
import re
import subprocess
import sys
import time

TRANSIENT = re.compile(
    r"(?:\b429\b|\b50[234]\b|timed? ?out|connection reset|temporary failure|"
    r"too many requests|toomanyrequests|connection refused|could not resolve host)", re.I
)


def main(command):
    if not command:
        raise SystemExit("Expected a command to execute")
    # subprocess needs the Windows Maven launcher; Linux executes without a shell.
    for attempt in range(3):
        result = subprocess.run(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                text=True, encoding="utf-8", errors="replace", check=False)
        print(result.stdout, end="", flush=True)
        if result.returncode == 0:
            return 0
        if attempt == 2 or not TRANSIENT.search(result.stdout):
            return result.returncode
        delay = 15 * (2 ** attempt)
        print(f"Transient infrastructure failure; retrying in {delay}s", flush=True)
        time.sleep(delay)
    return 1


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
