import js from "@eslint/js";

export default [
    js.configs.recommended,
    {
        files: ["src/main/resources/static/js/**/*.js", "src/main/resources/static/ui/**/*.js", "tests/frontend/**/*.js", "scripts/check-frontend-syntax.js"],
        languageOptions: {
            globals: {
                console: "readonly",
                setTimeout: "readonly",
                clearTimeout: "readonly",
                WebSocket: "readonly",
                TextEncoder: "readonly", TextDecoder: "readonly", Uint8Array: "readonly",
                btoa: "readonly", atob: "readonly", document: "readonly", window: "readonly",
                fetch: "readonly", location: "readonly"
            }
        }
    }
];
