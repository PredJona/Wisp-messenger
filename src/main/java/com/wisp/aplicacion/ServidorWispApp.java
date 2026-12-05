package com.wisp.aplicacion;

import com.wisp.red.ServidorHttpEstatico;
import com.wisp.red.ServidorMensajeria;
import com.wisp.repositorio.DatabaseInitializer;
import java.io.IOException;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Punto de entrada de despliegue para Wisp Messenger: inicializa SQLite, arranca el servidor
 * WebSocket y el servidor HTTP estático, y registra el apagado ordenado.
 */
public final class ServidorWispApp {

    private static final String HOST_POR_DEFECTO = "127.0.0.1";
    private static final int PUERTO_HTTP_POR_DEFECTO = 8000;
    private static final int PUERTO_WS_POR_DEFECTO = 8080;

    private ServidorWispApp() {
    }

    /**
     * Configuración resuelta del proceso Wisp a partir de variables de entorno.
     *
     * @param host interfaz de red de enlace
     * @param puertoHttp puerto HTTP configurado
     * @param puertoWs puerto WebSocket configurado
     * @param sembrarUsuarios indica si deben sembrarse usuarios de prueba
     * @param exigirAutenticacion indica si se fuerza autenticación por clave
     */
    public record ConfiguracionApp(
            String host,
            int puertoHttp,
            int puertoWs,
            boolean sembrarUsuarios,
            boolean exigirAutenticacion) {
    }

    /**
     * Instancia en ejecución de los servicios HTTP y WebSocket de Wisp.
     */
    public static final class InstanciaWisp implements AutoCloseable {

        private final ServidorMensajeria servidorWs;
        private final ServidorHttpEstatico servidorHttp;
        private final String host;
        private final AtomicBoolean cerrada = new AtomicBoolean();
        private final CountDownLatch cierre = new CountDownLatch(1);

        InstanciaWisp(
                String host,
                ServidorMensajeria servidorWs,
                ServidorHttpEstatico servidorHttp) {
            this.host = host;
            this.servidorWs = servidorWs;
            this.servidorHttp = servidorHttp;
        }

        public int obtenerPuertoHttp() {
            return servidorHttp.obtenerPuertoEscucha();
        }

        public int obtenerPuertoWs() {
            return servidorWs.obtenerPuertoEscucha();
        }

        public String lineaEstadoListo() {
            return "WISP_READY http://" + host + ":" + obtenerPuertoHttp()
                    + " ws://" + host + ":" + obtenerPuertoWs();
        }

        @Override
        public void close() {
            if (cerrada.compareAndSet(false, true)) {
                try {
                    servidorHttp.detener();
                    servidorWs.detenerServidor();
                } finally {
                    cierre.countDown();
                }
            }
        }
    }

    /**
     * Punto de entrada principal del backend Wisp Messenger.
     *
     * @param args argumentos de línea de comandos (no utilizados)
     * @throws SQLException si falla la inicialización de SQLite
     * @throws IOException si falla la apertura de puertos de red
     */
    public static void main(String[] args) throws SQLException, IOException {
        Map<String, String> entorno = new HashMap<>(System.getenv());
        for (String tipo : new String[]{"http", "ws"}) {
            String valor = System.getProperty("wisp." + tipo + ".port");
            if (valor != null) {
                entorno.put("WISP_" + tipo.toUpperCase(java.util.Locale.ROOT) + "_PORT", valor);
            }
        }
        ConfiguracionApp config = leerConfiguracion(entorno);
        char[] claveSemilla = extraerClaveSemilla(entorno.get("WISP_SEED_ACCESS_KEY"));
        try {
            InstanciaWisp instancia = iniciar(config, claveSemilla);
            Runtime.getRuntime().addShutdownHook(
                    new Thread(instancia::close, "wisp-shutdown-hook"));
            System.out.println(instancia.lineaEstadoListo());
            if ("true".equals(entorno.get("WISP_MANAGED_PROCESS"))) {
                Thread.ofPlatform().daemon().name("wisp-parent-monitor").start(() -> {
                    try {
                        BufferedReader entrada = new BufferedReader(
                                new InputStreamReader(System.in, StandardCharsets.UTF_8));
                        String linea;
                        while ((linea = entrada.readLine()) != null) {
                            if ("WISP_SHUTDOWN".equals(linea)) {
                                break;
                            }
                        }
                    } catch (IOException e) {
                        System.err.println("Canal del proceso padre cerrado: " + e.getMessage());
                    } finally {
                        instancia.close();
                    }
                });
            }
            try {
                instancia.cierre.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                instancia.close();
            }
        } finally {
            if (claveSemilla != null) {
                Arrays.fill(claveSemilla, '\0');
            }
        }
    }

