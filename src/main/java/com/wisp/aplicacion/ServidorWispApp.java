package com.wisp.aplicacion;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.wisp.red.ServidorMensajeria;
import com.wisp.repositorio.ConexionBD;
import com.wisp.repositorio.DatabaseInitializer;
import com.wisp.repositorio.UsuarioDAO;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;

/** Un solo proceso Java sirve HTTP, WebSocket y SQLite en loopback. */
public final class ServidorWispApp {
    private static final Map<String, String> TIPOS = Map.of(
            "html", "text/html; charset=utf-8", "css", "text/css; charset=utf-8",
            "js", "text/javascript; charset=utf-8", "svg", "image/svg+xml");

    private ServidorWispApp() { }

    public static void main(String[] args) throws Exception {
        ConexionBD bd = new ConexionBD(Path.of(System.getProperty("wisp.db.path", "data/wisp.db")));
        DatabaseInitializer.inicializar(bd);
        UsuarioDAO usuarios = new UsuarioDAO(bd);
        for (String nombre : new String[]{"Usuario A", "Usuario B"}) {
            if (usuarios.buscarPorNombre(nombre).isEmpty()) {
                usuarios.registrar(nombre);
            }
        }
        int puertoHttp = Integer.getInteger("wisp.http.port", 8000);
        int puertoWs = Integer.getInteger("wisp.ws.port", 8080);
        String origen = "http://127.0.0.1:" + puertoHttp;
        HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1", puertoHttp), 0);
        ServidorMensajeria ws = new ServidorMensajeria(puertoWs, bd, origen);
        http.createContext("/", intercambio -> servir(intercambio, puertoWs));
        try {
            ws.start();
            if (!ws.esperarInicio()) {
                throw new IOException("No se inició WebSocket.");
            }
            http.start();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                http.stop(0);
                try {
                    ws.stop(1000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
        } catch (Exception e) {
            http.stop(0);
            ws.stop(1000);
            throw e;
        }
        System.out.println("WISP local: " + origen);
        for (var usuario : usuarios.listarTodos()) {
            System.out.println(usuario.idUsuario() + ": " + usuario.nombreUsuario());
        }
    }

    static void servir(HttpExchange intercambio, int puertoWs) throws IOException {
        try (intercambio) {
            if (!"GET".equals(intercambio.getRequestMethod())) {
                intercambio.sendResponseHeaders(405, -1);
                return;
            }
            String ruta = intercambio.getRequestURI().getPath();
            if ("/config.json".equals(ruta)) {
                byte[] bytes = ("{\"websocket\":\"ws://127.0.0.1:" + puertoWs + "\"}")
                        .getBytes(StandardCharsets.UTF_8);
                responder(intercambio, "application/json", bytes, puertoWs);
                return;
            }
            if ("/".equals(ruta)) {
                ruta = "/index.html";
            }
            if (!ruta.matches("/[a-zA-Z0-9_/-]+\\.(html|js|css|svg)")) {
                intercambio.sendResponseHeaders(404, -1);
                return;
            }
            try (InputStream entrada = ServidorWispApp.class.getResourceAsStream("/static" + ruta)) {
                if (entrada == null) {
                    intercambio.sendResponseHeaders(404, -1);
                    return;
                }
                responder(intercambio, TIPOS.get(ruta.substring(ruta.lastIndexOf('.') + 1)),
                        entrada.readAllBytes(), puertoWs);
            }
        }
    }

    private static void responder(HttpExchange intercambio, String tipo, byte[] bytes, int puertoWs)
            throws IOException {
        intercambio.getResponseHeaders().set("Content-Type", tipo);
        intercambio.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        intercambio.getResponseHeaders().set("Cache-Control", "no-store");
        intercambio.getResponseHeaders().set("Content-Security-Policy",
                "default-src 'self'; connect-src 'self' ws://127.0.0.1:" + puertoWs
                + "; frame-ancestors 'none'; base-uri 'none'");
        intercambio.sendResponseHeaders(200, bytes.length);
        intercambio.getResponseBody().write(bytes);
    }
}
