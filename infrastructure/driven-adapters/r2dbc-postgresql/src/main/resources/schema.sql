-- Esquema de envios-api. Idempotente: se ejecuta en cada arranque (spring.sql.init.mode=always).

CREATE TABLE IF NOT EXISTS envio (
    guia           VARCHAR(64) PRIMARY KEY,
    estado_actual  VARCHAR(32)  NOT NULL,
    actualizado_en TIMESTAMPTZ  NOT NULL,
    sello_crm      VARCHAR(128),
    bloqueado      BOOLEAN      NOT NULL DEFAULT FALSE
);

-- Un estado solo puede registrarse una vez por envio: evita duplicados aunque haya concurrencia o reenvios.
CREATE TABLE IF NOT EXISTS historial_estado (
    id         BIGSERIAL PRIMARY KEY,
    guia       VARCHAR(64) NOT NULL REFERENCES envio (guia),
    estado     VARCHAR(32) NOT NULL,
    fecha_hora TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_historial_guia_estado UNIQUE (guia, estado)
);

-- Outbox transaccional: se escribe en la misma transaccion que el estado. 'secuencia' fija el orden global.
CREATE TABLE IF NOT EXISTS outbox (
    secuencia  BIGSERIAL PRIMARY KEY,
    event_id   UUID        NOT NULL UNIQUE,
    guia       VARCHAR(64) NOT NULL,
    estado     VARCHAR(32) NOT NULL,
    fecha_hora TIMESTAMPTZ NOT NULL,
    publicado  BOOLEAN     NOT NULL DEFAULT FALSE,
    estado_crm VARCHAR(16) NOT NULL DEFAULT 'PENDIENTE',
    sello_crm  VARCHAR(128),
    detalle    VARCHAR(1000)
);

CREATE INDEX IF NOT EXISTS ix_outbox_no_publicados ON outbox (secuencia) WHERE publicado = FALSE;
CREATE INDEX IF NOT EXISTS ix_outbox_guia_estado_crm ON outbox (guia, estado_crm);
