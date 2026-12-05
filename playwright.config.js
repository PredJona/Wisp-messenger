import { defineConfig } from "@playwright/test";

export default defineConfig({
    testDir: "./tests/e2e",
    fullyParallel: false,
    workers: 1,
    forbidOnly: Boolean(process.env.CI),
    retries: 0,
    timeout: 60000,
    expect: { timeout: 10000 },
    reporter: [["list"], ["html", { open: "never" }], ["junit", { outputFile: "reports/e2e-junit.xml" }]],
    use: {
        browserName: "chromium",
        trace: "retain-on-failure",
        screenshot: "only-on-failure"
    }
});
