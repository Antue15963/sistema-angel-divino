package angel.data;

import angel.service.Accounts;
import angel.service.Payments;
import angel.service.Reports;
import angel.service.Reservations;
import angel.service.Trips;

/** SQL Server queries used by the transactional services. */
public final class Sql {
    public static final class Accounts {
        public static final String USER_BY_NAME = """
                SELECT u.id_usuario, u.usuario, u.clave_hash, u.estado, r.nombre AS rol, r.descripcion
                FROM dbo.Usuario u JOIN dbo.Rol r ON r.id_rol=u.id_rol WHERE u.usuario=?
                """;
        public static final String USER_BY_ID = """
                SELECT u.id_usuario, u.usuario, u.clave_hash, u.estado, r.nombre AS rol, r.descripcion
                FROM dbo.Usuario u JOIN dbo.Rol r ON r.id_rol=u.id_rol WHERE u.id_usuario=?
                """;
        public static final String SESSION_USER = """
                SELECT u.id_usuario,u.usuario,u.estado,r.nombre AS rol,r.descripcion
                FROM dbo.SesionPersonal s JOIN dbo.Usuario u ON u.id_usuario=s.id_usuario
                JOIN dbo.Rol r ON r.id_rol=u.id_rol
                WHERE s.token_hash=? AND s.vence_en>SYSUTCDATETIME() AND u.estado='ACTIVO'
                """;
        public static final String PURGE_SESSIONS = "DELETE FROM dbo.SesionPersonal WHERE vence_en<=SYSUTCDATETIME()";
        public static final String OPEN_SESSION = """
                INSERT dbo.SesionPersonal(token_hash,id_usuario,vence_en)
                VALUES (?,?,DATEADD(minute,?,SYSUTCDATETIME()))
                """;
        public static final String CLOSE_SESSION = "DELETE dbo.SesionPersonal WHERE token_hash=?";
        public static final String CLOSE_USER_SESSIONS = "DELETE dbo.SesionPersonal WHERE id_usuario=?";
        public static final String LOG = "INSERT dbo.LogActividad(id_usuario, accion) VALUES (?,?)";
        public static final String ROLES = "SELECT id_rol,nombre,descripcion FROM dbo.Rol ORDER BY id_rol";
        public static final String USERS = """
                SELECT u.id_usuario,u.usuario,u.estado,r.nombre AS rol,r.id_rol,r.descripcion
                FROM dbo.Usuario u JOIN dbo.Rol r ON u.id_rol=r.id_rol
                WHERE CHARINDEX(?,u.usuario)>0 OR ?=''
                ORDER BY u.usuario OFFSET ? ROWS FETCH NEXT 21 ROWS ONLY
                """;
        public static final String ACTIVITY = """
                SELECT TOP(25) u.usuario,l.accion,l.fecha FROM dbo.LogActividad l
                JOIN dbo.Usuario u ON u.id_usuario=l.id_usuario ORDER BY l.id_log DESC
                """;
        public static final String UPDATE_USER = """
                UPDATE dbo.Usuario SET usuario=?,id_rol=?,estado=?%s
                OUTPUT inserted.id_usuario WHERE id_usuario=?
                """;
        public static final String INSERT_USER = "INSERT dbo.Usuario(usuario,id_rol,estado,clave_hash) OUTPUT inserted.id_usuario VALUES (?,?,?,?)";
    }

