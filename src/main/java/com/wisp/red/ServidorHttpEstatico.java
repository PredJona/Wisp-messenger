package com.wisp.red;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Servidor HTTP ligero que expone los endpoints de diagnóstico/configuración y los activos
 * estáticos de la interfaz web desde el classpath {@code /static}.
 */
public class ServidorHttpEstatico {

    private static final int PUERTO_MAXIMO = 65535;
    private static final String PREFIJO_CLASSPATH = "/static";

    private final String direccion;
    private final int puertoConfigurado;
    private final int puertoWs;
    private final boolean exigirAutenticacion;

    private HttpServer servidor;
    private ExecutorService ejecutor;

    private record ArgumentosValidados(
            String direccion,
            int puertoHttp,
            int puertoWs,
            boolean exigirAutenticacion) {
    }

    /**
     * Construye el servidor HTTP validando los parámetros de red sin abrir sockets en el constructor.
     *
     * @param direccion interfaz IP o host de enlace
     * @param puertoHttp puerto HTTP (0 para efímero o 1..65535)
     * @param puertoWs puerto WebSocket anunciado en {@code /api/config}
     * @param exigirAutenticacion flag {@code authRequired} anunciado al cliente web
     */
    public ServidorHttpEstatico(
            String direccion,
            int puertoHttp,
            int puertoWs,
            boolean exigirAutenticacion) {
        this(validarArgumentos(direccion, puertoHttp, puertoWs, exigirAutenticacion));
    }

    private ServidorHttpEstatico(ArgumentosValidados args) {
        this.direccion = args.direccion();
        this.puertoConfigurado = args.puertoHttp();
        this.puertoWs = args.puertoWs();
        this.exigirAutenticacion = args.exigirAutenticacion();
    }

    private static ArgumentosValidados validarArgumentos(
            String direccion,
            int puertoHttp,
            int puertoWs,
            boolean exigirAutenticacion) {
        if (direccion == null || direccion.isBlank()) {
            throw new IllegalArgumentException("La dirección HTTP no puede estar vacía.");
        }
        if (!"127.0.0.1".equals(direccion)) {
            throw new IllegalArgumentException("HTTP solo admite 127.0.0.1.");
        }
        if (puertoHttp < 0 || puertoHttp > PUERTO_MAXIMO) {
            throw new IllegalArgumentException("El puerto HTTP debe estar entre 0 y 65535.");
        }
        if (puertoWs < 1 || puertoWs > PUERTO_MAXIMO) {
            throw new IllegalArgumentException("El puerto WebSocket debe estar entre 1 y 65535.");
        }
        return new ArgumentosValidados(direccion.trim(), puertoHttp, puertoWs, exigirAutenticacion);
    }

    /**
     * Enlaza el socket HTTP y comienza a atender peticiones entrantes.
     *
     * @throws IOException si el puerto está ocupado o no puede abrirse
     */
    public synchronized void iniciar() throws IOException {
        if (servidor != null) {
            return;
        }
        HttpServer nuevoServidor = HttpServer.create(
                new InetSocketAddress(direccion, puertoConfigurado), 0);
        ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
        nuevoServidor.setExecutor(pool);
        nuevoServidor.createContext("/api/health", this::atenderEstadoJson);
        nuevoServidor.createContext("/api/config", this::atenderEstadoJson);
        nuevoServidor.createContext("/", this::atenderRecursoEstatico);
        nuevoServidor.start();
        this.servidor = nuevoServidor;
        this.ejecutor = pool;
    }

    /**
     * Detiene el servidor HTTP y libera su ejecutor de hilos virtuales.
     */
    public synchronized void detener() {
        if (servidor != null) {
            servidor.stop(0);
            servidor = null;
        }
        if (ejecutor != null) {
            ejecutor.close();
            ejecutor = null;
        }
    }

    /**
     * Obtiene el puerto TCP efectivo en el que escucha el servidor HTTP.
     *
     * @return puerto de escucha actual
     */
    public synchronized int obtenerPuertoEscucha() {
        if (servidor != null) {
            return servidor.getAddress().getPort();
        }
        return puertoConfigurado;
    }

    private void atenderEstadoJson(HttpExchange intercambio) throws IOException {
        try (intercambio) {
            String metodo = intercambio.getRequestMethod();
            if (!"GET".equalsIgnoreCase(metodo) && !"HEAD".equalsIgnoreCase(metodo)) {
                intercambio.getResponseHeaders().set("Allow", "GET, HEAD");
                enviarRespuestaSimple(intercambio, 405, "text/plain; charset=utf-8",
                        "Method Not Allowed", metodo);
                return;
            }
            String json = "{\"status\":\"UP\",\"wsPort\":" + puertoWs
                    + ",\"authRequired\":" + exigirAutenticacion + "}";
            intercambio.getResponseHeaders().set("Cache-Control", "no-store");
            enviarRespuestaSimple(
                    intercambio,
                    200,
                    "application/json; charset=utf-8",
                    json,
                    metodo);
        }
    }

