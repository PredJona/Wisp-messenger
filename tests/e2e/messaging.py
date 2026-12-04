"""E2E: two independent real browsers, Java WebSocket and temporary SQLite."""
import os
import signal
import sqlite3
import subprocess
import tempfile
import time
import urllib.request
from pathlib import Path

from playwright.sync_api import sync_playwright, expect

ROOT = Path(__file__).resolve().parents[2]
URL = "http://127.0.0.1:18000"
OUT = ROOT / "reports" / "e2e"
OUT.mkdir(parents=True, exist_ok=True)
A = "Hola Panamá 🌿 | prueba A"
B = "Recibido desde B ✅"
C = "Mensaje persistido mientras B estaba desconectado"


def stop(proc):
    if proc.poll() is None:
        os.killpg(proc.pid, signal.SIGTERM)
        try:
            proc.wait(timeout=15)
        except subprocess.TimeoutExpired:
            os.killpg(proc.pid, signal.SIGKILL)
            proc.wait(timeout=5)


def start(db, log):
    proc = subprocess.Popen(
        ["mvn", "-B", "-ntp", "compile", "exec:java",
         "-Dwisp.http.port=18000", "-Dwisp.ws.port=18080",
         "-Dwisp.db.path=" + str(db)],
        cwd=ROOT, stdout=log, stderr=subprocess.STDOUT,
        start_new_session=True,
    )
    try:
        deadline = time.monotonic() + 90
        while time.monotonic() < deadline:
            if proc.poll() is not None:
                raise RuntimeError("El servidor Java terminó antes de iniciar")
            try:
                with urllib.request.urlopen(URL + "/config.json", timeout=1) as response:
                    if response.status == 200:
                        return proc
            except OSError:
                time.sleep(0.5)
        raise RuntimeError("El servidor no inició en 90 segundos")
    except BaseException:
        stop(proc)
        raise


def login(page, user, peer):
    page.goto(URL)
    page.locator("#username").fill(str(user))
    page.locator("#login-submit").click()
    expect(page.locator("#greeting")).to_have_text(
        "Usuario " + ("A" if user == 1 else "B"), timeout=15000)
    page.locator(f"#people [data-user='{peer}']").click()
    expect(page.locator("#draft")).to_be_enabled(timeout=15000)


def message(page, text):
    page.locator("#draft").fill(text)
    page.locator("#send").click()
    expect(page.locator("#sendStatus")).to_have_text("Mensaje guardado por el servidor.")


def seen(page, text, mine):
    selector = "#messages .bubble.mine" if mine else "#messages .bubble:not(.mine)"
    expect(page.locator(selector).filter(has_text=text)).to_have_count(1)


def verify_rows(db, expected):
    with sqlite3.connect(db) as conn:
        rows = conn.execute(
            "SELECT remitente_id, destinatario_id, contenido, estado_envio "
            "FROM mensajes ORDER BY id_mensaje"
        ).fetchall()
    assert rows == expected, rows


def main():
    with tempfile.TemporaryDirectory(prefix="wisp-e2e-") as tmp, (OUT / "server.log").open("wb") as log:
        db = Path(tmp) / "wisp.db"
        proc = start(db, log)
        try:
            with sync_playwright() as p:
                browser = p.chromium.launch(channel="chrome", headless=True)
                ca = browser.new_context(viewport={"width": 1440, "height": 900})
                cb = browser.new_context(viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True)
                a, b = ca.new_page(), cb.new_page()
                errors = []
                for page in (a, b):
                    page.on("pageerror", lambda error: errors.append(str(error)))
                    page.set_default_timeout(20000)
                try:
                    login(a, 1, 2)
                    login(b, 2, 1)
                    expect(a.locator("#presence")).to_have_text("Conectado")
                    print("PASS: dos sesiones independientes, escritorio y móvil", flush=True)
                    message(a, A)
                    seen(a, A, True)
                    seen(b, A, False)
                    message(b, B)
                    seen(b, B, True)
                    seen(a, B, False)
                    rows = [(1, 2, A, "ENVIADO"), (2, 1, B, "ENVIADO")]
                    verify_rows(db, rows)
                    print("PASS: mensajes bidireccionales, Unicode y persistencia SQLite", flush=True)
                    a.screenshot(path=str(OUT / "usuario-a.png"))
                    b.screenshot(path=str(OUT / "usuario-b.png"))

                    login(a, 1, 2)
                    seen(a, A, True)
                    seen(a, B, False)
                    expect(a.locator("#messages .bubble")).to_have_count(2)
                    print("PASS: historial después de recargar, sin duplicados", flush=True)

                    cb.close()
                    expect(a.locator("#presence")).to_have_text("Desconectado")
                    message(a, C)
                    rows.append((1, 2, C, "ENVIADO"))
                    verify_rows(db, rows)
                    cb = browser.new_context(viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True)
                    b = cb.new_page()
                    b.on("pageerror", lambda error: errors.append(str(error)))
                    login(b, 2, 1)
                    seen(b, C, False)
                    print("PASS: mensaje a destinatario desconectado recuperado", flush=True)

                    stop(proc)
                    expect(a.locator("#network")).to_be_visible()
                    proc = start(db, log)
                    expect(a.locator("#draft")).to_be_enabled(timeout=30000)
                    expect(b.locator("#draft")).to_be_enabled(timeout=30000)
                    for page, mine_a in ((a, True), (b, False)):
                        seen(page, A, mine_a)
                        seen(page, B, not mine_a)
                        seen(page, C, mine_a)
                        expect(page.locator("#messages .bubble")).to_have_count(3)
                    verify_rows(db, rows)
                    assert not errors, errors
                    print("PASS: reinicio Java, reconexión e historial sin duplicados", flush=True)
                    print("PASS: sin excepciones JavaScript no controladas", flush=True)
                    a.screenshot(path=str(OUT / "reconexion-a.png"))
                    b.screenshot(path=str(OUT / "reconexion-b.png"))
                finally:
                    browser.close()
        finally:
            stop(proc)


if __name__ == "__main__":
    main()
