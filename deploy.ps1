<#
  SmartGeo - script de déploiement (Windows, sans Docker : Java 21 + MySQL installés sur la machine)

  Le plus simple pour un client : double-cliquer sur INSTALLER-SmartGeo.bat

  .\deploy.ps1            installe et démarre : installe Java 21 si besoin, vérifie MySQL, crée la base,
                          génère les secrets, construit le serveur, le lance, vérifie qu'il répond,
                          le fait démarrer tout seul à l'ouverture de session et crée un raccourci sur le Bureau
  .\deploy.ps1 -Demo      pareil, avec les agents et missions de démonstration
  .\deploy.ps1 start      démarre SmartGeo (utilisé par le démarrage automatique)
  .\deploy.ps1 stop       arrête SmartGeo
  .\deploy.ps1 backup     sauvegarde la base MySQL dans backups\

  Si Windows bloque le script :  powershell -ExecutionPolicy Bypass -File .\deploy.ps1
#>
param(
    [ValidateSet('install', 'start', 'stop', 'backup')]
    [string]$Action = 'install',
    [switch]$Demo
)

$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

$Jar = 'target\smartgeo-0.0.1-SNAPSHOT.jar'
$PidFile = 'logs\smartgeo.pid'
$Url = 'http://localhost:8080'

function Step($n, $text) { Write-Host "`n[$n] $text" -ForegroundColor Cyan }
function Ok($text) { Write-Host "    OK  $text" -ForegroundColor Green }
function Fail($text) { Write-Host "    ERREUR  $text" -ForegroundColor Red; exit 1 }

# ---------- Java 21 (sinon : le JDK téléchargé par IntelliJ dans ~\.jdks) ----------
function Test-Java {
    Step 1 'Java 21'
    if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
        $jdk = Get-ChildItem "$env:USERPROFILE\.jdks" -Directory -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -match '(2[1-9]|[3-9]\d)' -and (Test-Path "$($_.FullName)\bin\java.exe") } |
            Select-Object -First 1
        if ($jdk) {
            $env:JAVA_HOME = $jdk.FullName
            $env:Path = "$($jdk.FullName)\bin;$env:Path"
        } else {
            Install-Java
        }
    }
    $version = (cmd /c 'java -version 2>&1' | Select-Object -First 1)
    if ($version -notmatch '"(2[1-9]|[3-9]\d)') { Fail "Java 21 ou plus est nécessaire (trouvé : $version)" }
    Ok $version
}

function Install-Java {
    if (-not (Get-Command winget -ErrorAction SilentlyContinue)) {
        Fail 'Java introuvable. Installez Java 21 (https://adoptium.net) puis relancez.'
    }
    Write-Host '    Java absent : installation de Java 21 (Eclipse Temurin) avec winget...'
    $ErrorActionPreference = 'Continue'
    & winget install --id EclipseAdoptium.Temurin.21.JDK -e --silent --accept-package-agreements --accept-source-agreements
    $ErrorActionPreference = 'Stop'
    # recharge le PATH pour trouver java sans fermer PowerShell
    $env:Path = [Environment]::GetEnvironmentVariable('Path', 'Machine') + ';' + [Environment]::GetEnvironmentVariable('Path', 'User')
    if (-not (Get-Command java -ErrorAction SilentlyContinue)) { Fail 'Installation de Java impossible. Installez Java 21 (https://adoptium.net) puis relancez.' }
}

# ---------- MySQL : service démarré + outils mysql.exe / mysqldump.exe ----------
function Find-MySqlTool($name) {
    $cmd = Get-Command $name -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $found = Get-ChildItem 'C:\Program Files\MySQL\MySQL Server*\bin' -Filter "$name.exe" -Recurse -ErrorAction SilentlyContinue |
        Select-Object -First 1
    if (-not $found) { Fail "$name.exe introuvable (installez MySQL Server 8)." }
    return $found.FullName
}

