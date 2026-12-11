CREATE TABLE dbo.SesionPersonal (
    token_hash binary(32) PRIMARY KEY,
    id_usuario int NOT NULL REFERENCES dbo.Usuario(id_usuario),
    vence_en datetime2 NOT NULL
);
CREATE INDEX IX_SesionPersonal_Usuario ON dbo.SesionPersonal(id_usuario);
CREATE INDEX IX_SesionPersonal_Vence ON dbo.SesionPersonal(vence_en);
