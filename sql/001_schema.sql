SET XACT_ABORT ON;
SET ANSI_NULLS ON;
SET ANSI_PADDING ON;
SET ANSI_WARNINGS ON;
SET ARITHABORT ON;
SET CONCAT_NULL_YIELDS_NULL ON;
SET QUOTED_IDENTIFIER ON;
SET NUMERIC_ROUNDABORT OFF;

CREATE TABLE dbo.Rol (
    id_rol int IDENTITY PRIMARY KEY,
    nombre nvarchar(40) NOT NULL UNIQUE,
    descripcion nvarchar(150) NOT NULL
);

CREATE TABLE dbo.Usuario (
    id_usuario int IDENTITY PRIMARY KEY,
    id_rol int NOT NULL REFERENCES dbo.Rol(id_rol),
    usuario nvarchar(50) NOT NULL UNIQUE,
    clave_hash nvarchar(255) NOT NULL,
    estado varchar(15) NOT NULL CHECK (estado IN ('ACTIVO','INACTIVO','BLOQUEADO'))
);

CREATE TABLE dbo.LogActividad (
    id_log bigint IDENTITY PRIMARY KEY,
    id_usuario int NOT NULL REFERENCES dbo.Usuario(id_usuario),
    accion nvarchar(120) NOT NULL,
    fecha datetime2 NOT NULL DEFAULT SYSUTCDATETIME()
);

CREATE TABLE dbo.Pasajero (
    id_pasajero int IDENTITY PRIMARY KEY,
    documento nvarchar(20) NOT NULL UNIQUE,
    nombres nvarchar(80) NOT NULL,
    apellidos nvarchar(80) NOT NULL,
    telefono nvarchar(20) NOT NULL,
    correo nvarchar(120) NULL
);

CREATE TABLE dbo.Ruta (
    id_ruta int IDENTITY PRIMARY KEY,
    origen nvarchar(80) NOT NULL,
    destino nvarchar(80) NOT NULL,
    estado varchar(15) NOT NULL CHECK (estado IN ('ACTIVA','INACTIVA')),
    CONSTRAINT UQ_Ruta_Trayecto UNIQUE (origen, destino),
    CONSTRAINT CK_Ruta_Trayecto CHECK (origen <> destino)
);

CREATE TABLE dbo.Vehiculo (
    id_vehiculo int IDENTITY PRIMARY KEY,
    placa nvarchar(12) NOT NULL UNIQUE,
    capacidad smallint NOT NULL CHECK (capacidad BETWEEN 1 AND 100),
    estado varchar(15) NOT NULL CHECK (estado IN ('ACTIVO','INACTIVO'))
);

CREATE TABLE dbo.Viaje (
    id_viaje int IDENTITY PRIMARY KEY,
    id_ruta int NOT NULL REFERENCES dbo.Ruta(id_ruta),
    id_vehiculo int NOT NULL REFERENCES dbo.Vehiculo(id_vehiculo),
    fecha_salida datetime2 NOT NULL,
    tarifa decimal(10,2) NOT NULL CHECK (tarifa > 0),
    estado varchar(15) NOT NULL CHECK (estado IN ('PROGRAMADO','CANCELADO','REALIZADO')),
    CONSTRAINT UQ_Viaje_Vehiculo UNIQUE (id_viaje, id_vehiculo),
    CONSTRAINT UQ_Viaje_Salida UNIQUE (id_vehiculo, fecha_salida)
);

CREATE TABLE dbo.Asiento (
    id_asiento int IDENTITY PRIMARY KEY,
    id_vehiculo int NOT NULL REFERENCES dbo.Vehiculo(id_vehiculo),
    numero smallint NOT NULL CHECK (numero > 0),
    CONSTRAINT UQ_Asiento_Vehiculo UNIQUE (id_asiento, id_vehiculo),
    CONSTRAINT UQ_Asiento_Numero UNIQUE (id_vehiculo, numero)
);

