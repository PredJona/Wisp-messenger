package com.wisp.modelo;

import com.wisp.red.ServidorMensajeria;
import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class InicializacionTest {
    private final Usuario emisor = new Usuario(1, "Ana");
    private final Usuario receptor = new Usuario(2, "José");

    // Los observadores públicos aún son TODO. Leer el campo permite probar el
    // constructor sin añadir accesores de producción ni fijar los retornos provisionales.
    private static Object campo(Object objeto, String nombre) throws ReflectiveOperationException {
        Field campo = objeto.getClass().getDeclaredField(nombre);
        campo.setAccessible(true);
        return campo.get(objeto);
    }

    @Test
    void nuevoUsuarioConservaSuIdentidadYComienzaDesconectado() throws ReflectiveOperationException {
        assertEquals(2, campo(receptor, "idUsuario"));
        assertEquals("José", campo(receptor, "nombreUsuario"));
        assertEquals("Desconectado", campo(receptor, "estadoConexion"));
    }

    @Test
    void mensajeConservaElContenidoLaFechaYLaDireccionDelEnvio() throws ReflectiveOperationException {
        Mensaje mensaje = new Mensaje(17, emisor, receptor, "¡Hola!\n¿Qué tal?", "2026-05-10T10:30");

        assertEquals(17, campo(mensaje, "idMensaje"));
        assertSame(emisor, campo(mensaje, "remitente"));
        assertSame(receptor, campo(mensaje, "destinatario"));
        assertEquals("¡Hola!\n¿Qué tal?", campo(mensaje, "contenido"));
        assertEquals("2026-05-10T10:30", campo(mensaje, "fechaHora"));
    }

    @Test
    void conversacionNuevaTieneDosParticipantesYAunNoTieneUltimoMensaje() throws ReflectiveOperationException {
        Conversacion conversacion = new Conversacion(5, emisor, receptor);

        assertEquals(5, campo(conversacion, "idConversacion"));
        assertSame(emisor, campo(conversacion, "participanteUno"));
        assertSame(receptor, campo(conversacion, "participanteDos"));
        assertNull(campo(conversacion, "ultimoMensaje"));
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.0, 4096.0})
    void adjuntoConservaSusMetadatosYParticipantes(double tamanio) throws ReflectiveOperationException {
        ArchivoAdjunto adjunto = new ArchivoAdjunto("envío.txt", "text/plain", tamanio, emisor, receptor);

        assertEquals("envío.txt", campo(adjunto, "nombreArchivo"));
        assertEquals("text/plain", campo(adjunto, "tipoArchivo"));
        assertEquals(tamanio, campo(adjunto, "tamanioBytes"));
        assertSame(emisor, campo(adjunto, "remitente"));
        assertSame(receptor, campo(adjunto, "destinatario"));
    }

    @Test
    void servidorGuardaLaDireccionYElPuertoConfigurados() throws ReflectiveOperationException {
        ServidorMensajeria servidor = new ServidorMensajeria("localhost", 9000);

        assertEquals("localhost", campo(servidor, "direccionServidor"));
        assertEquals(9000, campo(servidor, "puerto"));
    }
}
