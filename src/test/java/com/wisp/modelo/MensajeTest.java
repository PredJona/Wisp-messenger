package com.wisp.modelo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MensajeTest {

    private Usuario remitente;
    private Usuario destinatario;

    @BeforeEach
    void prepararUsuarios() {
        remitente = new Usuario(1, "Adriana");
        destinatario = new Usuario(2, "Angela");
    }

    @Test
    void validaContenidoCorrectoYGeneraResumenDeTexto() {
        Mensaje mensaje = new Mensaje(1, remitente, destinatario, "Hola Angela", "2026-12-03 18:00:00");

        assertTrue(mensaje.validarContenido());
        assertEquals("TEXTO", mensaje.obtenerTipo());
        assertEquals(Mensaje.ESTADO_PENDIENTE, mensaje.obtenerEstadoEnvio());
        assertTrue(mensaje.obtenerResumen().contains("Adriana -> Angela: Hola Angela"));
    }

    @Test
    void asignaFechaAutomaticaSiNoSeProporciona() {
        Mensaje mensaje = new Mensaje(2, remitente, destinatario, "Mensaje con fecha", "");

        assertNotNull(mensaje.obtenerFechaHora());
        assertFalse(mensaje.obtenerFechaHora().isBlank());
    }

    @Test
    void detectarContenidoInvalidoCuandoEstaVacioOExcedeLimite() {
        Mensaje vacio = new Mensaje(3, remitente, destinatario, "   ", "2026-12-03 18:00:00");
        Mensaje nulo = new Mensaje(4, remitente, destinatario, null, "2026-12-03 18:00:00");
        String muyLargo = "x".repeat(Mensaje.LONGITUD_MAXIMA_CONTENIDO + 1);
        Mensaje excedido = new Mensaje(5, remitente, destinatario, muyLargo, "2026-12-03 18:00:00");

        assertFalse(vacio.validarContenido());
        assertFalse(nulo.validarContenido());
        assertFalse(excedido.validarContenido());
    }

    @Test
    void rechazaConstruccionConDatosEstructuralesInvalidos() {
        assertThrows(IllegalArgumentException.class,
                () -> new Mensaje(0, remitente, destinatario, "Hola", "2026-12-03"));
        assertThrows(IllegalArgumentException.class,
                () -> new Mensaje(1, null, destinatario, "Hola", "2026-12-03"));
        assertThrows(IllegalArgumentException.class,
                () -> new Mensaje(1, remitente, null, "Hola", "2026-12-03"));
        assertThrows(IllegalArgumentException.class,
                () -> new Mensaje(1, remitente, remitente, "Hola", "2026-12-03"));
    }

    @Test
    void cambiaEstadoEnvioYRechazaEstadosNoPermitidos() {
        Mensaje mensaje = new Mensaje(6, remitente, destinatario, "Prueba", "2026-12-03 18:05:00");

        mensaje.cambiarEstadoEnvio("Enviado");
        assertEquals(Mensaje.ESTADO_ENVIADO, mensaje.obtenerEstadoEnvio());

        mensaje.cambiarEstadoEnvio("entregado");
        assertEquals(Mensaje.ESTADO_ENTREGADO, mensaje.obtenerEstadoEnvio());

        assertThrows(IllegalArgumentException.class, () -> mensaje.cambiarEstadoEnvio("Desconocido"));
    }

    @Test
    void mensajeArchivoHeredaDeMensajeYValidaArchivoAdjunto() {
        ArchivoAdjunto archivoValido = new ArchivoAdjunto(
                "foto.png", "image/png", 2048, remitente, destinatario);
        Mensaje mensajePolimorfico = new MensajeArchivo(
                7, remitente, destinatario, "Te paso la captura", "2026-12-03 18:10:00", archivoValido);

        assertEquals("ARCHIVO", mensajePolimorfico.obtenerTipo());
        assertTrue(mensajePolimorfico.validarContenido());
        assertTrue(mensajePolimorfico.obtenerResumen().contains("[ARCHIVO: foto.png"));
        assertTrue(mensajePolimorfico.obtenerResumen().contains("Te paso la captura"));
    }

    @Test
    void mensajeArchivoPermiteDescripcionVaciaSiArchivoEsValidoYRechazaArchivoInvalido() {
        ArchivoAdjunto archivoValido = new ArchivoAdjunto(
                "doc.pdf", "application/pdf", 1024, remitente, destinatario);
        MensajeArchivo sinDescripcion = new MensajeArchivo(
                8, remitente, destinatario, "", "2026-12-03 18:11:00", archivoValido);
        assertTrue(sinDescripcion.validarContenido());

        ArchivoAdjunto demasiadoGrande = new ArchivoAdjunto(
                "video.mp4", "video/mp4", ArchivoAdjunto.TAMANIO_MAXIMO_BYTES + 1, remitente, destinatario);
        MensajeArchivo conArchivoInvalido = new MensajeArchivo(
                9, remitente, destinatario, "Video pesado", "2026-12-03 18:12:00", demasiadoGrande);
        assertFalse(conArchivoInvalido.validarContenido());
    }

    @Test
    void archivoAdjuntoActualizaProgresoHastaCompletarse() {
        ArchivoAdjunto archivo = new ArchivoAdjunto(
                "guia.pdf", "application/pdf", 4096, remitente, destinatario);

        assertTrue(archivo.validarArchivo());
        assertFalse(archivo.estaCompleto());

        archivo.actualizarProgreso();
        assertEquals(25.0, archivo.obtenerProgresoPorcentaje());
        assertEquals(ArchivoAdjunto.ESTADO_EN_PROGRESO, archivo.obtenerEstadoTransferencia());

        archivo.actualizarProgreso(100.0);
        assertTrue(archivo.estaCompleto());
        assertEquals(ArchivoAdjunto.ESTADO_COMPLETADO, archivo.obtenerEstadoTransferencia());
    }

    @Test
    void archivoAdjuntoValidaLimitesDeTamanioEnteroEnBytes() {
        ArchivoAdjunto ceroBytes = new ArchivoAdjunto("vacio.txt", "text/plain", 0L, remitente, destinatario);
        ArchivoAdjunto negativo = new ArchivoAdjunto("neg.txt", "text/plain", -1L, remitente, destinatario);
        ArchivoAdjunto minimoValido = new ArchivoAdjunto("min.txt", "text/plain", 1L, remitente, destinatario);
        ArchivoAdjunto maximoValido = new ArchivoAdjunto(
                "max.bin", "application/octet-stream", ArchivoAdjunto.TAMANIO_MAXIMO_BYTES, remitente, destinatario);
        ArchivoAdjunto excedido = new ArchivoAdjunto(
                "grande.bin", "application/octet-stream", ArchivoAdjunto.TAMANIO_MAXIMO_BYTES + 1L, remitente, destinatario);

        assertFalse(ceroBytes.validarArchivo());
        assertFalse(negativo.validarArchivo());
        assertTrue(minimoValido.validarArchivo());
        assertTrue(maximoValido.validarArchivo());
        assertFalse(excedido.validarArchivo());
        assertEquals(1L, minimoValido.obtenerTamanioBytes());
        assertEquals(ArchivoAdjunto.TAMANIO_MAXIMO_BYTES, maximoValido.obtenerTamanioBytes());
    }

    @Test
    void archivoAdjuntoRechazaProgresoNoFinitoOFueraDeRangoSinAlterarEstado() {
        ArchivoAdjunto archivo = new ArchivoAdjunto(
                "guia.pdf", "application/pdf", 4096L, remitente, destinatario);
        archivo.actualizarProgreso(40.0);

        assertThrows(IllegalArgumentException.class, () -> archivo.actualizarProgreso(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> archivo.actualizarProgreso(Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> archivo.actualizarProgreso(Double.NEGATIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> archivo.actualizarProgreso(-0.1));
        assertThrows(IllegalArgumentException.class, () -> archivo.actualizarProgreso(100.1));

        assertEquals(40.0, archivo.obtenerProgresoPorcentaje());
        assertEquals(ArchivoAdjunto.ESTADO_EN_PROGRESO, archivo.obtenerEstadoTransferencia());
    }

    @Test
    void archivoAdjuntoControlaTransicionesDeEstadoYProhibeRetrocesoOModificarCompletado() {
        ArchivoAdjunto archivo = new ArchivoAdjunto(
                "guia.pdf", "application/pdf", 4096L, remitente, destinatario);

        archivo.actualizarProgreso(0.0);
        assertEquals(ArchivoAdjunto.ESTADO_PENDIENTE, archivo.obtenerEstadoTransferencia());

        archivo.actualizarProgreso(50.0);
        assertEquals(ArchivoAdjunto.ESTADO_EN_PROGRESO, archivo.obtenerEstadoTransferencia());

        assertThrows(IllegalStateException.class, () -> archivo.actualizarProgreso(25.0));
        assertThrows(IllegalStateException.class, () -> archivo.actualizarProgreso(0.0));
        assertEquals(50.0, archivo.obtenerProgresoPorcentaje());

        archivo.actualizarProgreso(100.0);
        assertTrue(archivo.estaCompleto());
        assertEquals(ArchivoAdjunto.ESTADO_COMPLETADO, archivo.obtenerEstadoTransferencia());

        assertThrows(IllegalStateException.class, () -> archivo.actualizarProgreso());
        assertThrows(IllegalStateException.class, () -> archivo.actualizarProgreso(100.0));
        assertThrows(IllegalStateException.class, () -> archivo.actualizarProgreso(50.0));

        ArchivoAdjunto invalido = new ArchivoAdjunto("", "application/pdf", 0L, remitente, destinatario);
        assertThrows(IllegalStateException.class, () -> invalido.actualizarProgreso(10.0));
        assertEquals(ArchivoAdjunto.ESTADO_ERROR, invalido.obtenerEstadoTransferencia());
    }

    @Test
    void mensajeSistemaHeredaDeMensajeYFormateaAvisoPropio() {
        Mensaje aviso = new MensajeSistema(
                10, destinatario, "Adriana se ha conectado", "2026-12-03 18:15:00");

        assertEquals("SISTEMA", aviso.obtenerTipo());
        assertNull(aviso.obtenerRemitente());
        assertTrue(aviso.validarContenido());
        assertTrue(aviso.obtenerResumen().contains("[SISTEMA]"));
        assertTrue(aviso.obtenerResumen().contains("Adriana se ha conectado"));
    }
}
