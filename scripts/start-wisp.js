import { spawn, spawnSync } from "node:child_process";
import { existsSync, readdirSync } from "node:fs";
import { readFile } from "node:fs/promises";
import { homedir } from "node:os";
import { delimiter, join, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

export const projectRoot = fileURLToPath(new URL("../", import.meta.url));
const windows = process.platform === "win32";
const classpathFile = join(projectRoot, "target", "wisp-classpath.txt");

function resolveRuntimeEnv(baseEnv = process.env) {
    const env = { ...baseEnv };
    if (!env.JAVA_HOME && spawnSync(windows ? "java.exe" : "java", ["-version"], { env, windowsHide: true }).status !== 0) {
        const jdksDir = join(homedir(), ".jdks");
        if (existsSync(jdksDir)) {
            const candidate = readdirSync(jdksDir)
                .filter(name => !name.startsWith("."))
                .map(name => join(jdksDir, name))
                .find(dir => existsSync(join(dir, "bin", windows ? "java.exe" : "java")));
            if (candidate) env.JAVA_HOME = candidate;
        }
    }
    if (!env.WISP_MAVEN_CMD && windows && spawnSync("cmd.exe", ["/d", "/s", "/c", "mvn.cmd -v"], { env, windowsHide: true }).status !== 0) {
        const jetbrains = "C:\\Program Files\\JetBrains";
        if (existsSync(jetbrains)) {
            for (const ide of readdirSync(jetbrains)) {
                for (const pluginDir of ["maven-plugin", "maven"]) {
                    const candidate = join(jetbrains, ide, "plugins", pluginDir, "lib", "maven3", "bin", "mvn.cmd");
                    if (existsSync(candidate)) { env.WISP_MAVEN_CMD = candidate; break; }
                }
                if (env.WISP_MAVEN_CMD) break;
            }
        }
    }
    return env;
}

export async function buildWisp(rawEnv = process.env) {
    const env = resolveRuntimeEnv(rawEnv);
    const executable = env.WISP_MAVEN_CMD || (windows ? "mvn.cmd" : "mvn");
    const args = ["-B", "-ntp", "compile", "org.apache.maven.plugins:maven-dependency-plugin:3.7.0:build-classpath",
        "-Dmdep.outputFile=target/wisp-classpath.txt", "-Dmdep.includeScope=runtime"];
    // Windows requires cmd.exe for Maven's .cmd launcher. Arguments are fixed;
    // the only configurable value is the executable path, never shell code.
    if (/["\r\n%&|<>^!]/.test(executable)) {
        throw new Error("WISP_MAVEN_CMD debe ser una ruta de ejecutable válida.");
    }
    const command = `"${executable}" ${args.join(" ")}`;
    const child = windows && /\.(cmd|bat)$/i.test(executable)
        ? spawn(env.ComSpec || "cmd.exe", ["/d", "/s", "/c",
            executable.includes(" ") ? `"${command}"` : command],
        { cwd: projectRoot, env, stdio: "inherit", windowsHide: true, windowsVerbatimArguments: true })
        : spawn(executable, args, { cwd: projectRoot, env, stdio: "inherit", windowsHide: true });
    await new Promise((fulfill, reject) => {
        child.once("error", reject);
        child.once("exit", code => code === 0 ? fulfill() : reject(new Error(`Maven terminó con código ${code}.`)));
    });
}

export async function startWisp({ env: rawEnv = process.env, build = true, onOutput = text => process.stdout.write(text) } = {}) {
    const env = resolveRuntimeEnv(rawEnv);
    if (build) await buildWisp(env);
    const dependencies = (await readFile(classpathFile, "utf8")).trim();
    const java = env.JAVA_HOME ? join(env.JAVA_HOME, "bin", windows ? "java.exe" : "java") : "java";
    const child = spawn(java, ["-cp", [join(projectRoot, "target", "classes"), dependencies].join(delimiter),
        "com.wisp.aplicacion.ServidorWispApp"], {
        cwd: projectRoot,
        env: { ...env, WISP_MANAGED_PROCESS: "true" },
        stdio: ["pipe", "pipe", "pipe"],
        windowsHide: true
    });
    let output = "";
    let settleReady;
    let rejectReady;
    const ready = new Promise((fulfill, reject) => { settleReady = fulfill; rejectReady = reject; });
    const timeout = setTimeout(() => rejectReady(new Error(`El servidor no arrancó a tiempo.\n${output}`)), 30000);
    const exited = new Promise(fulfill => {
        child.once("error", error => { rejectReady(error); fulfill(1); });
        child.once("exit", code => { rejectReady(new Error(`Java terminó (${code}).\n${output}`)); fulfill(code); });
    });
    const consume = data => {
        const text = data.toString();
        output = (output + text).slice(-20000);
        onOutput(text);
        const match = /WISP_READY (http:\/\/\S+) (ws:\/\/\S+)/.exec(output);
        if (match) settleReady({ httpUrl: match[1], wsUrl: match[2] });
    };
    child.stdout.on("data", consume);
    child.stderr.on("data", consume);
    // The Java managed process closes on this private stdin channel; no HTTP
    // shutdown endpoint is exposed. SIGTERM alone is not graceful on Windows.
    child.stdin.on("error", () => {});
    let stopping;
    const stop = () => stopping ||= (async () => {
        if (child.exitCode !== null) return child.exitCode;
        child.stdin.end("WISP_SHUTDOWN\n");
        const force = setTimeout(() => child.kill("SIGKILL"), 10000);
        try { return await exited; } finally { clearTimeout(force); }
    })();
    try {
        const addresses = await ready;
        return { ...addresses, child, exited, stop };
    } catch (error) {
        await stop();
        throw error;
    } finally {
        clearTimeout(timeout);
    }
}

if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
    try {
        const server = await startWisp();
        console.log(`Abre ${server.httpUrl} en dos sesiones de navegador y registra dos cuentas.`);
        console.log("Ctrl+C detiene HTTP, WebSocket y SQLite.");
        const stop = () => { void server.stop(); };
        process.on("SIGINT", stop);
        process.on("SIGTERM", stop);
        process.on("SIGBREAK", stop);
        process.exitCode = (await server.exited) ?? 1;
    } catch (error) {
        console.error(`No se pudo iniciar WISP: ${error.message}`);
        process.exitCode = 1;
    }
}
