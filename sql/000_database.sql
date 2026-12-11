-- Ejecutar sobre master con una cuenta que pueda crear bases.
IF DB_ID(N'AngelDivinoBus') IS NULL
    CREATE DATABASE AngelDivinoBus;
