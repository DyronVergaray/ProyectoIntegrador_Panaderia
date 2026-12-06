# =====================================================================
# 01_respaldo.ps1 - Respaldo de las bases de datos (SQL Server + MongoDB)
# Frecuencia: domingos 01:00 (cron: 0 1 * * 0). Se programa con instalar_tareas.ps1.
# Pasos: respaldar -> verificar que el archivo se puede restaurar -> respaldar MongoDB -> borrar respaldos viejos.
# =====================================================================
. "$PSScriptRoot\config.ps1"
. "$PSScriptRoot\funciones.ps1"

$inicio = Get-Date
$marca = Get-Date -Format "yyyy-MM-dd_HHmm"
$archivoSql = Join-Path $CarpetaRespaldos "${BaseDatos}_$marca.bak"
$archivoMongo = Join-Path $CarpetaRespaldos "${MongoBase}_$marca.gz"

try {
    if (-not (Test-Path $CarpetaRespaldos)) { New-Item -ItemType Directory -Path $CarpetaRespaldos -Force | Out-Null }
    Escribir-Log "INFO" "Iniciando respaldo de $BaseDatos en $archivoSql"

    # 1) Respaldo de SQL Server. COMPRESSION no existe en la edición Express: si falla, se repite sin comprimir.
    $base = "BACKUP DATABASE [$BaseDatos] TO DISK = N'$archivoSql' WITH CHECKSUM, INIT, NAME = N'Respaldo semanal $BaseDatos'"
    try {
        Invoke-Sql ($base + ", COMPRESSION") | Out-Null
    } catch {
        Escribir-Log "WARN" "Sin compresión (edición Express o sin soporte); se respalda sin comprimir"
        Invoke-Sql $base | Out-Null
    }

    # 2) Verificación: el archivo debe poder leerse y su checksum debe coincidir
    Invoke-Sql "RESTORE VERIFYONLY FROM DISK = N'$archivoSql' WITH CHECKSUM" | Out-Null
    $mb = [math]::Round((Get-Item $archivoSql).Length / 1MB, 1)
    Escribir-Log "INFO" "Respaldo de SQL Server verificado: $mb MB"

    # 3) MongoDB (opcional)
    if (Get-Command mongodump -ErrorAction SilentlyContinue) {
        & mongodump --uri="$MongoUri" --db=$MongoBase --archive="$archivoMongo" --gzip 2>&1 | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "mongodump falló (código $LASTEXITCODE)" }
        Escribir-Log "INFO" ("Respaldo de MongoDB listo: {0} MB" -f [math]::Round((Get-Item $archivoMongo).Length / 1MB, 1))
    } else {
        Escribir-Log "WARN" "mongodump no está instalado: solo se respaldó SQL Server"
    }

    # 4) Retención
    Limpiar-Antiguos $CarpetaRespaldos "${BaseDatos}_*.bak" $Conservar
    Limpiar-Antiguos $CarpetaRespaldos "${MongoBase}_*.gz" $Conservar

    $segundos = [math]::Round(((Get-Date) - $inicio).TotalSeconds)
    Escribir-Log "INFO" "Respaldo completado en $segundos s"
    exit 0
} catch {
    Escribir-Log "ERROR" "Falló el respaldo: $($_.Exception.Message)"
    Enviar-Alerta "Falló el respaldo de la base de datos" $_.Exception.Message
    exit 1
}
