package com.wisp.red;

import com.wisp.aplicacion.ServidorWispApp;
import com.wisp.repositorio.ConexionBD;
import com.wisp.repositorio.DatabaseInitializer;
import com.wisp.repositorio.UsuarioDAO;
import com.wisp.repositorio.dto.UsuarioDTO;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServidorMensajeriaTest {

    @TempDir
    private Path directorioTemporal;

    private ServidorMensajeria servidorWs;
    private ServidorHttpEstatico servidorHttp;

    private static final class ClientePruebaWs extends WebSocketClient {

        private final BlockingQueue<String> recibidos = new LinkedBlockingQueue<>();
        private final CountDownLatch cierreLatch = new CountDownLatch(1);

        ClientePruebaWs(URI uri) {
            super(uri);
        }

        @Override
        public void onOpen(ServerHandshake handshake) {
        }

        @Override
        public void onMessage(String mensaje) {
            recibidos.offer(mensaje);
        }

        @Override
        public void onClose(int codigo, String razon, boolean remoto) {
            cierreLatch.countDown();
        }

        @Override
        public void onError(Exception ex) {
        }

        String esperarTrama(Predicate<String> filtro) throws InterruptedException {
            long limiteNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < limiteNs) {
                long restanteMs = TimeUnit.NANOSECONDS.toMillis(limiteNs - System.nanoTime());
                String trama = recibidos.poll(Math.max(10L, restanteMs), TimeUnit.MILLISECONDS);
                if (trama != null && filtro.test(trama)) {
                    return trama;
                }
            }
            throw new AssertionError("No se recibió la trama esperada dentro del tiempo límite.");
        }

        boolean esperarCierre() throws InterruptedException {
            return cierreLatch.await(3, TimeUnit.SECONDS);
        }
    }

    private static int buscarPuertoLibre() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static String b64(String texto) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(texto.getBytes(StandardCharsets.UTF_8));
    }

    private static String unb64(String textoB64) {
        return new String(Base64.getUrlDecoder().decode(textoB64), StandardCharsets.UTF_8);
    }

    private static char[] generarSecretoDinamico() {
        return ("sec-" + UUID.randomUUID() + "-" + System.nanoTime()).toCharArray();
    }

    @BeforeEach
    void prepararEntorno() throws SQLException {
        Path rutaBd = directorioTemporal.resolve("wisp-red.db");
        System.setProperty("wisp.db.path", rutaBd.toString());
        DatabaseInitializer.inicializar();
    }

    @AfterEach
    void detenerRecursos() {
        if (servidorHttp != null) {
            servidorHttp.detener();
            servidorHttp = null;
        }
        if (servidorWs != null) {
            servidorWs.detenerServidor();
            servidorWs = null;
        }
        System.clearProperty("wisp.db.path");
        ConexionBD.limpiarCacheTemporal();
    }

    @Test
    void sesionRevocadaNoPuedeSeguirUsandoSocketAbierto() throws Exception {
        String clave = new String(generarSecretoDinamico());
        new UsuarioDAO().crearConClave("Persona", clave.toCharArray());
        servidorWs = new ServidorMensajeria("127.0.0.1", buscarPuertoLibre());
        servidorWs.iniciarServidor();
        var cliente = new ClientePruebaWs(URI.create("ws://127.0.0.1:" + servidorWs.obtenerPuertoEscucha()));
        try {
            assertTrue(cliente.connectBlocking(3, TimeUnit.SECONDS));
            cliente.send("LOGIN|" + b64("Persona") + "|" + b64(clave));
            String tokenPrimero = cliente.esperarTrama(t -> t.startsWith("LOGIN_OK|")).split("\\|")[3];
            cliente.esperarTrama(t -> t.startsWith("USERS_LIST|"));

            // Reautenticar en el mismo socket revoca el token anterior en SQLite
            cliente.send("LOGIN|" + b64("Persona") + "|" + b64(clave));
            String tokenSegundo = cliente.esperarTrama(t -> t.startsWith("LOGIN_OK|")).split("\\|")[3];
            cliente.esperarTrama(t -> t.startsWith("USERS_LIST|"));
            assertTrue(new com.wisp.repositorio.SesionDAO().buscar(tokenPrimero).isEmpty());

            new com.wisp.repositorio.SesionDAO().eliminar(tokenSegundo);
            cliente.send("USERS");
            assertTrue(cliente.esperarTrama(t -> t.startsWith("ERROR|")).startsWith("ERROR|SESSION_EXPIRED|"));
        } finally {
            cliente.closeBlocking();
        }
    }

    @Test
    void destinatarioRevocadoNoRecibeMensajesEnSocketAbierto() throws Exception {
        String clave = new String(generarSecretoDinamico());
        var usuarios = new UsuarioDAO();
        var a = usuarios.crearConClave("Emisor", clave.toCharArray());
        var b = usuarios.crearConClave("Receptor", clave.toCharArray());
        servidorWs = new ServidorMensajeria("127.0.0.1", buscarPuertoLibre());
        servidorWs.iniciarServidor();
        URI uri = URI.create("ws://127.0.0.1:" + servidorWs.obtenerPuertoEscucha());
        var emisor = new ClientePruebaWs(uri);
        var receptor = new ClientePruebaWs(uri);
        try {
            assertTrue(emisor.connectBlocking(3, TimeUnit.SECONDS));
            assertTrue(receptor.connectBlocking(3, TimeUnit.SECONDS));
            emisor.send("LOGIN|" + a.idUsuario() + "|" + b64(clave));
            emisor.esperarTrama(t -> t.startsWith("LOGIN_OK|"));
            receptor.send("LOGIN|" + b.idUsuario() + "|" + b64(clave));
            String token = receptor.esperarTrama(t -> t.startsWith("LOGIN_OK|")).split("\\|")[3];
            receptor.esperarTrama(t -> t.startsWith("USERS_LIST|"));
            new com.wisp.repositorio.SesionDAO().eliminar(token);
            emisor.send("SEND|" + b.idUsuario() + "|" + b64("Privado") + "|revoked-recipient");
            emisor.esperarTrama(t -> t.startsWith("SENT|"));
            receptor.esperarTrama(t -> t.startsWith("ERROR|SESSION_EXPIRED|"));
            assertFalse(receptor.recibidos.stream().anyMatch(t -> t.startsWith("MESSAGE|")));
        } finally {
            emisor.closeBlocking();
            receptor.closeBlocking();
        }
    }

    @Test
    void arranqueFallaSiPuertoOcupado() throws Exception {
        try (ServerSocket ocupado = new ServerSocket(0)) {
            servidorWs = new ServidorMensajeria("127.0.0.1", ocupado.getLocalPort());
            assertThrows(IllegalStateException.class, servidorWs::iniciarServidor);
        }
    }

    @Test
    void configuracionLocalSeguraPorDefecto() {
        var config = ServidorWispApp.leerConfiguracion(Map.of());
        assertEquals(8000, config.puertoHttp());
        assertEquals(8080, config.puertoWs());
        assertTrue(config.exigirAutenticacion());
        assertFalse(config.sembrarUsuarios());
        assertThrows(IllegalArgumentException.class,
                () -> ServidorWispApp.leerConfiguracion(Map.of("WISP_HOST", "0.0.0.0")));
    }

    @Test
    void constructorValidaArgumentosYDetectaLoopbackSinAbrirSqlite() {
        assertThrows(IllegalArgumentException.class, () -> new ServidorMensajeria("", 8081));
        assertThrows(IllegalArgumentException.class, () -> new ServidorMensajeria("localhost", 0));
        assertThrows(IllegalArgumentException.class, () -> new ServidorMensajeria("localhost", 70000));

        assertTrue(ServidorMensajeria.esDireccionLoopback("localhost"));
        assertTrue(ServidorMensajeria.esDireccionLoopback("127.0.0.1"));
        assertFalse(ServidorMensajeria.esDireccionLoopback("0.0.0.0"));
        assertFalse(ServidorMensajeria.esDireccionLoopback("   "));
    }

    @Test
    void flujoCompletoEntreDosClientesConAckDeduplicacionHistorialResumeYLogout() throws Exception {
        String clave = new String(generarSecretoDinamico());
        DatabaseInitializer.asegurarUsuariosPrueba(true, clave.toCharArray());
        UsuarioDAO usuarioDAO = new UsuarioDAO();
        UsuarioDTO adriana = usuarioDAO.buscarPorNombre("Adriana").orElseThrow();
        UsuarioDTO angela = usuarioDAO.buscarPorNombre("Angela").orElseThrow();

        int puertoWs = buscarPuertoLibre();
        servidorWs = new ServidorMensajeria("127.0.0.1", puertoWs, false);
        servidorWs.iniciarServidor();

        URI uri = URI.create("ws://127.0.0.1:" + servidorWs.obtenerPuertoEscucha());
        ClientePruebaWs clienteAdriana = new ClientePruebaWs(uri);
        ClientePruebaWs clienteAngela = new ClientePruebaWs(uri);
        try {
            assertTrue(clienteAdriana.connectBlocking(3, TimeUnit.SECONDS));
            assertEquals("CONNECTED|AUTH_REQUIRED",
                    clienteAdriana.esperarTrama(t -> t.startsWith("CONNECTED|")));

            // Rechazo de SEND sin sesión activa
            clienteAdriana.send("SEND|" + angela.idUsuario() + "|" + b64("Hola") + "|request-invalid");
            assertTrue(clienteAdriana.esperarTrama(t -> t.startsWith("ERROR|"))
                    .startsWith("ERROR|AUTH_REQUIRED|"));

            // Rechazo de usuario inexistente en LOGIN
            clienteAdriana.send("LOGIN|9999");
            assertTrue(clienteAdriana.esperarTrama(t -> t.startsWith("ERROR|"))
                    .startsWith("ERROR|AUTH_INVALID|"));

            // LOGIN exitoso de Adriana por nombre en Base64
            clienteAdriana.send("LOGIN|" + b64("adriana") + "|" + b64(clave));
            String loginAdriana = clienteAdriana.esperarTrama(t -> t.startsWith("LOGIN_OK|"));
            String[] partesLoginAdriana = loginAdriana.split("\\|", -1);
            assertEquals(4, partesLoginAdriana.length);
            assertEquals(String.valueOf(adriana.idUsuario()), partesLoginAdriana[1]);
            assertEquals("Adriana", unb64(partesLoginAdriana[2]));
            String tokenAdriana = partesLoginAdriana[3];
            assertFalse(tokenAdriana.isBlank());

            String listaInicial = clienteAdriana.esperarTrama(t -> t.startsWith("USERS_LIST|"));
            assertTrue(listaInicial.contains(adriana.idUsuario() + "," + b64("Adriana") + ",Conectado"));
            assertTrue(listaInicial.contains(angela.idUsuario() + "," + b64("Angela") + ",Desconectado"));

            // LOGIN de Angela por ID -> Adriana recibe USER_STATUS Conectado
            assertTrue(clienteAngela.connectBlocking(3, TimeUnit.SECONDS));
            assertEquals("CONNECTED|AUTH_REQUIRED",
                    clienteAngela.esperarTrama(t -> t.startsWith("CONNECTED|")));
            clienteAngela.send("LOGIN|" + angela.idUsuario() + "|" + b64(clave));
            assertTrue(clienteAngela.esperarTrama(t -> t.startsWith("LOGIN_OK|"))
                    .startsWith("LOGIN_OK|" + angela.idUsuario() + "|"));
            clienteAngela.esperarTrama(t -> t.startsWith("USERS_LIST|"));

            String avisoAngelaConectada = clienteAdriana.esperarTrama(t -> t.startsWith("USER_STATUS|"));
            assertEquals(
                    "USER_STATUS|" + angela.idUsuario() + "|" + b64("Angela") + "|Conectado",
                    avisoAngelaConectada);

            // Historial inicialmente vacío
            clienteAdriana.send("HISTORY|" + angela.idUsuario());
            assertEquals("HISTORY_EMPTY|" + angela.idUsuario(),
                    clienteAdriana.esperarTrama(t -> t.startsWith("HISTORY_")));

            // Validaciones de SEND: auto-mensaje, usuario inexistente y mensaje vacío
            clienteAdriana.send("SEND|" + adriana.idUsuario() + "|" + b64("Auto") + "|request-invalid");
            assertTrue(clienteAdriana.esperarTrama(t -> t.startsWith("ERROR|"))
                    .startsWith("ERROR|SELF_MESSAGE|"));

            clienteAdriana.send("SEND|7777|" + b64("Hola") + "|request-invalid");
            assertTrue(clienteAdriana.esperarTrama(t -> t.startsWith("ERROR|"))
                    .startsWith("ERROR|USER_NOT_FOUND|"));

            clienteAdriana.send("SEND|" + angela.idUsuario() + "|" + b64("   ") + "|request-invalid");
            assertTrue(clienteAdriana.esperarTrama(t -> t.startsWith("ERROR|"))
                    .startsWith("ERROR|INVALID_MESSAGE|"));

            // Envío real con clientTempId -> estado inicial ENVIADO (nunca ENTREGADO sin ACK)
            String textoSaludo = "¡Hola Angela! Mensaje con tubería | y acentos.";
            clienteAdriana.send("SEND|" + angela.idUsuario() + "|" + b64(textoSaludo) + "|tmp-001");
            String sent1 = clienteAdriana.esperarTrama(t -> t.startsWith("SENT|"));
            String[] partesSent1 = sent1.split("\\|", -1);
            assertEquals(5, partesSent1.length);
            int idMensaje = Integer.parseInt(partesSent1[1]);
            assertEquals("ENVIADO", partesSent1[2]);
            assertEquals("tmp-001", partesSent1[4]);

            // Deduplicación de clientTempId: devuelve el mismo idMensaje sin duplicar fila
            clienteAdriana.send("SEND|" + angela.idUsuario() + "|" + b64(textoSaludo) + "|tmp-001");
            String sentDuplicado = clienteAdriana.esperarTrama(t -> t.startsWith("SENT|"));
            assertEquals(sent1, sentDuplicado);

            // Angela recibe MESSAGE con estado ENVIADO y envía ACK_DELIVERED
            String recibidoAngela = clienteAngela.esperarTrama(t -> t.startsWith("MESSAGE|"));
            String[] partesMsg = recibidoAngela.split("\\|", -1);
            assertEquals(7, partesMsg.length);
            assertEquals(String.valueOf(idMensaje), partesMsg[1]);
            assertEquals(String.valueOf(adriana.idUsuario()), partesMsg[2]);
            assertEquals("Adriana", unb64(partesMsg[3]));
            assertEquals(textoSaludo, unb64(partesMsg[4]));
            assertEquals("ENVIADO", partesMsg[6]);

            clienteAngela.send("ACK_DELIVERED|" + idMensaje);
            String statusEntregado = clienteAdriana.esperarTrama(t -> t.startsWith("MESSAGE_STATUS|"));
            assertEquals("MESSAGE_STATUS|" + idMensaje + "|ENTREGADO", statusEntregado);

            // Consulta de HISTORY verifica 1 solo mensaje persistido y en estado ENTREGADO
            clienteAdriana.send("HISTORY|" + angela.idUsuario());
            String histStart = clienteAdriana.esperarTrama(t -> t.startsWith("HISTORY_START|"));
            assertTrue(histStart.endsWith("|" + angela.idUsuario()));
            String histItem = clienteAdriana.esperarTrama(t -> t.startsWith("HISTORY_ITEM|"));
            String[] partesHist = histItem.split("\\|", -1);
            assertEquals(String.valueOf(idMensaje), partesHist[1]);
            assertEquals(textoSaludo, unb64(partesHist[4]));
            assertEquals("ENTREGADO", partesHist[6]);
            String histEnd = clienteAdriana.esperarTrama(t -> t.startsWith("HISTORY_END|"));
            assertTrue(histEnd.endsWith("|" + angela.idUsuario()));

            // Reconexión de Adriana mediante RESUME|<sessionToken>
            ClientePruebaWs clienteAdrianaReconexion = new ClientePruebaWs(uri);
            try {
                assertTrue(clienteAdrianaReconexion.connectBlocking(3, TimeUnit.SECONDS));
                clienteAdrianaReconexion.esperarTrama(t -> t.startsWith("CONNECTED|"));
                clienteAdrianaReconexion.send("RESUME|" + tokenAdriana);
                assertTrue(clienteAdrianaReconexion.esperarTrama(t -> t.startsWith("LOGIN_OK|"))
                        .endsWith("|" + tokenAdriana));
                clienteAdrianaReconexion.esperarTrama(t -> t.startsWith("USERS_LIST|"));
                assertEquals(
                        "USER_STATUS|" + adriana.idUsuario() + "|" + b64("Adriana") + "|Conectado",
                        clienteAngela.esperarTrama(t -> t.startsWith("USER_STATUS|")));
                assertTrue(clienteAdriana.esperarCierre());

                // Token expirado devuelve SESSION_EXPIRED
                new com.wisp.repositorio.SesionDAO().eliminar(tokenAdriana);
                ClientePruebaWs clienteExpirado = new ClientePruebaWs(uri);
                try {
                    assertTrue(clienteExpirado.connectBlocking(3, TimeUnit.SECONDS));
                    clienteExpirado.esperarTrama(t -> t.startsWith("CONNECTED|"));
                    clienteExpirado.send("RESUME|" + tokenAdriana);
                    assertTrue(clienteExpirado.esperarTrama(t -> t.startsWith("ERROR|"))
                            .startsWith("ERROR|SESSION_EXPIRED|"));
                } finally {
                    clienteExpirado.closeBlocking();
                }

                // LOGOUT invalida sesión y difunde USER_STATUS Desconectado a Angela
                clienteAdrianaReconexion.send("LOGOUT");
                assertEquals("LOGOUT_OK",
                        clienteAdrianaReconexion.esperarTrama("LOGOUT_OK"::equals));
                String avisoDesconectada =
                        clienteAngela.esperarTrama(t -> t.startsWith("USER_STATUS|"));
                assertEquals(
                        "USER_STATUS|" + adriana.idUsuario() + "|" + b64("Adriana") + "|Desconectado",
                        avisoDesconectada);
            } finally {
                clienteAdrianaReconexion.closeBlocking();
            }
        } finally {
            clienteAdriana.closeBlocking();
            clienteAngela.closeBlocking();
        }
    }

    @Test
    void modoAutenticacionObligatoriaExigeClaveAplicaRateLimitYServidorHttpSirveConfig() throws Exception {
        char[] secretoAcceso = generarSecretoDinamico();
        char[] secretoIncorrecto = generarSecretoDinamico();
        String secretoTexto = new String(secretoAcceso);
        String incorrectoTexto = new String(secretoIncorrecto);

        DatabaseInitializer.asegurarUsuariosPrueba(true, secretoAcceso);

        int puertoWs = buscarPuertoLibre();
        ServidorWispApp.ConfiguracionApp config = ServidorWispApp.leerConfiguracion(Map.of(
                "WISP_HOST", "127.0.0.1",
                "WISP_HTTP_PORT", String.valueOf(buscarPuertoLibre()),
                "WISP_WS_PORT", String.valueOf(puertoWs),
                "WISP_SEED_USERS", "false",
                "WISP_REQUIRE_AUTH", "true"));
        assertTrue(config.exigirAutenticacion());

        assertThrows(IllegalArgumentException.class, () -> ServidorWispApp.leerConfiguracion(Map.of(
                "WISP_HOST", "0.0.0.0", "WISP_REQUIRE_AUTH", "false")));

        try (ServidorWispApp.InstanciaWisp instancia = ServidorWispApp.iniciar(config, null)) {
            assertTrue(instancia.lineaEstadoListo().startsWith("WISP_READY http://127.0.0.1:"));

            HttpClient http = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(3))
                    .build();
            String baseHttp = "http://127.0.0.1:" + instancia.obtenerPuertoHttp();

            HttpResponse<String> respConfig = http.send(
                    HttpRequest.newBuilder(URI.create(baseHttp + "/api/config")).GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertEquals(200, respConfig.statusCode());
            assertEquals(
                    "{\"status\":\"UP\",\"wsPort\":" + instancia.obtenerPuertoWs()
                            + ",\"authRequired\":true}",
                    respConfig.body());

            HttpResponse<String> respHealth = http.send(
                    HttpRequest.newBuilder(URI.create(baseHttp + "/api/health")).GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertEquals(200, respHealth.statusCode());

            HttpResponse<String> respMetodoNoPermitido = http.send(
                    HttpRequest.newBuilder(URI.create(baseHttp + "/api/config"))
                            .POST(HttpRequest.BodyPublishers.noBody())
                            .build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertEquals(405, respMetodoNoPermitido.statusCode());

            HttpResponse<String> respHtml = http.send(
                    HttpRequest.newBuilder(URI.create(baseHttp + "/prueba.html")).GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertEquals(200, respHtml.statusCode());
            assertNotNull(respHtml.headers().firstValue("Content-Type").orElse(null));

            HttpResponse<String> respTraversal = http.send(
                    HttpRequest.newBuilder(URI.create(baseHttp + "/..%2Fschema.sql")).GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertEquals(400, respTraversal.statusCode());

            HttpResponse<String> resp404 = http.send(
                    HttpRequest.newBuilder(URI.create(baseHttp + "/no-existe-recurso.js")).GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertEquals(404, resp404.statusCode());

            URI uriWs = URI.create("ws://127.0.0.1:" + instancia.obtenerPuertoWs());

            // Cliente que falla 5 veces recibe RATE_LIMIT y se cierra
            ClientePruebaWs clienteAtacante = new ClientePruebaWs(uriWs);
            try {
                assertTrue(clienteAtacante.connectBlocking(3, TimeUnit.SECONDS));
                assertEquals("CONNECTED|AUTH_REQUIRED",
                        clienteAtacante.esperarTrama(t -> t.startsWith("CONNECTED|")));

                clienteAtacante.send("LOGIN|Adriana");
                assertTrue(clienteAtacante.esperarTrama(t -> t.startsWith("ERROR|"))
                        .startsWith("ERROR|AUTH_REQUIRED|"));

                for (int i = 0; i < 3; i++) {
                    clienteAtacante.send("LOGIN|Adriana|" + b64(incorrectoTexto));
                    assertTrue(clienteAtacante.esperarTrama(t -> t.startsWith("ERROR|"))
                            .startsWith("ERROR|AUTH_INVALID|"));
                }

                // 5to fallo dispara RATE_LIMIT y cierra el socket
                clienteAtacante.send("LOGIN|Adriana|" + b64(incorrectoTexto));
                assertTrue(clienteAtacante.esperarTrama(t -> t.startsWith("ERROR|"))
                        .startsWith("ERROR|RATE_LIMIT|"));
                assertTrue(clienteAtacante.esperarCierre());
            } finally {
                clienteAtacante.closeBlocking();
            }

            // Cliente con credencial correcta inicia sesión exitosamente
            ClientePruebaWs clienteValido = new ClientePruebaWs(uriWs);
            try {
                assertTrue(clienteValido.connectBlocking(3, TimeUnit.SECONDS));
                clienteValido.esperarTrama(t -> t.startsWith("CONNECTED|"));
                clienteValido.send("LOGIN|" + b64("Adriana") + "|" + b64(secretoTexto));
                assertTrue(clienteValido.esperarTrama(t -> t.startsWith("LOGIN_OK|"))
                        .startsWith("LOGIN_OK|"));
            } finally {
                clienteValido.closeBlocking();
            }
        }
    }
}