    public static final class Payments {
        public static final String BY_OPERATION = """
                SELECT p.id_pago,p.id_reserva,CONVERT(varchar(36),p.id_operacion) AS operacion,
                p.canal,p.referencia,p.monto,p.medio,p.estado,p.fecha_pago,p.monto_resultado,x.codigo FROM dbo.Pago p JOIN dbo.Reserva x ON x.id_reserva=p.id_reserva
                    WHERE p.id_operacion=CONVERT(uniqueidentifier,?)
                """;
        public static final String BY_REFERENCE = """
                SELECT p.id_pago,p.id_reserva,CONVERT(varchar(36),p.id_operacion) AS operacion,
                p.canal,p.referencia,p.monto,p.medio,p.estado,p.fecha_pago,p.monto_resultado,x.codigo FROM dbo.Pago p JOIN dbo.Reserva x ON x.id_reserva=p.id_reserva
                    WHERE p.canal=? AND p.referencia=?
                """;
        public static final String ACTIVE = """
                SELECT p.id_pago,p.id_reserva,CONVERT(varchar(36),p.id_operacion) AS operacion,
                p.canal,p.referencia,p.monto,p.medio,p.estado,p.fecha_pago,p.monto_resultado,x.codigo FROM dbo.Pago p JOIN dbo.Reserva x ON x.id_reserva=p.id_reserva
                    WHERE p.id_reserva=? AND p.estado IN ('PENDIENTE','APROBADO')
                """;
        public static final String NEEDS_RECONCILIATION = "SELECT TOP(1) id_pago FROM dbo.Pago WHERE id_reserva=? AND estado='EN_CONCILIACION'";
        public static final String OPEN_ATTEMPT = """
                INSERT dbo.Pago(id_reserva,id_operacion,canal,monto,medio,estado)
                VALUES (?,CONVERT(uniqueidentifier,?),?,?,?,'PENDIENTE')
                """;
        public static final String STORE_RESULT = "UPDATE dbo.Pago SET %s WHERE id_pago=?";
    }

    public static final class Reservations {
        public static final String LOCK = """
                SELECT id_reserva,codigo,estado,tarifa_pactada,vence_en,canal,
                    CASE WHEN vence_en>SYSUTCDATETIME() THEN 1 ELSE 0 END AS vigente
                FROM dbo.Reserva WITH (UPDLOCK,HOLDLOCK) WHERE codigo=?
                """;
        public static final String EXPIRE = """
                UPDATE dbo.Reserva SET estado='VENCIDA'
                WHERE estado='TEMPORAL' AND vence_en<=SYSUTCDATETIME()
                """;
        public static final String ACTIVE_SEAT = """
                SELECT id_reserva FROM dbo.Reserva WHERE id_viaje=? AND id_asiento=?
                AND estado IN ('TEMPORAL','CONFIRMADA')
                """;
        public static final String PASSENGER_FOR_BOOKING = "SELECT id_pasajero,nombres,apellidos FROM dbo.Pasajero WITH (UPDLOCK,HOLDLOCK) WHERE documento=?";
        public static final String INSERT_PASSENGER = """
                INSERT dbo.Pasajero(documento,nombres,apellidos,telefono,correo)
                OUTPUT inserted.id_pasajero VALUES (?,?,?,?,NULLIF(?,N''))
                """;
        public static final String CREATE = """
                INSERT dbo.Reserva(id_pasajero,id_viaje,id_vehiculo,id_asiento,codigo,estado,
                    vence_en,tarifa_pactada,canal)
                SELECT ?,?,?,?,?,'TEMPORAL',
                    CASE WHEN DATEADD(minute,?,q.ahora)<v.fecha_salida
                        THEN DATEADD(minute,?,q.ahora) ELSE v.fecha_salida END,?,?
                FROM dbo.Viaje v CROSS APPLY (SELECT SYSUTCDATETIME() AS ahora) q
                WHERE v.id_viaje=? AND v.fecha_salida>q.ahora
                """;
        public static final String DETAIL = """
                SELECT x.id_reserva,x.codigo,x.estado,x.canal,x.vence_en,x.tarifa_pactada,x.fecha_registro,
                    p.nombres,p.apellidos,p.documento,v.id_viaje,v.fecha_salida,r.origen,r.destino,
                    s.numero AS asiento,COALESCE(approved.estado,pay.estado) AS pago,
                    COALESCE(approved.referencia,pay.referencia) AS referencia,
                    COALESCE(approved.id_operacion,pay.id_operacion) AS operacion,
                    CASE WHEN x.estado='TEMPORAL' AND x.vence_en>SYSUTCDATETIME() THEN 1 ELSE 0 END AS vigente,
                    t.codigo AS pasaje,t.fecha_emision
                FROM dbo.Reserva x
                JOIN dbo.Pasajero p ON p.id_pasajero=x.id_pasajero
                JOIN dbo.Viaje v ON v.id_viaje=x.id_viaje
                JOIN dbo.Ruta r ON r.id_ruta=v.id_ruta
                JOIN dbo.Asiento s ON s.id_asiento=x.id_asiento
                LEFT JOIN dbo.Pasaje t ON t.id_reserva=x.id_reserva
                OUTER APPLY (SELECT TOP(1) estado,referencia,id_operacion FROM dbo.Pago
                    WHERE id_reserva=x.id_reserva ORDER BY id_pago DESC) pay
                OUTER APPLY (SELECT TOP(1) estado,referencia,id_operacion FROM dbo.Pago
                    WHERE id_reserva=x.id_reserva AND estado IN ('PENDIENTE','APROBADO') ORDER BY id_pago DESC) approved
                WHERE x.codigo=?
                """;
        public static final String UPDATE_STATE = "UPDATE dbo.Reserva SET estado=? WHERE id_reserva=?";
        public static final String LIST_RECENT = """
                SELECT x.codigo,x.estado,x.canal,p.nombres,p.apellidos,r.origen,r.destino,
                    v.fecha_salida,s.numero AS asiento,x.tarifa_pactada,pay.estado AS pago
                FROM dbo.Reserva x JOIN dbo.Pasajero p ON p.id_pasajero=x.id_pasajero
                JOIN dbo.Viaje v ON v.id_viaje=x.id_viaje JOIN dbo.Ruta r ON r.id_ruta=v.id_ruta
                JOIN dbo.Asiento s ON s.id_asiento=x.id_asiento
                OUTER APPLY(SELECT TOP(1) estado FROM dbo.Pago WHERE id_reserva=x.id_reserva
                    ORDER BY id_pago DESC) pay
                WHERE (?='' OR x.canal=?)
                    AND (?='' OR CHARINDEX(?,CONCAT(x.codigo,' ',p.nombres,' ',p.apellidos))>0)
                ORDER BY x.id_reserva DESC OFFSET ? ROWS FETCH NEXT 21 ROWS ONLY
                """;
        public static final String TICKET = "SELECT codigo,fecha_emision FROM dbo.Pasaje WHERE id_reserva=?";
        public static final String CREATE_TICKET = "INSERT dbo.Pasaje(id_reserva,codigo) OUTPUT inserted.codigo,inserted.fecha_emision VALUES (?,?)";
    }

