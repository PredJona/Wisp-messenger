package com.wisp.red;

import com.wisp.repositorio.ConexionBD;
import com.wisp.repositorio.DatabaseInitializer;
import com.wisp.repositorio.UsuarioDAO;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServidorMensajeriaTest {
    @TempDir
    Path temp;

    @Test
    void dosClientesRealesIntercambianTextoYRecuperanHistorial() throws Exception {
        ConexionBD bd = new ConexionBD(temp.resolve("ws.db"));
        DatabaseInitializer.inicializar(bd);
        UsuarioDAO usuarios = new UsuarioDAO(bd);
        int a = usuarios.registrar("A").idUsuario();
        int b = usuarios.registrar("B").idUsuario();
        String origen = "http://127.0.0.1:8000";
        ServidorMensajeria servidor = new ServidorMensajeria(0, bd, origen);
        servidor.start();
        try {
            assertTrue(servidor.esperarInicio());
            URI uri = URI.create("ws://127.0.0.1:" + servidor.getPort());
            try (HttpClient cliente = HttpClient.newHttpClient()) {
                Bandeja ba = new Bandeja();
                Bandeja bb = new Bandeja();
                WebSocket wa = conectar(cliente, uri, origen, ba);
                WebSocket wb = conectar(cliente, uri, origen, bb);
                try {
                    ba.esperar("CONNECTED");
                    bb.esperar("CONNECTED");
                    enviar(wa, "SEND|" + b + "|YQ");
                    ba.esperar("ERROR|");
                    enviar(wa, "LOGIN|" + a);
                    ba.esperar("LOGIN_OK|");
                    enviar(wb, "LOGIN|" + b);
                    bb.esperar("LOGIN_OK|");
                    enviar(wa, "CONTACTS");
                    ba.esperar("CONTACTS|");
                    String contenido = Base64.getUrlEncoder().withoutPadding()
                            .encodeToString("Hola Panamá 🌿 | WISP".getBytes(StandardCharsets.UTF_8));
                    enviar(wa, "SEND|" + b + "|" + contenido);
                    String confirmacion = ba.esperar("SENT|");
                    assertTrue(confirmacion.endsWith("|ENVIADO"));
                    assertEquals(confirmacion.substring(5), bb.esperar("MESSAGE|").substring(8));
                    enviar(wb, "SEND|" + a + "|SG9sYQ");
                    bb.esperar("SENT|");
                    ba.esperar("MESSAGE|");
                    enviar(wa, "HISTORY|" + b);
                    ba.esperar("HISTORY_START|");
                    assertEquals(confirmacion.substring(5), ba.esperar("HISTORY_ITEM|").substring(13));
                    ba.esperar("HISTORY_ITEM|");
                    ba.esperar("HISTORY_END|");
                    enviar(wa, "LOGIN|999");
                    ba.esperar("ERROR|");
                    enviar(wa, "SEND|" + a + "|YQ");
                    ba.esperar("ERROR|");
                    enviar(wa, "SEND|" + b + "|");
                    ba.esperar("ERROR|");
                    enviar(wa, "INVALID");
                    ba.esperar("ERROR|");
                } finally {
                    wa.abort();
                    wb.abort();
                }
            }
        } finally {
            servidor.stop(1000);
        }
    }

    private static WebSocket conectar(HttpClient cliente, URI uri, String origen, Bandeja bandeja)
            throws Exception {
        return cliente.newWebSocketBuilder().header("Origin", origen)
                .buildAsync(uri, bandeja).get(10, TimeUnit.SECONDS);
    }

    private static void enviar(WebSocket ws, String texto) throws Exception {
        ws.sendText(texto, true).get(5, TimeUnit.SECONDS);
    }

    private static final class Bandeja implements WebSocket.Listener {
        private final BlockingQueue<String> mensajes = new LinkedBlockingQueue<>();
        private final StringBuilder fragmentos = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence datos, boolean ultimo) {
            fragmentos.append(datos);
            if (ultimo) {
                mensajes.add(fragmentos.toString());
                fragmentos.setLength(0);
            }
            ws.request(1);
            return null;
        }

        String esperar(String prefijo) throws InterruptedException {
            long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            while (System.nanoTime() < limite) {
                String trama = mensajes.poll(100, TimeUnit.MILLISECONDS);
                if (trama != null && trama.startsWith(prefijo)) {
                    return trama;
                }
            }
            String ausente = null;
            assertNotNull(ausente, "No llegó " + prefijo);
            throw new AssertionError(prefijo);
        }
    }
}