function Test-MySql {
    Step 2 'MySQL'
    $service = Get-Service -Name 'MySQL*' -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $service) { Fail 'Service MySQL introuvable. Installez MySQL Server 8 (https://dev.mysql.com/downloads/).' }
    if ($service.Status -ne 'Running') {
        try { Start-Service $service.Name } catch { Fail "Le service $($service.Name) est arrêté. Lancez PowerShell en administrateur, ou démarrez-le dans Services." }
    }
    Ok "Service $($service.Name) démarré"
}

# ---------- Secrets : fichier .env (le même que pour Docker) ----------
function New-Secret([int]$bytes) {
    $data = New-Object byte[] $bytes
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($data)
    return $data
}

function Import-Env {
    Step 3 'Secrets (.env)'
    if (-not (Test-Path '.env')) {
        $script:AdminPassword = -join ((New-Secret 8) | ForEach-Object { $_.ToString('x2') })
        @(
            'DB_PASSWORD=smartgeo'
            'DB_ROOT_PASSWORD='
            "JWT_SECRET=$([Convert]::ToBase64String((New-Secret 48)))"
            "ADMIN_PASSWORD=$script:AdminPassword"
            "DEMO_DATA=$(if ($Demo) { 'true' } else { 'false' })"
            'DOMAIN=localhost'
        ) | Set-Content -Path '.env' -Encoding ascii
        Ok '.env créé avec une clé JWT et un mot de passe admin générés au hasard.'
    } else {
        Ok '.env existe déjà : il est conservé.'
    }
    foreach ($line in Get-Content '.env') {
        if ($line -match '^\s*([A-Z_]+)=(.*)$') { Set-Item -Path "env:$($Matches[1])" -Value $Matches[2] }
    }
    if ($Demo) { $env:DEMO_DATA = 'true' }
}

# ---------- Base smartgeo + utilisateur smartgeo (une seule fois) ----------
function Initialize-Database {
    Step 4 'Base de données smartgeo'
    $mysql = Find-MySqlTool 'mysql'
    $ErrorActionPreference = 'Continue'
    $env:MYSQL_PWD = $env:DB_PASSWORD
    & $mysql -u smartgeo -e 'USE smartgeo;' 2>$null
    $exists = ($LASTEXITCODE -eq 0)
    if (-not $exists) {
        $root = Read-Host '    Mot de passe root de MySQL' -AsSecureString
        $env:MYSQL_PWD = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($root))
        $sql = "CREATE DATABASE IF NOT EXISTS smartgeo CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; " +
               "CREATE USER IF NOT EXISTS 'smartgeo'@'localhost' IDENTIFIED BY '$env:DB_PASSWORD'; " +
               "GRANT ALL PRIVILEGES ON smartgeo.* TO 'smartgeo'@'localhost'; FLUSH PRIVILEGES;"
        & $mysql -u root -e $sql 2>$null
        $exists = ($LASTEXITCODE -eq 0)
    }
    Remove-Item env:MYSQL_PWD -ErrorAction SilentlyContinue
    $ErrorActionPreference = 'Stop'
    if (-not $exists) { Fail 'Impossible de créer la base (mot de passe root incorrect ?).' }
    Ok 'Base smartgeo prête (les tables sont créées par le serveur au démarrage).'
}

# ---------- Construction du serveur ----------
function Build-Server {
    Step 5 'Construction du serveur (Maven)'
    $ErrorActionPreference = 'Continue'
    & .\mvnw.cmd -q -B -DskipTests package
    $code = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($code -ne 0 -or -not (Test-Path $Jar)) { Fail 'La construction a échoué (voir les messages ci-dessus).' }
    Ok $Jar
}

