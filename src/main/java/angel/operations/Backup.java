package angel.operations;

import angel.data.Database;

import java.util.ArrayList;
import java.util.List;

import static angel.data.Database.*;
import static angel.domain.Domain.Problem;

public final class Backup {
    public static int create(Database db, String filename) {
        return db.autoCommit(c -> {
            executeTimed(c, 180, """
                    DECLARE @base sysname=DB_NAME(), @archivo nvarchar(4000)=?;
                    BACKUP DATABASE @base TO DISK=@archivo WITH COPY_ONLY,CHECKSUM;
                    """, filename);
            int position = rows(c, "DECLARE @archivo nvarchar(4000)=?; RESTORE HEADERONLY FROM DISK=@archivo;", filename)
                    .stream().mapToInt(row -> row.number("Position")).max().orElseThrow();
            executeTimed(c, 180, """
                    DECLARE @archivo nvarchar(4000)=?, @posicion int=?;
                    RESTORE VERIFYONLY FROM DISK=@archivo WITH FILE=@posicion,CHECKSUM;
                    """, filename, position);
            return position;
        });
    }

    public static long restore(Database db, String filename, String name, int position) {
        if (!name.matches("[A-Za-z][A-Za-z0-9_]{0,80}_Restore_[A-Za-z0-9_]{1,25}")) {
            throw new Problem("Usa un nombre nuevo como AngelDivinoBus_Restore_Verificacion.");
        }
        if (position < 1) {
            throw new Problem("La posición de la copia debe ser positiva.");
        }
        return db.autoCommit(c -> {
            Row paths = one(c, """
                    SELECT DB_ID(?) AS existente, CAST(SERVERPROPERTY('InstanceDefaultDataPath') AS nvarchar(260)) AS datos,
                           CAST(SERVERPROPERTY('InstanceDefaultLogPath') AS nvarchar(260)) AS log
                    """, name);
            if (paths.get("existente") != null) {
                throw new Problem("La base de comprobación ya existe. Elige un nombre nuevo.");
            }
            List<Row> files = rows(c, """
                    DECLARE @archivo nvarchar(4000)=?, @posicion int=?;
                    RESTORE FILELISTONLY FROM DISK=@archivo WITH FILE=@posicion;
                    """, filename, position);
            List<String> moves = new ArrayList<>();
            for (int index = 0; index < files.size(); index++) {
                Row file = files.get(index);
                boolean log = file.is("Type", "L");
                String folder = paths.text(log ? "log" : "datos");
                String separator = folder.contains("\\") || folder.matches("^[A-Za-z]:.*") ? "\\" : "/";
                if (!folder.endsWith(separator)) {
                    folder += separator;
                }
                String extension = log ? "ldf" : index == 0 ? "mdf" : "ndf";
                String destination = folder + name + "_" + index + "." + extension;
                moves.add("MOVE " + literal(file.text("LogicalName")) + " TO " + literal(destination));
            }
            executeTimed(c, 180, """
                    DECLARE @archivo nvarchar(4000)=?, @posicion int=?;
                    RESTORE DATABASE [%s] FROM DISK=@archivo
                        WITH FILE=@posicion,CHECKSUM,RECOVERY,%s;
                    """.formatted(name, String.join(",", moves)), filename, position);
            executeTimed(c, 180, "DBCC CHECKDB ([" + name + "]) WITH NO_INFOMSGS, DATA_PURITY;");
            return one(c, "SELECT COUNT_BIG(*) AS viajes FROM [" + name + "].dbo.Viaje").id("viajes");
        });
    }

    private static String literal(String value) {
        return "N'" + value.replace("'", "''") + "'";
    }
}
