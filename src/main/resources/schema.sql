-- Esquema de persistencia para Wisp Messenger (SQLite).
-- Las sesiones activas WebSocket se gestionan en memoria por conexión.

CREATE TABLE IF NOT EXISTS usuarios (
    id_usuario INTEGER PRIMARY KEY AUTOINCREMENT,
    nombre_usuario TEXT NOT NULL COLLATE NOCASE UNIQUE
        CHECK (length(trim(nombre_usuario)) BETWEEN 1 AND 50),
    password_hash TEXT NOT NULL DEFAULT '',
    fecha_registro TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
    ultimo_acceso TEXT
);

CREATE TABLE IF NOT EXISTS conversaciones (
    id_conversacion INTEGER PRIMARY KEY AUTOINCREMENT,
    usuario1_id INTEGER NOT NULL,
    usuario2_id INTEGER NOT NULL,
    fecha_creacion TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
    CHECK (usuario1_id < usuario2_id),
    UNIQUE (usuario1_id, usuario2_id),
    FOREIGN KEY (usuario1_id) REFERENCES usuarios(id_usuario) ON DELETE CASCADE,
    FOREIGN KEY (usuario2_id) REFERENCES usuarios(id_usuario) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS mensajes (
    id_mensaje INTEGER PRIMARY KEY AUTOINCREMENT,
    id_conversacion INTEGER NOT NULL,
    remitente_id INTEGER NOT NULL,
    destinatario_id INTEGER NOT NULL,
    contenido TEXT NOT NULL CHECK (length(trim(contenido)) BETWEEN 1 AND 1000),
    fecha_hora TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now')),
    estado_envio TEXT NOT NULL DEFAULT 'ENVIADO'
        CHECK (estado_envio IN ('PENDIENTE', 'ENVIADO', 'ENTREGADO', 'LEIDO', 'NO_ENTREGADO')),
    CHECK (remitente_id <> destinatario_id),
    FOREIGN KEY (id_conversacion) REFERENCES conversaciones(id_conversacion) ON DELETE CASCADE,
    FOREIGN KEY (remitente_id) REFERENCES usuarios(id_usuario) ON DELETE RESTRICT,
    FOREIGN KEY (destinatario_id) REFERENCES usuarios(id_usuario) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_conversaciones_usuario1 ON conversaciones(usuario1_id);
CREATE INDEX IF NOT EXISTS idx_conversaciones_usuario2 ON conversaciones(usuario2_id);
CREATE INDEX IF NOT EXISTS idx_mensajes_conversacion_fecha
    ON mensajes(id_conversacion, fecha_hora, id_mensaje);

-- Tablas aditivas: conservan intactas bases de datos anteriores.
CREATE TABLE IF NOT EXISTS solicitudes_envio (
    remitente_id INTEGER NOT NULL REFERENCES usuarios(id_usuario),
    solicitud_id TEXT NOT NULL CHECK (length(solicitud_id) BETWEEN 1 AND 128),
    id_mensaje INTEGER NOT NULL UNIQUE REFERENCES mensajes(id_mensaje) ON DELETE CASCADE,
    PRIMARY KEY (remitente_id, solicitud_id)
);

CREATE TABLE IF NOT EXISTS sesiones (
    token_hash TEXT PRIMARY KEY,
    id_usuario INTEGER NOT NULL REFERENCES usuarios(id_usuario) ON DELETE CASCADE,
    expira_en INTEGER NOT NULL
);
