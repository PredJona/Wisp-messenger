package com.wisp.repositorio;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Utilidades criptográficas para derivación PBKDF2-HMAC-SHA256 y tokens de sesión.
 */
public final class SeguridadCredenciales {

    public static final String ESQUEMA = "pbkdf2_sha256";
    public static final int ITERACIONES = 600_000;
    private static final int ITERACIONES_MINIMAS = 10_000;
    private static final int ITERACIONES_MAXIMAS = 5_000_000;
    private static final int LONGITUD_SALT_BYTES = 16;
    private static final int LONGITUD_HASH_BITS = 256;
    private static final int LONGITUD_TOKEN_BYTES = 32;
    private static final String ALGORITMO_PBKDF2 = "PBKDF2WithHmacSHA256";
    private static final SecureRandom RANDOM = new SecureRandom();

    private SeguridadCredenciales() {
    }

    /**
     * Genera un hash con formato {@code pbkdf2_sha256$600000$<saltB64Url>$<hashB64Url>}.
     *
     * @param clave caracteres de la clave de acceso (no vacía)
     * @return representación serializada del hash PBKDF2
     */
    public static String generarHash(char[] clave) {
        if (clave == null || clave.length == 0) {
            throw new IllegalArgumentException("La clave de acceso no puede estar vacía.");
        }
        byte[] salt = new byte[LONGITUD_SALT_BYTES];
        RANDOM.nextBytes(salt);
        byte[] derivado = derivarClave(clave, salt, ITERACIONES, LONGITUD_HASH_BITS);

        Base64.Encoder codificador = Base64.getUrlEncoder().withoutPadding();
        return ESQUEMA
                + "$" + ITERACIONES
                + "$" + codificador.encodeToString(salt)
                + "$" + codificador.encodeToString(derivado);
    }

    /**
     * Verifica una clave frente a un hash almacenado en tiempo constante.
     *
     * @param clave clave suministrada
     * @param hashAlmacenado valor almacenado en la columna password_hash
     * @return true si coincide exactamente
     */
    public static boolean verificar(char[] clave, String hashAlmacenado) {
        if (clave == null || clave.length == 0 || !tieneHashConfigurado(hashAlmacenado)) {
            return false;
        }
        String[] partes = hashAlmacenado.split("\\$", -1);
        if (partes.length != 4 || !ESQUEMA.equals(partes[0])) {
            return false;
        }

        int iteraciones;
        byte[] salt;
        byte[] esperado;
        try {
            iteraciones = Integer.parseInt(partes[1]);
            if (iteraciones < ITERACIONES_MINIMAS || iteraciones > ITERACIONES_MAXIMAS) {
                return false;
            }
            Base64.Decoder decodificador = Base64.getUrlDecoder();
            salt = decodificador.decode(partes[2]);
            esperado = decodificador.decode(partes[3]);
        } catch (IllegalArgumentException e) {
            return false;
        }

        if (salt.length == 0 || esperado.length == 0) {
            return false;
        }

        byte[] calculado = derivarClave(clave, salt, iteraciones, esperado.length * Byte.SIZE);
        return MessageDigest.isEqual(esperado, calculado);
    }

    /**
     * Indica si una cadena representa un hash PBKDF2 configurado.
     *
     * @param hashAlmacenado valor de password_hash
     * @return true si tiene un hash válido configurado
     */
    public static boolean tieneHashConfigurado(String hashAlmacenado) {
        return hashAlmacenado != null
                && !hashAlmacenado.isBlank()
                && hashAlmacenado.startsWith(ESQUEMA + "$");
    }

    /**
     * Genera un token aleatorio criptográficamente seguro de 32 bytes en Base64 URL-safe sin padding.
     *
     * @return token de sesión opaco
     */
    public static String generarTokenSesion() {
        byte[] bytes = new byte[LONGITUD_TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] derivarClave(char[] clave, byte[] salt, int iteraciones, int longitudBits) {
        PBEKeySpec especificacion = new PBEKeySpec(clave, salt, iteraciones, longitudBits);
        try {
            SecretKeyFactory factoria = SecretKeyFactory.getInstance(ALGORITMO_PBKDF2);
            return factoria.generateSecret(especificacion).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("PBKDF2WithHmacSHA256 no está disponible en el entorno.", e);
        } finally {
            especificacion.clearPassword();
        }
    }
}
