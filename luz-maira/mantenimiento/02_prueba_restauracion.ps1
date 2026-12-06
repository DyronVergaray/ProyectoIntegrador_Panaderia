# =====================================================================
# 02_prueba_restauracion.ps1 - Prueba de restauración (MANUAL GUIADA)
# Frecuencia: martes 02:00 (cron: 0 2 * * 2). A esa hora el Programador solo muestra un recordatorio
# (parámetro -Recordatorio); la prueba la hace una persona, paso a paso, ejecutando este script.
# Restaura el último respaldo con otro nombre (nunca toca la base real), compara datos, revisa la integridad y la borra.
# Todo lo que sale en pantalla queda guardado en evidencias\prueba_restauracion_<fecha>.txt (sirve de evidencia).
# =====================================================================
param([string]$Archivo = "", [switch]$Recordatorio)
. "$PSScriptRoot\config.ps1"
. "$PSScriptRoot\funciones.ps1"

if ($Recordatorio) {
    Escribir-Log "INFO" "RECORDATORIO: hoy toca la prueba de restauración (ejecutar 02_prueba_restauracion.ps1)"
    Enviar-Alerta "Prueba de restauración pendiente" "Ejecuta 02_prueba_restauracion.ps1 en la carpeta mantenimiento."
    exit 0
}

# Consulta a SQL Server con el tipo de autenticación elegido en config.ps1 (siempre sobre master)
function Sql([string]$consulta) {
    if ($AutenticacionWindowsPrueba) { return Invoke-Sql $consulta -Windows -Base "master" }
    return Invoke-Sql $consulta -Base "master"
}
function Paso([string]$titulo) { Write-Host ""; Write-Host "=== $titulo ===" -ForegroundColor Cyan }
function Pausa([string]$texto) { Read-Host "$texto (Enter para continuar)" | Out-Null }

$prueba = "${BaseDatos}_Prueba"
$carpetaEvidencias = Join-Path $PSScriptRoot "evidencias"
if (-not (Test-Path $carpetaEvidencias)) { New-Item -ItemType Directory -Path $carpetaEvidencias -Force | Out-Null }
Start-Transcript -Path (Join-Path $carpetaEvidencias ("prueba_restauracion_{0}.txt" -f (Get-Date -Format "yyyy-MM-dd_HHmm"))) | Out-Null
$inicio = Get-Date

try {
    Paso "1. Elegir el respaldo"
    if (-not $Archivo) {
        $ultimo = Get-ChildItem -Path $CarpetaRespaldos -Filter "${BaseDatos}_*.bak" -File -ErrorAction SilentlyContinue |
            Sort-Object LastWriteTime -Descending | Select-Object -First 1
        if (-not $ultimo) { throw "No hay respaldos en $CarpetaRespaldos. Ejecuta primero 01_respaldo.ps1" }
        $Archivo = $ultimo.FullName
    }
    $info = Get-Item $Archivo
    Write-Host ("Respaldo: {0}  ({1} MB, creado el {2})" -f $info.Name, [math]::Round($info.Length / 1MB, 1), $info.LastWriteTime)
    Pausa "Se restaurará con el nombre [$prueba]; la base real NO se toca"

    Paso "2. Verificar que el archivo no está dañado"
    Sql "RESTORE VERIFYONLY FROM DISK = N'$Archivo' WITH CHECKSUM" | Out-Null
    Write-Host "OK: el respaldo es legible y su checksum coincide." -ForegroundColor Green
    Pausa "Siguiente: restaurar"

    Paso "3. Restaurar como [$prueba]"
    # Los nombres lógicos y la carpeta de datos se leen de la base real (sale: nombre | tipo(0 datos, 1 log) | ruta)
    $archivosBd = Sql "SET NOCOUNT ON; SELECT name, type, physical_name FROM sys.master_files WHERE database_id = DB_ID(N'$BaseDatos')"
    $movimientos = @()
    foreach ($linea in ($archivosBd -split "`r?`n")) {
        $partes = $linea -split "\|"
        if ($partes.Count -lt 3) { continue }
        $carpetaDatos = Split-Path $partes[2].Trim() -Parent
        if ($partes[1].Trim() -eq "0") { $destino = Join-Path $carpetaDatos "$prueba.mdf" } else { $destino = Join-Path $carpetaDatos "${prueba}_log.ldf" }
        $movimientos += "MOVE N'$($partes[0].Trim())' TO N'$destino'"
    }
    if ($movimientos.Count -eq 0) { throw "No se pudo leer los archivos de la base $BaseDatos (¿existe y tienes permisos?)" }
    Sql ("RESTORE DATABASE [$prueba] FROM DISK = N'$Archivo' WITH " + ($movimientos -join ", ") + ", REPLACE, RECOVERY") | Out-Null
    Write-Host "OK: base [$prueba] restaurada." -ForegroundColor Green
    Pausa "Siguiente: comparar los datos"

    Paso "4. Comparar la cantidad de registros (base real vs. restaurada)"
    Write-Host ("{0,-22} {1,10} {2,12}   {3}" -f "Tabla", "Real", "Restaurada", "Resultado")
    foreach ($tabla in @("Usuario", "Producto", "Carrito", "Carrito_Objetos", "Pedido_Gestion", "Materia_P")) {
        $real = [int](Sql "SET NOCOUNT ON; SELECT COUNT(*) FROM [$BaseDatos].dbo.[$tabla]")
        $copia = [int](Sql "SET NOCOUNT ON; SELECT COUNT(*) FROM [$prueba].dbo.[$tabla]")
        $resultado = if ($real -eq $copia) { "igual" } else { "distinto (normal si hubo ventas después del respaldo)" }
        Write-Host ("{0,-22} {1,10} {2,12}   {3}" -f $tabla, $real, $copia, $resultado)
    }
    Pausa "Siguiente: revisar la integridad"

    Paso "5. Revisar la integridad (DBCC CHECKDB)"
    $revision = Sql "DBCC CHECKDB ([$prueba]) WITH NO_INFOMSGS"
    if ($revision) { throw "DBCC CHECKDB encontró problemas: $revision" }
    Write-Host "OK: sin errores de integridad." -ForegroundColor Green

    Paso "6. Limpiar"
    $respuesta = Read-Host "¿Eliminar la base de prueba [$prueba]? (S/N)"
    if ($respuesta -match "^[sS]") {
        Sql "ALTER DATABASE [$prueba] SET SINGLE_USER WITH ROLLBACK IMMEDIATE; DROP DATABASE [$prueba]" | Out-Null
        Write-Host "Base de prueba eliminada."
    }

    $segundos = [math]::Round(((Get-Date) - $inicio).TotalSeconds)
    Escribir-Log "INFO" "Prueba de restauración EXITOSA con $($info.Name) (duración $segundos s)"
} catch {
    Escribir-Log "ERROR" "Prueba de restauración FALLÓ: $($_.Exception.Message)"
    Enviar-Alerta "Falló la prueba de restauración" $_.Exception.Message
} finally {
    Stop-Transcript | Out-Null
}