CREATE TABLE dbo.Reserva (
    id_reserva bigint IDENTITY PRIMARY KEY,
    id_pasajero int NOT NULL REFERENCES dbo.Pasajero(id_pasajero),
    id_viaje int NOT NULL,
    id_vehiculo int NOT NULL,
    id_asiento int NOT NULL,
    codigo nvarchar(24) NOT NULL UNIQUE,
    estado varchar(15) NOT NULL CHECK (estado IN ('TEMPORAL','CONFIRMADA','CANCELADA','VENCIDA')),
    vence_en datetime2 NOT NULL,
    tarifa_pactada decimal(10,2) NOT NULL CHECK (tarifa_pactada > 0),
    canal varchar(8) NOT NULL CHECK (canal IN ('WEB','AGENCIA')),
    fecha_registro datetime2 NOT NULL DEFAULT SYSUTCDATETIME(),
    CONSTRAINT FK_Reserva_Viaje FOREIGN KEY (id_viaje, id_vehiculo) REFERENCES dbo.Viaje(id_viaje, id_vehiculo),
    CONSTRAINT FK_Reserva_Asiento FOREIGN KEY (id_asiento, id_vehiculo) REFERENCES dbo.Asiento(id_asiento, id_vehiculo)
);

CREATE UNIQUE INDEX UX_Reserva_AsientoVigente ON dbo.Reserva(id_viaje, id_asiento)
    WHERE estado IN ('TEMPORAL','CONFIRMADA');

CREATE TABLE dbo.Pago (
    id_pago bigint IDENTITY PRIMARY KEY,
    id_reserva bigint NOT NULL REFERENCES dbo.Reserva(id_reserva),
    id_operacion uniqueidentifier NOT NULL UNIQUE,
    canal varchar(8) NOT NULL CHECK (canal IN ('WEB','AGENCIA')),
    referencia nvarchar(80) NULL,
    monto decimal(10,2) NOT NULL CHECK (monto > 0),
    medio nvarchar(30) NOT NULL,
    estado varchar(15) NOT NULL CHECK (estado IN ('PENDIENTE','APROBADO','RECHAZADO','EN_CONCILIACION')),
    fecha_registro datetime2 NOT NULL DEFAULT SYSUTCDATETIME(),
    fecha_pago datetime2 NULL,
    monto_resultado decimal(10,2) NULL CHECK (monto_resultado > 0)
);

CREATE UNIQUE INDEX UX_Pago_EnProcesoOAplicado ON dbo.Pago(id_reserva)
    WHERE estado IN ('PENDIENTE','APROBADO');
CREATE UNIQUE INDEX UX_Pago_Referencia ON dbo.Pago(canal, referencia) WHERE referencia IS NOT NULL;

CREATE TABLE dbo.Pasaje (
    id_pasaje bigint IDENTITY PRIMARY KEY,
    id_reserva bigint NOT NULL UNIQUE REFERENCES dbo.Reserva(id_reserva),
    codigo nvarchar(24) NOT NULL UNIQUE,
    fecha_emision datetime2 NOT NULL DEFAULT SYSUTCDATETIME()
);

CREATE INDEX IX_Viaje_Busqueda ON dbo.Viaje(id_ruta, fecha_salida) INCLUDE (id_vehiculo, tarifa, estado);
CREATE INDEX IX_Reserva_Vencimiento ON dbo.Reserva(estado, vence_en) INCLUDE (id_viaje, id_asiento);
CREATE INDEX IX_Reserva_Viaje ON dbo.Reserva(id_viaje, estado) INCLUDE (vence_en, id_asiento, fecha_registro);
CREATE INDEX IX_Pago_Reserva ON dbo.Pago(id_reserva, id_pago DESC) INCLUDE (estado,monto,canal,fecha_pago);
CREATE INDEX IX_Log_Fecha ON dbo.LogActividad(fecha DESC);