    public static final class Trips {
        public static final String PUBLIC_ROUTES = """
                SELECT id_ruta,origen,destino FROM dbo.Ruta
                WHERE estado='ACTIVA' ORDER BY origen,destino
                """;
        public static final String DISCOVER = """
                SELECT TOP(6) r.id_ruta,r.origen,r.destino, MIN(v.tarifa) AS tarifa,
                        MIN(v.fecha_salida) AS proxima
                    FROM dbo.Viaje v JOIN dbo.Ruta r ON r.id_ruta=v.id_ruta
                JOIN dbo.Vehiculo u ON u.id_vehiculo=v.id_vehiculo
                    WHERE v.estado='PROGRAMADO' AND r.estado='ACTIVA' AND u.estado='ACTIVO'
                AND v.fecha_salida > SYSUTCDATETIME()
                    GROUP BY r.id_ruta,r.origen,r.destino ORDER BY proxima,r.id_ruta
                """;
        public static final String SEARCH = """
                SELECT v.id_viaje,r.origen,r.destino,v.fecha_salida,v.tarifa,u.capacidad,
                        u.capacidad-(SELECT COUNT(*) FROM dbo.Reserva x
                            WHERE x.id_viaje=v.id_viaje AND (x.estado='CONFIRMADA' OR (x.estado='TEMPORAL' AND x.vence_en>SYSUTCDATETIME()))) AS libres
                    FROM dbo.Viaje v JOIN dbo.Ruta r ON r.id_ruta=v.id_ruta
                JOIN dbo.Vehiculo u ON u.id_vehiculo=v.id_vehiculo
                    WHERE r.origen=? AND r.destino=? AND v.fecha_salida>=? AND v.fecha_salida<? AND v.estado='PROGRAMADO' AND r.estado='ACTIVA' AND u.estado='ACTIVO'
                AND v.fecha_salida > SYSUTCDATETIME()
                    ORDER BY v.fecha_salida,v.id_viaje
                """;
        public static final String PUBLIC_TRIP = """
                SELECT v.id_viaje,v.id_vehiculo,r.origen,r.destino,v.fecha_salida,v.tarifa,u.capacidad
                    FROM dbo.Viaje v %s JOIN dbo.Ruta r ON r.id_ruta=v.id_ruta
                JOIN dbo.Vehiculo u ON u.id_vehiculo=v.id_vehiculo WHERE v.id_viaje=? AND v.estado='PROGRAMADO' AND r.estado='ACTIVA' AND u.estado='ACTIVO'
                AND v.fecha_salida > SYSUTCDATETIME()
                """;
        public static final String SEATS = """
                SELECT s.id_asiento,s.numero,CAST(CASE WHEN EXISTS(
                    SELECT 1 FROM dbo.Reserva x WHERE x.id_viaje=? AND x.id_asiento=s.id_asiento
                    AND (x.estado='CONFIRMADA' OR (x.estado='TEMPORAL' AND x.vence_en>SYSUTCDATETIME()))) THEN 1 ELSE 0 END AS bit) AS ocupado
                FROM dbo.Asiento s WHERE s.id_vehiculo=? ORDER BY s.numero
                """;
        public static final String SEAT_FOR_TRIP = "SELECT id_asiento,numero FROM dbo.Asiento WHERE id_asiento=? AND id_vehiculo=?";
        public static final String SCHEDULED = """
                SELECT v.id_viaje,v.id_ruta,v.id_vehiculo,r.origen,r.destino,u.placa,
                        v.fecha_salida,v.tarifa,v.estado
                    FROM dbo.Viaje v JOIN dbo.Ruta r ON r.id_ruta=v.id_ruta
                JOIN dbo.Vehiculo u ON u.id_vehiculo=v.id_vehiculo
                    WHERE (?='' OR CHARINDEX(?,CONCAT(r.origen,' ',r.destino,' ',u.placa))>0)
                        AND (?='' OR v.estado=?)
                    ORDER BY v.fecha_salida DESC,v.id_viaje DESC OFFSET ? ROWS FETCH NEXT 21 ROWS ONLY
                """;
        public static final String ROUTES = "SELECT id_ruta,origen,destino,estado FROM dbo.Ruta ORDER BY origen,destino";
        public static final String VEHICLES = "SELECT id_vehiculo,placa,capacidad,estado FROM dbo.Vehiculo ORDER BY placa";
        public static final String TRIP_BY_ID = """
                SELECT id_viaje,id_ruta,id_vehiculo,fecha_salida,tarifa,estado
                FROM dbo.Viaje WITH(UPDLOCK,HOLDLOCK) WHERE id_viaje=?
                """;
        public static final String HAS_HISTORY = "SELECT TOP(1) id_reserva FROM dbo.Reserva WHERE id_viaje=?";
        public static final String HAS_ACTIVE_RESERVATIONS = "SELECT TOP(1) id_reserva FROM dbo.Reserva x WHERE id_viaje=? AND (x.estado='CONFIRMADA' OR (x.estado='TEMPORAL' AND x.vence_en>SYSUTCDATETIME()))";
        public static final String UPDATE_TRIP = """
                UPDATE dbo.Viaje SET id_ruta=?,id_vehiculo=?,fecha_salida=?,tarifa=?,estado=?
                WHERE id_viaje=?
                """;
        public static final String INSERT_TRIP = """
                INSERT dbo.Viaje(id_ruta,id_vehiculo,fecha_salida,tarifa,estado)
                OUTPUT inserted.id_viaje VALUES (?,?,?,?,?)
                """;
        public static final String UPDATE_ROUTE = """
                UPDATE dbo.Ruta SET origen=?,destino=?,estado=?
                OUTPUT inserted.id_ruta WHERE id_ruta=?
                """;
        public static final String INSERT_ROUTE = "INSERT dbo.Ruta(origen,destino,estado) OUTPUT inserted.id_ruta VALUES (?,?,?)";
        public static final String UPDATE_VEHICLE = "UPDATE dbo.Vehiculo SET placa=?,capacidad=?,estado=? WHERE id_vehiculo=?";
        public static final String INSERT_VEHICLE = "INSERT dbo.Vehiculo(placa,capacidad,estado) OUTPUT inserted.id_vehiculo VALUES (?,?,?)";
        public static final String DELETE_SEATS = "DELETE FROM dbo.Asiento WHERE id_vehiculo=? AND numero>?";
        public static final String EXISTING_SEATS = "SELECT numero FROM dbo.Asiento WHERE id_vehiculo=?";
        public static final String INSERT_SEAT = "INSERT dbo.Asiento(id_vehiculo,numero) VALUES (?,?)";
    }

