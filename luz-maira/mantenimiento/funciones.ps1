# =====================================================================
# funciones.ps1 - Funciones comunes de los scripts de mantenimiento
# Responsabilidad: registrar en el log, hablar con SQL Server (sqlcmd), limpiar respaldos viejos y avisar (alerta).
# Se usa con:  . "$PSScriptRoot\funciones.ps1"  (después de cargar config.ps1)
# =====================================================================

# Escribe una línea en logs\mantenimiento.log y en pantalla. Nivel: INFO | WARN | ERROR
function Escribir-Log {
    param([string]$Nivel, [string]$Mensaje)
    if (-not (Test-Path $CarpetaLogs)) { New-Item -ItemType Directory -Path $CarpetaLogs -Force | Out-Null }
    $linea = "{0} {1,-5} {2}" -f (Get-Date -Format "yyyy-MM-dd HH:mm:ss"), $Nivel, $Mensaje
    Add-Content -Path (Join-Path $CarpetaLogs "mantenimiento.log") -Value $linea -Encoding UTF8
    $color = switch ($Nivel) { "ERROR" { "Red" } "WARN" { "Yellow" } default { "Gray" } }
    Write-Host $linea -ForegroundColor $color
}

# Ejecuta una consulta T-SQL con sqlcmd y devuelve el texto de salida. Si SQL Server da error, lanza una excepción.
function Invoke-Sql {
    param([string]$Consulta, [switch]$Windows, [string]$Base = "")
    if (-not (Get-Command sqlcmd -ErrorAction SilentlyContinue)) {
        throw "No se encontró sqlcmd. Instala 'Microsoft Command Line Utilities for SQL Server' o agrega su carpeta al PATH."
    }
    if (-not $Base) { $Base = $BaseDatos }
    $argumentos = @("-S", $Servidor, "-d", $Base, "-b", "-h", "-1", "-W", "-s", "|", "-Q", $Consulta)
    if ($ConfiarCertificado) { $argumentos += "-C" }
    if ($Windows) { $argumentos += "-E" } else { $argumentos += @("-U", $Usuario, "-P", $Clave) }

    # sqlcmd escribe sus errores por la salida normal; se revisa el código de salida (con -b vale 1 si hubo error)
    $anterior = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    $salida = & sqlcmd @argumentos 2>&1
    $codigo = $LASTEXITCODE
    $ErrorActionPreference = $anterior
    $texto = ($salida | Out-String).Trim()
    if ($codigo -ne 0) { throw "sqlcmd falló: $texto" }
    return $texto
}

# Deja solo los $Conservar archivos más recientes que coincidan con $Filtro
function Limpiar-Antiguos {
    param([string]$Carpeta, [string]$Filtro, [int]$Conservar)
    $viejos = Get-ChildItem -Path $Carpeta -Filter $Filtro -File -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending | Select-Object -Skip $Conservar
    foreach ($archivo in $viejos) {
        Remove-Item $archivo.FullName -Force
        Escribir-Log "INFO" "Respaldo antiguo eliminado: $($archivo.Name)"
    }
}

# Alerta: archivo logs\ALERTA.txt + mensaje en pantalla de Windows + correo (si está configurado en config.ps1)
function Enviar-Alerta {
    param([string]$Asunto, [string]$Texto)
    if (-not (Test-Path $CarpetaLogs)) { New-Item -ItemType Directory -Path $CarpetaLogs -Force | Out-Null }
    $contenido = "{0}`r`n{1}`r`n{2}" -f (Get-Date -Format "yyyy-MM-dd HH:mm:ss"), $Asunto, $Texto
    Set-Content -Path (Join-Path $CarpetaLogs "ALERTA.txt") -Value $contenido -Encoding UTF8
    try { & msg.exe * /TIME:600 "$Asunto - $Texto" 2>$null } catch { }      # msg no existe en Windows Home: se ignora
    if ($CorreoDestino) {
        try {
            $clave = ConvertTo-SecureString $ClaveCorreo -AsPlainText -Force
            $credencial = New-Object System.Management.Automation.PSCredential($UsuarioCorreo, $clave)
            Send-MailMessage -From $CorreoOrigen -To $CorreoDestino -Subject "[Luz Mayra] $Asunto" -Body $Texto `
                -SmtpServer $ServidorCorreo -Port $PuertoCorreo -UseSsl -Credential $credencial
        } catch {
            Escribir-Log "WARN" "No se pudo enviar el correo de alerta: $($_.Exception.Message)"
        }
    }
}
