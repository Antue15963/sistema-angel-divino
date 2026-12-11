param([switch]$ActualizarDatos)

$ErrorActionPreference = 'Stop'
$projectPath = Split-Path -Parent $PSScriptRoot
Push-Location -LiteralPath $projectPath
try {
    if (!(Test-Path -LiteralPath 'target/angel-divino.jar')) {
        & mvn -B -DskipTests package
        if ($LASTEXITCODE -ne 0) { throw 'No se pudo compilar el proyecto Java con Maven.' }
    }
    $javaOptions = @('--enable-native-access=ALL-UNNAMED', '-Djava.library.path=target/native', '-jar', 'target/angel-divino.jar', 'demo')
    if ($ActualizarDatos) { $javaOptions += '--actualizar-datos' }
    & java @javaOptions
    if ($LASTEXITCODE -ne 0) { throw 'La demostración de Ángel Divino no pudo ejecutarse.' }
}
finally {
    Pop-Location
}