# ---------- Démarrage + vérification ----------
function Start-Server {
    Step 6 'Démarrage'
    if (Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue) {
        if ($Action -eq 'start') { Ok 'SmartGeo tourne déjà.'; exit 0 }
        Fail 'Le port 8080 est déjà utilisé (serveur lancé dans IntelliJ ?). Arrêtez-le puis relancez.'
    }
    New-Item -ItemType Directory -Force -Path 'logs' | Out-Null
    $process = Start-Process java -ArgumentList '-jar', $Jar -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput 'logs\smartgeo.log' -RedirectStandardError 'logs\smartgeo-error.log'
    $process.Id | Set-Content $PidFile
    Write-Host '    Démarrage en cours' -NoNewline
    for ($i = 0; $i -lt 60; $i++) {
        Start-Sleep -Seconds 3
        Write-Host '.' -NoNewline
        try {
            Invoke-WebRequest "$Url/login" -UseBasicParsing -TimeoutSec 3 | Out-Null
            Write-Host ''
            Ok "SmartGeo répond : $Url"
            if ($script:AdminPassword) { Write-Host "    Compte administrateur : admin / $script:AdminPassword  (notez-le)" -ForegroundColor Yellow }
            Write-Host '    Accès depuis l''appli en 4G : cloudflared tunnel --url http://localhost:8080' -ForegroundColor Gray
            Write-Host '    Journaux : logs\smartgeo.log   Arrêt : .\deploy.ps1 stop' -ForegroundColor Gray
            return
        } catch {
            if ($process.HasExited) { break }
        }
    }
    Write-Host ''
    Fail 'Le serveur ne répond pas. Voir logs\smartgeo.log et logs\smartgeo-error.log'
}

# ---------- Démarrage automatique à l'ouverture de session + raccourci sur le Bureau ----------
function Register-AutoStart {
    Step 7 'Démarrage automatique'
    try {
        $arguments = "-NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File `"$PSScriptRoot\deploy.ps1`" start"
        $taskAction = New-ScheduledTaskAction -Execute 'powershell.exe' -Argument $arguments -WorkingDirectory $PSScriptRoot
        $trigger = New-ScheduledTaskTrigger -AtLogOn -User $env:USERNAME
        Register-ScheduledTask -TaskName 'SmartGeo' -Action $taskAction -Trigger $trigger -Description 'Démarre le serveur SmartGeo' -Force | Out-Null
        Ok "SmartGeo démarrera tout seul à chaque ouverture de session."
    } catch {
        Write-Host '    (non activé : relancez le script en administrateur pour le démarrage automatique)' -ForegroundColor Yellow
    }
    $desktop = [Environment]::GetFolderPath('Desktop')
    "[InternetShortcut]`r`nURL=$Url" | Set-Content -Path "$desktop\SmartGeo.url" -Encoding ascii
    Ok 'Raccourci « SmartGeo » créé sur le Bureau.'
}

function Stop-Server {
    Step 1 'Arrêt de SmartGeo'
    if (Test-Path $PidFile) {
        Stop-Process -Id (Get-Content $PidFile) -ErrorAction SilentlyContinue
        Remove-Item $PidFile
        Ok 'SmartGeo arrêté (les données restent dans MySQL).'
    } else {
        Ok 'SmartGeo ne tournait pas (lancé par ce script).'
    }
}

function Backup-Database {
    Step 1 'Sauvegarde de la base'
    $dump = Find-MySqlTool 'mysqldump'
    foreach ($line in Get-Content '.env') {
        if ($line -match '^DB_PASSWORD=(.*)$') { $env:MYSQL_PWD = $Matches[1] }
    }
    New-Item -ItemType Directory -Force -Path 'backups' | Out-Null
    $file = "backups\smartgeo-$(Get-Date -Format 'yyyyMMdd-HHmmss').sql"
    $ErrorActionPreference = 'Continue'
    & $dump -u smartgeo --single-transaction --no-tablespaces -r $file smartgeo 2>$null
    $code = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    Remove-Item env:MYSQL_PWD -ErrorAction SilentlyContinue
    if ($code -ne 0) { Fail 'La sauvegarde a échoué.' }
    Ok "Sauvegarde : $file"
}

switch ($Action) {
    'install' {
        Test-Java; Test-MySql; Import-Env; Initialize-Database; Build-Server; Start-Server; Register-AutoStart
        Write-Host "`nInstallation terminée. Ouverture de SmartGeo dans le navigateur..." -ForegroundColor Green
        Start-Process $Url
    }
    'start'   { Test-Java; Import-Env; if (-not (Test-Path $Jar)) { Build-Server }; Start-Server }
    'stop'    { Stop-Server }
    'backup'  { Backup-Database }
}
