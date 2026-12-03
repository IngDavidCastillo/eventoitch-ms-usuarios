-- =====================================================================
-- EventoITCH · ms-usuarios · base de datos db_usuarios (MySQL 8)
-- Perfiles de todas las personas del sistema (datos personales y estado).
-- Borrado logico: estado 1 = ACTIVO, 0 = INACTIVO (nunca se borra la fila).
-- Las demas bases (db_autenticacion, db_agenda) guardan usuario_id como
-- referencia LOGICA a usuarios.id: no hay llave foranea entre bases porque
-- cada microservicio tiene su propia base de datos.
-- =====================================================================

CREATE DATABASE IF NOT EXISTS db_usuarios
  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE db_usuarios;

CREATE TABLE IF NOT EXISTS usuarios (
    id                    BIGINT        NOT NULL AUTO_INCREMENT,
    nombre                VARCHAR(80)   NOT NULL,
    apellidos             VARCHAR(120)  NOT NULL,
    email                 VARCHAR(120)  NOT NULL,
    telefono              VARCHAR(15)   NULL,
    tipo_usuario          ENUM('ADMINISTRADOR','DOCENTE','ESTUDIANTE','INVITADO','ORGANIZADOR') NOT NULL,
    numero_control        VARCHAR(20)   NULL,      -- solo ESTUDIANTE
    rfc                   VARCHAR(13)   NULL,      -- DOCENTE, ORGANIZADOR, ADMINISTRADOR
    fotografia_url        VARCHAR(500)  NULL,
    estado                TINYINT       NOT NULL DEFAULT 1,  -- 1 ACTIVO, 0 INACTIVO
    super_administrador   BIT(1)        NOT NULL DEFAULT 0,
    email_verificado      BIT(1)        NOT NULL DEFAULT 1,
    verificacion_hash     VARCHAR(100)  NULL,      -- codigo de 6 digitos cifrado (BCrypt)
    verificacion_expira   DATETIME(6)   NULL,
    verificacion_enviada  DATETIME(6)   NULL,
    verificacion_intentos INT           NOT NULL DEFAULT 0,
    fecha_creacion        DATETIME(6)   NOT NULL,
    fecha_actualizacion   DATETIME(6)   NULL,
    CONSTRAINT pk_usuarios PRIMARY KEY (id),
    CONSTRAINT uk_usuarios_email UNIQUE (email),
    CONSTRAINT uk_usuarios_numero_control UNIQUE (numero_control),
    CONSTRAINT uk_usuarios_rfc UNIQUE (rfc)
) ENGINE=InnoDB;
