import { randomUUID } from "node:crypto";
import { test as base, expect } from "@playwright/test";
import { mkdtemp, rm } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { createServer } from "node:net";
import { DatabaseSync } from "node:sqlite";
import { startWisp, buildWisp } from "../../scripts/start-wisp.js";

export const testPassword = "test-" + randomUUID();

async function availablePort() {
    const server = createServer();
    await new Promise((fulfill, reject) => {
        server.once("error", reject);
        server.listen(0, "127.0.0.1", fulfill);
    });
    const { port } = server.address();
    await new Promise(fulfill => server.close(fulfill));
    return port;
}

export const test = base.extend({
    wisp: [async ({}, use) => {
        const directory = await mkdtemp(join(tmpdir(), "wisp-e2e-"));
        const dbPath = join(directory, "messages.db");
        const httpPort = await availablePort();
        let wsPort = await availablePort();
        while (wsPort === httpPort) wsPort = await availablePort();
        const env = {
            ...process.env,
            WISP_HOST: "127.0.0.1", WISP_HTTP_PORT: String(httpPort), WISP_WS_PORT: String(wsPort),
            WISP_DB_PATH: dbPath, WISP_DB_TEMP: "false", WISP_SEED_USERS: "false",
            WISP_REQUIRE_AUTH: "true", WISP_SEED_ACCESS_KEY: ""
        };
        let current;
        let logs = "";
        const launch = async () => {
            current = await startWisp({ env, build: false, onOutput: text => { logs += text; } });
            const response = await fetch(`${current.httpUrl}/api/health`);
            expect(await response.json()).toMatchObject({ status: "UP", wsPort });
        };
        const stop = async () => {
            if (!current) return;
            expect(await current.stop(), "Java debe cerrar ordenadamente con código 0").toBe(0);
            await expect.poll(async () => {
                try { await fetch(`${current.httpUrl}/api/health`); return true; } catch { return false; }
            }).toBe(false);
            for (const port of [httpPort, wsPort]) {
                const probe = createServer();
                await new Promise((fulfill, reject) => {
                    probe.once("error", reject);
                    probe.listen(port, "127.0.0.1", fulfill);
                });
                await new Promise(fulfill => probe.close(fulfill));
            }
        };
        try {
            await buildWisp(env);
            await launch();
            await use({
                httpUrl: `http://127.0.0.1:${httpPort}`, wsUrl: `ws://127.0.0.1:${wsPort}`,
                stop, restart: launch,
                query(sql, ...params) {
                    const database = new DatabaseSync(dbPath, { readOnly: true });
                    try { return database.prepare(sql).all(...params); } finally { database.close(); }
                }
            });
        } catch (error) {
            console.error(logs);
            throw error;
        } finally {
            try { await stop(); } finally {
                await rm(directory, { recursive: true, force: true, maxRetries: 5 });
            }
        }
    }, { scope: "worker", timeout: 180000 }]
});

export { expect };

export function b64(value) { return Buffer.from(value, "utf8").toString("base64url"); }

// Native WebSocket talks to the same Java server as the browsers. No routes,
// transport replacements or simulated responses are installed in this suite.
export async function connectProtocol(url, username) {
    const socket = new WebSocket(url);
    const frames = [];
    socket.addEventListener("message", event => frames.push(String(event.data)));
    await new Promise((fulfill, reject) => {
        socket.addEventListener("open", fulfill, { once: true });
        socket.addEventListener("error", reject, { once: true });
    });
    const client = {
        frames,
        send: value => socket.send(value),
        async wait(prefix, after = 0) {
            await expect.poll(() => frames.slice(after).find(frame => frame.startsWith(prefix))).toBeTruthy();
            return frames.slice(after).find(frame => frame.startsWith(prefix));
        },
        async close() {
            if (socket.readyState === WebSocket.CLOSED) return;
            await new Promise(fulfill => { socket.addEventListener("close", fulfill, { once: true }); socket.close(); });
        }
    };
    await client.wait("CONNECTED|");
    if (username) {
        client.send(`LOGIN|${b64(username)}|${b64(testPassword)}`);
        await expect.poll(() => frames.some(f => f.startsWith("LOGIN_OK|") || f.startsWith("ERROR|AUTH_INVALID|"))).toBe(true);
        if (!frames.some(f => f.startsWith("LOGIN_OK|"))) {
            client.send(`REGISTER|${b64(username)}|${b64(testPassword)}`);
            await client.wait("LOGIN_OK|");
        }
    }
    return client;
}
