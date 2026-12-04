import { vi } from "vitest";

// El test decide cuándo se abre o se cierra cada conexión.
export function instalarWebSocketSimulado() {
    const sockets = [];
    class SocketSimulado {
        static CONNECTING = 0;
        static OPEN = 1;
        static CLOSED = 3;
        readyState = SocketSimulado.CONNECTING;
        send = vi.fn();

        constructor(url) {
            this.url = url;
            sockets.push(this);
        }

        abrir() {
            this.readyState = SocketSimulado.OPEN;
            this.onopen();
        }

        close() {
            this.readyState = SocketSimulado.CLOSED;
            this.onclose();
        }
    }
    vi.stubGlobal("WebSocket", SocketSimulado);
    return sockets;
}
