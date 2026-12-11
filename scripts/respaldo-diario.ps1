param([Parameter(Mandatory)][string]$Directorio)

$ErrorActionPreference = 'Stop'
$projectPath = Split-Path -Parent $PSScriptRoot
$backupFile = Join-Path $Directorio ("AngelDivinoBus_{0}.bak" -f (Get-Date -Format 'yyyyMMdd_HHmmss'))

Push-Location -LiteralPath $projectPath
try {
    if (!(Test-Path -LiteralPath 'target/angel-divino.jar')) {
        throw 'Compila el proyecto con mvn package antes de programar el respaldo.'
    }
    & java --enable-native-access=ALL-UNNAMED '-Djava.library.path=target/native' -jar target/angel-divino.jar respaldar $backupFile
    if ($LASTEXITCODE -ne 0) { throw 'SQL Server no pudo crear o verificar el respaldo.' }
}
finally {
    Pop-Location
}
