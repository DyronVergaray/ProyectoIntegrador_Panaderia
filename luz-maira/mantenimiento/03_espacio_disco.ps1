# =====================================================================
# 03_espacio_disco.ps1 - Revisión del espacio en disco con alerta
# Frecuencia: todos los días 03:00 (cron: 0 3 * * *). Se programa con instalar_tareas.ps1.
# Mismos umbrales que el monitoreo de la aplicación: hasta 70 % normal, 70-90 % WARN, desde 90 % ERROR + alerta.
# Para una demostración se pueden bajar:  .\03_espacio_disco.ps1 -UmbralAdvertencia 10 -UmbralCritico 20
# =====================================================================
param([int]$UmbralAdvertencia = 0, [int]$UmbralCritico = 0)
# Al cargar config.ps1 sus variables pisan a los parámetros: se guardan antes los que escribió el usuario
$pedidoAdvertencia = if ($PSBoundParameters.ContainsKey("UmbralAdvertencia")) { $UmbralAdvertencia } else { $null }
$pedidoCritico = if ($PSBoundParameters.ContainsKey("UmbralCritico")) { $UmbralCritico } else { $null }
. "$PSScriptRoot\config.ps1"      # trae los umbrales por defecto
. "$PSScriptRoot\funciones.ps1"
$limiteWarn = if ($null -ne $pedidoAdvertencia) { $pedidoAdvertencia } else { $UmbralAdvertencia }
$limiteError = if ($null -ne $pedidoCritico) { $pedidoCritico } else { $UmbralCritico }

$problemas = @()
foreach ($disco in Get-CimInstance Win32_LogicalDisk -Filter "DriveType = 3") {
    if (-not $disco.Size) { continue }
    $usado = [math]::Round(($disco.Size - $disco.FreeSpace) * 100 / $disco.Size, 1)
    $libreGb = [math]::Round($disco.FreeSpace / 1GB, 1)
    $totalGb = [math]::Round($disco.Size / 1GB, 1)
    $detalle = "Disco $($disco.DeviceID) al $usado % ($libreGb GB libres de $totalGb GB)"
    if ($usado -ge $limiteError) {
        Escribir-Log "ERROR" $detalle
        $problemas += $detalle
    } elseif ($usado -ge $limiteWarn) {
        Escribir-Log "WARN" $detalle
        $problemas += $detalle
    } else {
        Escribir-Log "INFO" $detalle
    }
}

# Los respaldos son lo que más crece: se informa cuánto ocupan
if (Test-Path $CarpetaRespaldos) {
    $bytes = (Get-ChildItem -Path $CarpetaRespaldos -File -Recurse -ErrorAction SilentlyContinue | Measure-Object -Property Length -Sum).Sum
    Escribir-Log "INFO" ("Carpeta de respaldos: {0} GB" -f [math]::Round($bytes / 1GB, 2))
}

if ($problemas.Count -gt 0) {
    Enviar-Alerta "Poco espacio en disco" ($problemas -join " | ")
    exit 1
}
exit 0
