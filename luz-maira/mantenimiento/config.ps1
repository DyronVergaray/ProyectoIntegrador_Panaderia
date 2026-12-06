# =====================================================================
# config.ps1 - Configuración de las tareas de mantenimiento (Panadería Luz Mayra)
# Es el ÚNICO archivo que hay que editar: los demás scripts leen estos valores.
# =====================================================================

# ----- SQL Server -----
$Servidor          = "localhost"            # instancia: "localhost" o "localhost\SQLEXPRESS" (mira SSMS al conectarte)
$BaseDatos         = "PanaderiaLuzMayra"
$Usuario           = "pan"                  # usuario SQL de la aplicación (el mismo de application.properties)
$Clave             = "pan"
$ConfiarCertificado = $true                 # agrega -C a sqlcmd (necesario con ODBC 18); ponlo en $false si tu sqlcmd es antiguo y da error

# La prueba de restauración crea una base nueva: necesita permisos de administrador de SQL Server.
# $true = usa tu usuario de Windows (lo normal si instalaste SQL Server tú mismo); $false = usa $Usuario/$Clave
$AutenticacionWindowsPrueba = $true

# ----- MongoDB (opcional: si no está mongodump, solo se respalda SQL Server) -----
$MongoUri          = "mongodb://localhost:27017"
$MongoBase         = "luzmayra"

# ----- Carpetas -----
$CarpetaRespaldos  = "C:\Respaldos\PanaderiaLuzMayra"
$CarpetaLogs       = Join-Path $PSScriptRoot "logs"
$Conservar         = 4                       # cuántos respaldos guardar de cada base (con respaldo semanal = 1 mes)

# ----- Espacio en disco (mismos umbrales que el monitoreo de la aplicación) -----
$UmbralAdvertencia = 70                      # % de uso: WARN
$UmbralCritico     = 90                      # % de uso: ERROR + alerta
