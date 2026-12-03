import { defineConfig } from "vitest/config";

export default defineConfig({
    test: {
        include: ["tests/frontend/**/*.test.js"],
        environment: "node",
        passWithNoTests: false,
        allowOnly: false,
        silent: "passed-only",
        reporters: ["default", "junit"],
        outputFile: { junit: "reports/vitest-junit.xml" },
        coverage: {
            provider: "v8",
            include: ["src/main/resources/static/js/**/*.js"],
            reporter: ["text", "html", "json-summary"],
            thresholds: {
                statements: 98,
                branches: 98,
                functions: 95,
                lines: 98
            }
        }
    }
});
