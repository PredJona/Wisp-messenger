package com.wisp.repositorio;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

/** Persiste únicamente la huella SHA-256 del token aleatorio, nunca el token portador. */
public final class SesionDAO {
    public String crear(int usuario) throws SQLException {
        String token = SeguridadCredenciales.generarTokenSesion();
        try (var c = ConexionBD.obtenerConexion()) {
            try (var limpiar = c.prepareStatement("DELETE FROM sesiones WHERE expira_en <= ?")) {
                limpiar.setLong(1, Instant.now().getEpochSecond());
                limpiar.executeUpdate();
            }
            try (var s = c.prepareStatement("INSERT INTO sesiones VALUES (?, ?, ?)")) {
                s.setString(1, huella(token));
                s.setInt(2, usuario);
                s.setLong(3, Instant.now().plusSeconds(43200).getEpochSecond());
                s.executeUpdate();
            }
        }
        return token;
    }

    public Optional<Integer> buscar(String token) throws SQLException {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) {
            return Optional.empty();
        }
        try (var c = ConexionBD.obtenerConexion();
                var s = c.prepareStatement("SELECT id_usuario FROM sesiones WHERE token_hash = ? AND expira_en > ?")) {
            s.setString(1, huella(token));
            s.setLong(2, Instant.now().getEpochSecond());
            try (var r = s.executeQuery()) {
                return r.next() ? Optional.of(r.getInt(1)) : Optional.empty();
            }
        }
    }

    public void eliminar(String token) throws SQLException {
        try (var c = ConexionBD.obtenerConexion();
                var s = c.prepareStatement("DELETE FROM sesiones WHERE token_hash = ?")) {
            s.setString(1, huella(token));
            s.executeUpdate();
        }
    }

    private static String huella(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
