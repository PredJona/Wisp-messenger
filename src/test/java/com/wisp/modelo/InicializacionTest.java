package com.wisp.modelo;

import com.wisp.red.ServidorMensajeria;
import com.wisp.repositorio.ConexionBD;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class InicializacionTest {
    @TempDir
    Path temp;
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
    @ValueSource(longs = {0L, 4096L})
    void adjuntoConservaSusMetadatosYParticipantes(long tamanio) throws ReflectiveOperationException {
        ArchivoAdjunto adjunto = new ArchivoAdjunto("envío.txt", "text/plain", tamanio, emisor, receptor);

        assertEquals("envío.txt", campo(adjunto, "nombreArchivo"));
        assertEquals("text/plain", campo(adjunto, "tipoArchivo"));
        assertEquals(tamanio, campo(adjunto, "tamanioBytes"));
        assertSame(emisor, campo(adjunto, "remitente"));
        assertSame(receptor, campo(adjunto, "destinatario"));
    }

    @Test
    void servidorGuardaLaDireccionYElPuertoConfigurados() throws Exception {
        ServidorMensajeria servidor = new ServidorMensajeria(9000,
                new ConexionBD(temp.resolve("servidor.db")), "http://127.0.0.1:8000");
        assertEquals("127.0.0.1", servidor.getAddress().getHostString());
        assertEquals(9000, servidor.getAddress().getPort());
    }
}