    /**
     * Resuelve la configuración a partir de un mapa de variables de entorno.
     *
     * @param entorno mapa clave-valor de variables de entorno
     * @return configuración validada
     */
    public static ConfiguracionApp leerConfiguracion(Map<String, String> entorno) {
        String hostRaw = entorno.get("WISP_HOST");
        String host = (hostRaw == null || hostRaw.isBlank()) ? HOST_POR_DEFECTO : hostRaw.trim();
        if (!HOST_POR_DEFECTO.equals(host)) {
            throw new IllegalArgumentException("WISP solo admite 127.0.0.1.");
        }

        int puertoHttp = leerPuerto(entorno.get("WISP_HTTP_PORT"), PUERTO_HTTP_POR_DEFECTO);
        String wsPortEnv = entorno.get("WISP_WS_PORT");
        if (wsPortEnv == null || wsPortEnv.isBlank()) {
            wsPortEnv = entorno.get("WISP_PORT");
        }
        int puertoWs = leerPuerto(wsPortEnv, PUERTO_WS_POR_DEFECTO);

        if (puertoHttp == puertoWs) {
            throw new IllegalArgumentException("HTTP y WebSocket necesitan puertos diferentes.");
        }
        return new ConfiguracionApp(host, puertoHttp, puertoWs, false, true);
    }

    /**
     * Inicializa SQLite y arranca los servidores WebSocket y HTTP.
     *
     * @param config configuración de ejecución
     * @param claveSemilla clave opcional para los usuarios sembrados
     * @return instancia activa cerrable
     * @throws SQLException si falla SQLite
     * @throws IOException si falla el enlace HTTP
     */
    public static InstanciaWisp iniciar(ConfiguracionApp config, char[] claveSemilla)
            throws SQLException, IOException {
        DatabaseInitializer.inicializar();
        DatabaseInitializer.asegurarUsuariosPrueba(config.sembrarUsuarios(), claveSemilla);

        ServidorMensajeria servidorWs = new ServidorMensajeria(
                config.host(),
                config.puertoWs(),
                config.exigirAutenticacion());
        servidorWs.configurarOrigen("http://127.0.0.1:" + config.puertoHttp());
        servidorWs.iniciarServidor();

        try {
            int puertoWsReal = servidorWs.obtenerPuertoEscucha();
            ServidorHttpEstatico servidorHttp = new ServidorHttpEstatico(
                    config.host(),
                    config.puertoHttp(),
                    puertoWsReal,
                    config.exigirAutenticacion());
            servidorHttp.iniciar();
            servidorWs.configurarOrigen(
                    "http://" + config.host() + ":" + servidorHttp.obtenerPuertoEscucha());
            return new InstanciaWisp(config.host(), servidorWs, servidorHttp);
        } catch (IOException | RuntimeException e) {
            servidorWs.detenerServidor();
            throw e;
        }
    }

    private static int leerPuerto(String valor, int porDefecto) {
        if (valor == null || valor.isBlank()) {
            return porDefecto;
        }
        int puerto = Integer.parseInt(valor.trim());
        if (puerto < 1 || puerto > 65535) {
            throw new IllegalArgumentException("Puerto fuera de rango (1..65535): " + valor);
        }
        return puerto;
    }

    private static char[] extraerClaveSemilla(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        return valor.trim().toCharArray();
    }
}
