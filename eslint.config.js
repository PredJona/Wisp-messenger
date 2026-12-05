import js from "@eslint/js";

export default [
    js.configs.recommended,
    {
        files: ["src/main/resources/static/js/**/*.js", "tests/frontend/**/*.js", "scripts/check-frontend-syntax.js"],
        languageOptions: {
            globals: {
                console: "readonly",
                setTimeout: "readonly",
                clearTimeout: "readonly",
                WebSocket: "readonly",
                document: "readonly",
                window: "readonly",
                fetch: "readonly",
                URL: "readonly",
                sessionStorage: "readonly"
            }
        }
    }
];