    public static final class Reports {
        public static final String PERIOD = """
                WITH Salidas AS (
                    SELECT v.id_viaje,v.fecha_salida,v.estado,r.origen,r.destino,u.capacidad
                    FROM dbo.Viaje v JOIN dbo.Ruta r ON r.id_ruta=v.id_ruta
                    JOIN dbo.Vehiculo u ON u.id_vehiculo=v.id_vehiculo
                    WHERE v.fecha_salida>=? AND v.fecha_salida<? AND (?=0 OR v.id_ruta=?)
                ), Cobros AS (
                    SELECT p.id_reserva,
                        SUM(CASE WHEN p.estado='APROBADO' THEN p.monto ELSE 0 END) AS ingresos,
                        SUM(CASE WHEN p.estado='APROBADO' THEN 1 ELSE 0 END) AS ventas,
                        SUM(CASE WHEN p.estado='EN_CONCILIACION' THEN 1 ELSE 0 END) AS conciliacion
                    FROM dbo.Pago p JOIN dbo.Reserva x ON x.id_reserva=p.id_reserva
                    JOIN Salidas s ON s.id_viaje=x.id_viaje GROUP BY p.id_reserva
                )
                SELECT s.id_viaje,s.fecha_salida,s.estado,s.origen,s.destino,
                    CASE WHEN s.estado='CANCELADO' THEN 0 ELSE s.capacidad END AS ofertados,
                    COUNT(x.id_reserva) AS reservas,
                    SUM(CASE WHEN x.estado='TEMPORAL' AND x.vence_en>SYSUTCDATETIME() THEN 1 ELSE 0 END) AS temporales,
                    SUM(CASE WHEN x.estado='CANCELADA' THEN 1 ELSE 0 END) AS canceladas,
                    SUM(CASE WHEN x.estado='VENCIDA' OR
                        (x.estado='TEMPORAL' AND x.vence_en<=SYSUTCDATETIME()) THEN 1 ELSE 0 END) AS vencidas,
                    SUM(CASE WHEN x.estado='CONFIRMADA' THEN 1 ELSE 0 END) AS confirmadas,
                    SUM(COALESCE(p.ventas,0)) AS ventas,
                    SUM(COALESCE(p.ingresos,0)) AS ingresos,
                    SUM(COALESCE(p.conciliacion,0)) AS conciliacion
                FROM Salidas s LEFT JOIN dbo.Reserva x ON x.id_viaje=s.id_viaje
                LEFT JOIN Cobros p ON p.id_reserva=x.id_reserva
                GROUP BY s.id_viaje,s.fecha_salida,s.estado,s.origen,s.destino,s.capacidad
                ORDER BY s.fecha_salida,s.id_viaje
                """;
    }

}
