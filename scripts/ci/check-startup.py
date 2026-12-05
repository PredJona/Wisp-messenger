"""Smoke-test documented entry points with isolated SQLite and default ports."""
import json
import os
from pathlib import Path
import queue
import signal
import subprocess
import tempfile
import threading
import time
from urllib.request import urlopen


ROOT = Path(__file__).resolve().parents[2]


def check(command):
    with tempfile.TemporaryDirectory(prefix="wisp-startup-") as directory:
        env = dict(os.environ, WISP_DB_PATH=str(Path(directory) / "wisp.db"),
                   WISP_DB_TEMP="false", WISP_MANAGED_PROCESS="true",
                   WISP_HTTP_PORT="8000", WISP_WS_PORT="8080", WISP_HOST="127.0.0.1",
                   WISP_SEED_USERS="false", WISP_REQUIRE_AUTH="true")
        args = ["cmd.exe", "/d", "/s", "/c", command] if os.name == "nt" else ["sh", "-c", "exec " + command]
        process = subprocess.Popen(args, cwd=ROOT, env=env, stdin=subprocess.PIPE,
                                   stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                   text=True, encoding="utf-8", errors="replace",
                                   start_new_session=os.name != "nt")
        lines = queue.Queue()

        def read_output():
            for line in process.stdout:
                lines.put(line)

        reader = threading.Thread(target=read_output, daemon=True)
        reader.start()
        output = []
        try:
            deadline = time.monotonic() + 120
            while time.monotonic() < deadline:
                try:
                    line = lines.get(timeout=0.5)
                    output.append(line)
                    if "WISP_READY http://127.0.0.1:8000 ws://127.0.0.1:8080" in line:
                        break
                except queue.Empty:
                    if process.poll() is not None:
                        raise RuntimeError("".join(output))
            else:
                raise TimeoutError("".join(output))
            with urlopen("http://127.0.0.1:8000/api/health", timeout=5) as response:
                health = json.load(response)
            assert health == {"status": "UP", "wsPort": 8080, "authRequired": True}, health
            with urlopen("http://127.0.0.1:8000/", timeout=5) as response:
                assert b"WISP" in response.read()
            assert (Path(directory) / "wisp.db").is_file()
            print(f"PASS: {command} (HTTP 8000, WS 8080, SQLite)", flush=True)
        finally:
            # Maven forwards stdin to the managed Java entry point. CLI wrappers
            # use their own private pipe, so dispose only this test's process tree.
            try:
                process.stdin.write("WISP_SHUTDOWN\n")
                process.stdin.flush()
                process.wait(timeout=3)
            except (BrokenPipeError, OSError, subprocess.TimeoutExpired):
                if os.name == "nt":
                    subprocess.run(["taskkill", "/PID", str(process.pid), "/T", "/F"],
                                   capture_output=True, check=False)
                else:
                    os.killpg(process.pid, signal.SIGINT)
                try:
                    process.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    os.killpg(process.pid, signal.SIGKILL)
                    process.wait(timeout=5)
            reader.join(timeout=5)
            process.stdin.close()
            process.stdout.close()


if __name__ == "__main__":
    for entry_point in ["mvn -B -ntp compile exec:java", "npm start",
                        "start-wisp.bat" if os.name == "nt" else "sh ./start-wisp.sh"]:
        check(entry_point)
