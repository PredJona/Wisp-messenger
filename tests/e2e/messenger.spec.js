import { test, expect, b64, connectProtocol, testPassword } from "./fixtures.js";

async function login(page, wisp, username, contactId) {
    await page.goto(wisp.httpUrl);
    await page.locator("#login-user").fill(username);
    await page.locator("#login-password").fill(testPassword);
    await page.locator("#login-submit").click();
    await expect(page.locator("#app-screen")).toBeVisible();
    await page.locator("#new-chat-btn").click();
    await page.locator(`#directory-results [data-contact-id="${contactId}"]`).click();
    await expect(page.locator("#message-input")).toBeEnabled();
}

function bubble(page, text) {
    return page.locator("#message-list .message-bubble").filter({ has: page.locator(".message-text", { hasText: text }) });
}

async function send(page, text) {
    await page.locator("#message-input").fill(text);
    await page.locator("#send-btn").click();
}

test("dos navegadores intercambian Unicode, persisten, recargan y se reconectan sin duplicados", async ({ browser, wisp }) => {
    const contextA = await browser.newContext();
    let browserB = await browser.browserType().launch();
    let contextB = await browserB.newContext({ viewport: { width: 390, height: 844 } });
    const a = await contextA.newPage();
    let b = await contextB.newPage();
    const framesA = [];
    const framesB = [];
    const errors = [];
    for (const [page, frames] of [[a, framesA], [b, framesB]]) {
        page.on("pageerror", error => errors.push(error.message));
        page.on("websocket", socket => {
            socket.on("framesent", event => frames.push(`OUT:${event.payload}`));
            socket.on("framereceived", event => frames.push(`IN:${event.payload}`));
        });
    }
    try {
        for (const [page, name] of [[a, "Adriana"], [b, "Angela"]]) {
            await page.goto(wisp.httpUrl);
            await expect(page.locator("#login-connection-text")).toContainText("Conectado");
            await page.locator("#login-user").fill(name);
            await page.locator("#login-password").fill(testPassword);
            await page.locator("#register-submit").click();
            await expect(page.locator("#app-screen")).toBeVisible();
        }
        await a.locator("#new-chat-btn").click();
        await a.locator('#directory-results [data-contact-id="2"]').click();
        await b.locator("#new-chat-btn").click();
        await b.locator('#directory-results [data-contact-id="1"]').click();

        const tokenA = await a.evaluate(() => sessionStorage.getItem("wisp.sessionToken"));
        const tokenB = await b.evaluate(() => sessionStorage.getItem("wisp.sessionToken"));
        expect(tokenA).toBeTruthy();
        expect(tokenB).toBeTruthy();
        expect(tokenA).not.toBe(tokenB);
        const first = "¡Hola Ángela! 🌲🦝 漢字 | ; , <img src=x onerror=alert(1)>";
        const reply = "Respuesta desde otra sesión: café ☕ 👩🏽‍💻 🌎";
        await send(a, first);
        await expect(bubble(b, first)).toHaveCount(1);
        await expect(bubble(a, first)).toHaveAttribute("data-status", "Entregado");
        await send(b, reply);
        await expect(bubble(a, reply)).toHaveCount(1);
        await expect(bubble(b, reply)).toHaveAttribute("data-status", "Entregado");
        expect(await a.locator("#message-list img").count()).toBe(0);
        const rows = wisp.query("SELECT * FROM mensajes WHERE contenido IN (?, ?) ORDER BY id_mensaje", first, reply);
        expect(rows).toHaveLength(2);
        expect(rows.map(row => row.estado_envio)).toEqual(["ENTREGADO", "ENTREGADO"]);
        expect(rows.map(row => [row.remitente_id, row.destinatario_id])).toEqual([[1, 2], [2, 1]]);
        expect(framesB).toContain(`OUT:ACK_DELIVERED|${rows[0].id_mensaje}`);
        expect(framesA).toContain(`OUT:ACK_DELIVERED|${rows[1].id_mensaje}`);
        await a.screenshot({ path: "reports/e2e/usuario-a.png", fullPage: true });
        await b.screenshot({ path: "reports/e2e/usuario-b.png", fullPage: true });
        expect(await b.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
        await b.locator("#mobile-back-btn").click();
        await expect(b.locator("#sidebar")).toBeVisible();
        await b.locator('#contact-list [data-contact-id="1"]').click();
        await expect(bubble(b, first)).toHaveCount(1);
        await browserB.close();
        await expect(a.locator("#chat-contact-pill-text")).toHaveText("Desconectado");
        const offline = "Mensaje con navegador B cerrado";
        await send(a, offline);
        await expect(bubble(a, offline)).toHaveAttribute("data-status", "Enviado");
        browserB = await browser.browserType().launch();
        contextB = await browserB.newContext({ viewport: { width: 390, height: 844 } });
        b = await contextB.newPage();
        b.on("pageerror", error => errors.push(error.message));
        await login(b, wisp, "Angela", 1);
        await expect(bubble(b, offline)).toHaveCount(1);
        await expect(bubble(a, offline)).toHaveAttribute("data-status", "Entregado");
        await a.reload();
        await b.reload();
        for (const page of [a, b]) {
            await expect(bubble(page, first)).toHaveCount(1);
            await expect(bubble(page, reply)).toHaveCount(1);
        }
        // Stop the real Java process, then reopen the same SQLite database.
        await wisp.stop();
        await expect(a.locator("#chat-network-banner")).toBeVisible();
        await expect(b.locator("#chat-network-banner")).toBeVisible();
        await expect(a.locator("#message-input")).toBeDisabled();
        await wisp.restart();
        await expect(a.locator("#sidebar-status-text")).toHaveText("Conectado", { timeout: 20000 });
        await expect(b.locator("#sidebar-status-text")).toHaveText("Conectado", { timeout: 20000 });
        const after = "Tras reiniciar Java y recuperar SQLite 🔄";
        await send(a, after);
        await expect(bubble(b, after)).toHaveCount(1);
        await expect(bubble(a, after)).toHaveAttribute("data-status", "Entregado");
        for (const page of [a, b]) {
            await expect(bubble(page, first)).toHaveCount(1);
            await expect(bubble(page, reply)).toHaveCount(1);
            await expect(page.locator("#message-list .message-bubble")).toHaveCount(4);
        }
        expect(wisp.query("SELECT id_mensaje FROM mensajes WHERE contenido = ?", after)).toHaveLength(1);
        expect(errors).toEqual([]);
    } finally {
        await contextA.close();
        await browserB.close();
    }
});

test("la entrega exige ACK del destinatario y el reintento con el mismo ID no duplica SQLite", async ({ wisp }) => {
    const a = await connectProtocol(wisp.wsUrl, "Adriana");
    const b = await connectProtocol(wisp.wsUrl, "Angela");
    try {
        const text = "Confirmación explícita 📨";
        const frame = `SEND|2|${b64(text)}|e2e-real-ack`;
        a.send(frame);
        const sent = (await a.wait("SENT|")).split("|");
        const id = Number(sent[1]);
        expect(sent[2]).toBe("ENVIADO");
        await b.wait(`MESSAGE|${id}|`);
        expect(wisp.query("SELECT estado_envio FROM mensajes WHERE id_mensaje = ?", id)[0].estado_envio).toBe("ENVIADO");
        expect(a.frames.some(value => value === `MESSAGE_STATUS|${id}|ENTREGADO`)).toBe(false);
        a.send(`ACK_DELIVERED|${id}`);
        await a.wait("ERROR|FORBIDDEN|");
        expect(wisp.query("SELECT estado_envio FROM mensajes WHERE id_mensaje = ?", id)[0].estado_envio).toBe("ENVIADO");
        b.send(`ACK_DELIVERED|${id}`);
        await a.wait(`MESSAGE_STATUS|${id}|ENTREGADO`);
        expect(wisp.query("SELECT estado_envio FROM mensajes WHERE id_mensaje = ?", id)[0].estado_envio).toBe("ENTREGADO");
        const before = a.frames.length;
        a.send(frame);
        const resent = (await a.wait("SENT|", before)).split("|");
        expect(resent[1]).toBe(String(id));
        expect(wisp.query("SELECT id_mensaje FROM mensajes WHERE contenido = ?", text)).toHaveLength(1);
        expect(b.frames.filter(value => value.startsWith(`MESSAGE|${id}|`))).toHaveLength(1);
        const token = a.frames.find(value => value.startsWith("LOGIN_OK|")).split("|")[3];
        await wisp.stop();
        await wisp.restart();
        const reanudado = await connectProtocol(wisp.wsUrl);
        try {
            reanudado.send(`RESUME|${token}`);
            await reanudado.wait("LOGIN_OK|");
            reanudado.send(frame);
            expect((await reanudado.wait("SENT|")).split("|")[1]).toBe(String(id));
            expect(wisp.query("SELECT id_mensaje FROM mensajes WHERE contenido = ?", text)).toHaveLength(1);
        } finally { await reanudado.close(); }
    } finally { await a.close(); await b.close(); }
});

test("pantallas reales, sesión reemplazada, reconexión manual y cierre de sesión", async ({ browser, wisp }) => {
    const ca = await browser.newContext();
    const cb = await browser.newContext();
    const a = await ca.newPage();
    const b = await cb.newPage();
    const errors = [];
    a.on("pageerror", error => errors.push(error.message));
    b.on("pageerror", error => errors.push(error.message));
    try {
        await login(a, wisp, "Adriana", 2);
        await a.locator("#open-contact-info-btn").click();
        await expect(a.locator("#info-contact-name")).toHaveText("Angela");
        await a.locator("#back-to-chat-btn").click();
        await a.locator('[data-nav="profile"]').click();
        await expect(a.locator("#profile-name")).toHaveText("Adriana");
        await a.locator('[data-nav="settings"]').click();
        await expect(a.locator("#diag-network-state")).toHaveText("Conectado");
        await a.locator("#settings-save-ws-btn").click();
        await a.locator('[data-nav="notices"]').click();
        await a.locator("#mark-all-read-btn").click();
        await expect(a.locator("#unread-badge")).toBeHidden();
        await a.locator('[data-nav="chats"]').click();
        await a.evaluate(async () => (await import("/js/connection.js")).desconectarServidor());
        await expect(a.locator("#chat-network-banner")).toBeVisible();
        await a.locator("#reconnect-manual-btn").click();
        await expect(a.locator("#message-input")).toBeEnabled();
        await login(b, wisp, "Adriana", 2);
        await expect(a.locator("#login-screen")).toBeVisible();
        await expect(a.locator("#login-error")).toContainText("otra pestaña");
        const token = await b.evaluate(() => sessionStorage.getItem("wisp.sessionToken"));
        await b.locator("#logout-open-btn").click();
        await b.locator("#cancel-logout-btn").click();
        await expect(b.locator("#logout-dialog")).toBeHidden();
        await b.locator("#logout-open-btn").click();
        await b.locator("#confirm-logout-btn").click();
        await expect(b.locator("#login-screen")).toBeVisible();
        const anon = await connectProtocol(wisp.wsUrl);
        try {
            anon.send(`RESUME|${token}`);
            await anon.wait("ERROR|SESSION_EXPIRED|");
        } finally { await anon.close(); }
        expect(errors).toEqual([]);
    } finally { await ca.close(); await cb.close(); }
});

test("una tercera cuenta no accede a conversaciones ajenas ni falsifica remitentes", async ({ wisp }) => {
    const c = await connectProtocol(wisp.wsUrl, "PersonaC");
    try {
        c.send("HISTORY|1");
        await c.wait("HISTORY_EMPTY|1");
        expect(c.frames.filter(frame => frame.startsWith("HISTORY_ITEM|"))).toEqual([]);
        c.send(`SEND|2|${b64("suplantado")}|forged|1`);
        await c.wait("ERROR|INVALID_MESSAGE|");
        expect(wisp.query("SELECT id_mensaje FROM mensajes WHERE contenido = ?", "suplantado")).toHaveLength(0);
    } finally { await c.close(); }
});

test("rechaza usuarios inexistentes y tramas inválidas sin escribir mensajes", async ({ page, wisp }) => {
    await page.goto(wisp.httpUrl);
    await page.locator("#login-user").fill("NoExisteE2E");
    await page.locator("#login-password").fill(testPassword);
    await page.locator("#login-submit").click();
    await expect(page.locator("#login-error")).toContainText("Credenciales inválidas");
    await expect(page.locator("#app-screen")).toBeHidden();

    // Rechazo de contraseña incorrecta para cuenta registrada existente
    await page.locator("#login-user").fill("Adriana");
    await page.locator("#login-password").fill("clave-incorrecta-000");
    await page.locator("#login-submit").click();
    await expect(page.locator("#login-error")).toContainText("Credenciales inválidas");
    await expect(page.locator("#app-screen")).toBeHidden();

    // Rechazo de comandos no autenticados y de token de sesión falsificado
    const anon = await connectProtocol(wisp.wsUrl);
    try {
        for (const cmd of ["USERS", "HISTORY|1", `SEND|2|${b64("sin sesion")}|u1`, "ACK_DELIVERED|1"]) {
            const before = anon.frames.length;
            anon.send(cmd);
            await anon.wait("ERROR|AUTH_REQUIRED|", before);
        }
        const beforeResume = anon.frames.length;
        anon.send("RESUME|token-inexistente-suplantado");
        await anon.wait("ERROR|SESSION_EXPIRED|", beforeResume);
    } finally {
        await anon.close();
    }

    const a = await connectProtocol(wisp.wsUrl, "Adriana");
    try {
        const count = wisp.query("SELECT count(*) AS n FROM mensajes")[0].n;
        const cases = [
            [`SEND|1|${b64("auto-mensaje")}|self`, "SELF_MESSAGE"],
            [`SEND|999999|${b64("hola")}|missing`, "USER_NOT_FOUND"],
            ["SEND|2||empty", "INVALID_MESSAGE"],
            [`SEND|2|${b64("   ")}|blank`, "INVALID_MESSAGE"],
            [`SEND|2|${b64("x".repeat(1001))}|long`, "INVALID_MESSAGE"],
            ["SEND|2|%%%|bad-base64", "INVALID_MESSAGE"],
            ["SEND|2", "INVALID_MESSAGE"]
        ];
        for (const [frame, code] of cases) {
            const before = a.frames.length;
            a.send(frame);
            await a.wait(`ERROR|${code}|`, before);
        }
        expect(wisp.query("SELECT count(*) AS n FROM mensajes")[0].n).toBe(count);
    } finally { await a.close(); }
});
