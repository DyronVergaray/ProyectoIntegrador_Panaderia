# =====================================================================
# instalar_tareas.ps1 - Programa las tareas de mantenimiento en el Programador de tareas de Windows
# (el equivalente de cron en Windows). Ejecutar UNA VEZ, en PowerShell como ADMINISTRADOR:
#     cd <carpeta mantenimiento>
#     powershell -ExecutionPolicy Bypass -File .\instalar_tareas.ps1
#
#   Cron           Tarea de Windows
#   0 1 * * 0      LuzMayra - Respaldo BD            domingos 01:00
#   0 2 * * 2      LuzMayra - Recordatorio prueba    martes 02:00 (la prueba la hace una persona)
#   0 3 * * *      LuzMayra - Espacio en disco       todos los días 03:00
# =====================================================================
. "$PSScriptRoot\config.ps1"

$esAdmin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $esAdmin) {
    Write-Host "Abre PowerShell con 'Ejecutar como administrador' y vuelve a correr este script." -ForegroundColor Red
    exit 1
}

# 1) Carpeta de respaldos, con permiso para el servicio de SQL Server (es SQL Server quien escribe el .bak)
if (-not (Test-Path $CarpetaRespaldos)) { New-Item -ItemType Directory -Path $CarpetaRespaldos -Force | Out-Null }
$servicioSql = Get-CimInstance Win32_Service | Where-Object { $_.Name -eq "MSSQLSERVER" -or $_.Name -like 'MSSQL$*' } | Select-Object -First 1
if ($servicioSql) {
    $cuenta = $servicioSql.StartName
    if ($cuenta -eq "LocalSystem") { $cuenta = "SYSTEM" }
    icacls $CarpetaRespaldos /grant "${cuenta}:(OI)(CI)F" | Out-Null
    Write-Host "Permiso de escritura en $CarpetaRespaldos para: $cuenta"
} else {
    Write-Host "No se encontró el servicio de SQL Server; da permiso de escritura a su cuenta en $CarpetaRespaldos" -ForegroundColor Yellow
}

# 2) Las tres tareas
function Registrar-Tarea {
    param([string]$Nombre, [string]$Descripcion, [string]$Script, [string]$Parametros, $Disparador)
    $argumentos = "-NoProfile -ExecutionPolicy Bypass -File `"$PSScriptRoot\$Script`" $Parametros"
    $accion = New-ScheduledTaskAction -Execute "powershell.exe" -Argument $argumentos -WorkingDirectory $PSScriptRoot
    # StartWhenAvailable: si el equipo estaba apagado a esa hora, la tarea corre apenas se encienda
    $opciones = New-ScheduledTaskSettingsSet -StartWhenAvailable -ExecutionTimeLimit (New-TimeSpan -Hours 2)
    Register-ScheduledTask -TaskName $Nombre -Description $Descripcion -Action $accion -Trigger $Disparador `
        -Settings $opciones -User "SYSTEM" -RunLevel Highest -Force | Out-Null
    Write-Host "Tarea registrada: $Nombre"
}

Registrar-Tarea "LuzMayra - Respaldo BD" "Respaldo semanal de SQL Server y MongoDB" "01_respaldo.ps1" "" `
    (New-ScheduledTaskTrigger -Weekly -DaysOfWeek Sunday -At "01:00")
Registrar-Tarea "LuzMayra - Recordatorio prueba de restauracion" "Recuerda hacer la prueba de restauración guiada" "02_prueba_restauracion.ps1" "-Recordatorio" `
    (New-ScheduledTaskTrigger -Weekly -DaysOfWeek Tuesday -At "02:00")
Registrar-Tarea "LuzMayra - Espacio en disco" "Revisión diaria del espacio en disco con alerta" "03_espacio_disco.ps1" "" `
    (New-ScheduledTaskTrigger -Daily -At "03:00")

Write-Host ""
Get-ScheduledTask -TaskName "LuzMayra*" | Get-ScheduledTaskInfo | Format-Table TaskName, NextRunTime, LastTaskResult -AutoSize
