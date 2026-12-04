package com.wisp.repositorio;

import com.wisp.modelo.Mensaje;
import com.wisp.modelo.Usuario;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PersistenciaTest {
    @TempDir
    Path temp;

    @Test
    void rechazaLaRaizDelSistemaComoArchivoDeBaseDeDatos() {
        assertThrows(IOException.class, () -> new ConexionBD(temp.toAbsolutePath().getRoot()));
    }

    @Test
    void persisteUsuariosConversacionesYUnicodeEnConexionesIndependientes() throws Exception {
        Path ruta = temp.resolve("data").resolve("test.db");
        ConexionBD bd = new ConexionBD(ruta);
        DatabaseInitializer.inicializar(bd);
        DatabaseInitializer.inicializar(bd);
        UsuarioDAO usuarios = new UsuarioDAO(bd);
        var a = usuarios.registrar("Usuario A");
        var b = usuarios.registrar("Usuario B");
        assertEquals(2, usuarios.listarTodos().size());
        assertEquals(a.idUsuario(), usuarios.buscarPorNombre("usuario a").orElseThrow().idUsuario());
        assertEquals(a, usuarios.buscarPorId(a.idUsuario()).orElseThrow());
        assertTrue(usuarios.buscarPorId(999).isEmpty());
        assertTrue(usuarios.actualizarUltimoAcceso(a.idUsuario()));
        assertFalse(usuarios.actualizarUltimoAcceso(999));
        assertThrows(SQLException.class, () -> usuarios.registrar("usuario a"));
        assertThrows(IllegalArgumentException.class, () -> usuarios.registrar(" "));
        ConversacionDAO conversaciones = new ConversacionDAO(bd);
        assertTrue(conversaciones.buscarEntre(a.idUsuario(), b.idUsuario()).isEmpty());
        var conversacion = conversaciones.obtenerOCrear(a.idUsuario(), b.idUsuario());
        assertEquals(conversacion, conversaciones.obtenerOCrear(b.idUsuario(), a.idUsuario()));
        assertEquals(1, conversaciones.listarDeUsuario(a.idUsuario()).size());
        assertThrows(IllegalArgumentException.class, () -> conversaciones.obtenerOCrear(a.idUsuario(), a.idUsuario()));
        assertThrows(SQLException.class, () -> conversaciones.obtenerOCrear(a.idUsuario(), 999));
        MensajeDAO mensajes = new MensajeDAO(bd);
        Usuario emisor = new Usuario(a.idUsuario(), a.nombreUsuario());
        Usuario receptor = new Usuario(b.idUsuario(), b.nombreUsuario());
        var guardado = mensajes.guardar(conversacion.idConversacion(),
                new Mensaje(1, emisor, receptor, "Hola Panamá 🌿 | WISP", null));
        assertEquals("ENVIADO", guardado.estadoEnvio());
        assertThrows(IllegalArgumentException.class, () -> mensajes.guardar(conversacion.idConversacion(),
                new Mensaje(2, emisor, receptor, " ", null)));
        assertThrows(IllegalArgumentException.class, () -> mensajes.guardar(999,
                new Mensaje(3, emisor, receptor, "No autorizado", null)));
        ConexionBD reabierta = new ConexionBD(ruta);
        assertEquals(java.util.List.of(guardado),
                new MensajeDAO(reabierta).listarPorConversacion(conversacion.idConversacion()));
    }
}
