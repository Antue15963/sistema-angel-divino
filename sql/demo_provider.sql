IF OBJECT_ID(N'dbo.DemoOperacionProveedor', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.DemoOperacionProveedor (
        operacion uniqueidentifier PRIMARY KEY,
        reserva nvarchar(24) NOT NULL,
        monto decimal(10,2) NOT NULL,
        vence_en datetime2 NOT NULL,
        estado varchar(15) NOT NULL CHECK (estado IN ('PENDIENTE','APROBADO','RECHAZADO')),
        referencia nvarchar(80) NOT NULL UNIQUE,
        notificar_desde datetime2 NULL,
        fecha_pago datetime2 NULL,
        notificado bit NOT NULL DEFAULT 0
    );
END;
