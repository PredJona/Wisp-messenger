import { spawnSync } from "node:child_process";
import { globSync } from "node:fs";
import process from "node:process";

const files = [...globSync("src/main/resources/static/js/**/*.js"), ...globSync("src/main/resources/static/ui/**/*.js")].sort();
if (files.length === 0) {
    throw new Error("No se encontraron módulos JavaScript para validar.");
}
for (const file of files) {
    const result = spawnSync(process.execPath, ["--check", file], { stdio: "inherit" });
    if (result.error) throw result.error;
    if (result.status !== 0) process.exit(result.status ?? 1);
}
console.log(`Sintaxis correcta en ${files.length} módulos.`);