    private void atenderRecursoEstatico(HttpExchange intercambio) throws IOException {
        try (intercambio) {
            String metodo = intercambio.getRequestMethod();
            if (!"GET".equalsIgnoreCase(metodo) && !"HEAD".equalsIgnoreCase(metodo)) {
                intercambio.getResponseHeaders().set("Allow", "GET, HEAD");
                enviarRespuestaSimple(intercambio, 405, "text/plain; charset=utf-8",
                        "Method Not Allowed", metodo);
                return;
            }

            String rutaCruda = intercambio.getRequestURI().getRawPath();
            String rutaDecodificada = intercambio.getRequestURI().getPath();
            String rutaNormalizada = normalizarRutaSegura(rutaCruda, rutaDecodificada);
            if (rutaNormalizada == null) {
                enviarRespuestaSimple(intercambio, 400, "text/plain; charset=utf-8",
                        "Ruta inválida.", metodo);
                return;
            }

            String rutaRecurso = PREFIJO_CLASSPATH + rutaNormalizada;
            URL urlRecurso = ServidorHttpEstatico.class.getResource(rutaRecurso);
            if (urlRecurso == null || esDirectorioLocal(urlRecurso)) {
                enviarRespuestaSimple(intercambio, 404, "text/plain; charset=utf-8",
                        "Recurso no encontrado.", metodo);
                return;
            }

            byte[] contenido;
            try (InputStream flujo = urlRecurso.openStream()) {
                contenido = flujo.readAllBytes();
            }

            intercambio.getResponseHeaders().set("Content-Type", detectarContentType(rutaNormalizada));
            intercambio.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            intercambio.getResponseHeaders().set("Content-Security-Policy",
                    "default-src 'self'; connect-src 'self' ws://127.0.0.1:" + puertoWs
                    + "; img-src 'self'; style-src 'self'; script-src 'self'; frame-ancestors 'none'; base-uri 'none'");
            intercambio.getResponseHeaders().set("Referrer-Policy", "no-referrer");
            if ("HEAD".equalsIgnoreCase(metodo)) {
                intercambio.sendResponseHeaders(200, -1);
                return;
            }
            intercambio.sendResponseHeaders(200, contenido.length);
            try (OutputStream salida = intercambio.getResponseBody()) {
                salida.write(contenido);
            }
        }
    }

    private String normalizarRutaSegura(String rutaCruda, String rutaDecodificada) {
        if (rutaCruda == null || rutaDecodificada == null) {
            return null;
        }
        String crudaMinusculas = rutaCruda.toLowerCase(Locale.ROOT);
        if (crudaMinusculas.contains("..")
                || crudaMinusculas.contains("%2e")
                || crudaMinusculas.contains("%5c")
                || rutaDecodificada.contains("..")
                || rutaDecodificada.contains("\\")
                || rutaDecodificada.indexOf('\0') >= 0) {
            return null;
        }

        String objetivo = ("/".equals(rutaDecodificada) || rutaDecodificada.isEmpty())
                ? "/index.html"
                : rutaDecodificada;
        if (!objetivo.startsWith("/")) {
            return null;
        }

        String[] segmentos = objetivo.split("/");
        StringBuilder limpia = new StringBuilder();
        for (String segmento : segmentos) {
            if (segmento.isEmpty()) {
                continue;
            }
            if (".".equals(segmento) || "..".equals(segmento) || segmento.contains(":")) {
                return null;
            }
            limpia.append('/').append(segmento);
        }
        String resultado = limpia.length() == 0 ? "/index.html" : limpia.toString();
        return resultado.contains("..") ? null : resultado;
    }

    private boolean esDirectorioLocal(URL urlRecurso) {
        if (!"file".equalsIgnoreCase(urlRecurso.getProtocol())) {
            return false;
        }
        try {
            return Files.isDirectory(Path.of(urlRecurso.toURI()));
        } catch (URISyntaxException e) {
            return true;
        }
    }

    private String detectarContentType(String ruta) {
        String minusculas = ruta.toLowerCase(Locale.ROOT);
        if (minusculas.endsWith(".html")) {
            return "text/html; charset=utf-8";
        }
        if (minusculas.endsWith(".css")) {
            return "text/css; charset=utf-8";
        }
        if (minusculas.endsWith(".js") || minusculas.endsWith(".mjs")) {
            return "application/javascript; charset=utf-8";
        }
        if (minusculas.endsWith(".json")) {
            return "application/json; charset=utf-8";
        }
        if (minusculas.endsWith(".svg")) {
            return "image/svg+xml";
        }
        if (minusculas.endsWith(".png")) {
            return "image/png";
        }
        if (minusculas.endsWith(".ico")) {
            return "image/x-icon";
        }
        if (minusculas.endsWith(".woff2")) {
            return "font/woff2";
        }
        return "application/octet-stream";
    }

    private void enviarRespuestaSimple(
            HttpExchange intercambio,
            int codigoEstado,
            String contentType,
            String texto,
            String metodo) throws IOException {
        byte[] bytes = texto.getBytes(StandardCharsets.UTF_8);
        intercambio.getResponseHeaders().set("Content-Type", contentType);
        intercambio.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        if ("HEAD".equalsIgnoreCase(metodo)) {
            intercambio.sendResponseHeaders(codigoEstado, -1);
            return;
        }
        intercambio.sendResponseHeaders(codigoEstado, bytes.length);
        try (OutputStream salida = intercambio.getResponseBody()) {
            salida.write(bytes);
        }
    }
}
