<#
.SYNOPSIS
    Gera o aplicativo Windows do IPBox Model Converter (portátil + instalador opcional).

.DESCRIPTION
    1. Compila e testa o projeto com Maven (mvn clean verify).
    2. Cria um runtime Java mínimo com jlink (somente os módulos necessários).
    3. Cria o aplicativo com jpackage (EXE próprio, ícone, sem janela de console).
    4. Organiza tudo em dist\:
         dist\portable\IPBoxModelConverter.exe (+ app\ e runtime\)
         dist\IPBoxModelConverter-Portable.zip
         dist\installer\IPBoxModelConverter-Setup.exe   (somente se o WiX Toolset estiver instalado)

    Requisitos: JDK 25+ (com jpackage/jlink) e Maven 3.9+. O script procura ambos em JAVA_HOME/PATH
    e também nas pastas do NetBeans. O WiX Toolset (v3, ou v4+ via "wix.exe") é necessário apenas
    para gerar o instalador.

.PARAMETER SkipTests
    Não executa os testes automatizados.

.PARAMETER NoInstaller
    Não tenta gerar o instalador, mesmo que o WiX esteja disponível.

.PARAMETER InstallerType
    exe (padrão) ou msi.

.PARAMETER SmokeTest
    Ao final, abre o EXE gerado por alguns segundos para confirmar que ele inicia corretamente.

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File .\build-dist.ps1 -SmokeTest
#>
[CmdletBinding()]
param(
    [switch]$SkipTests,
    [switch]$NoInstaller,
    [ValidateSet('exe', 'msi')][string]$InstallerType = 'exe',
    [switch]$SmokeTest
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

# ----------------------------------------------------------------------------- configuração
$AppName      = 'IPBoxModelConverter'
$DisplayName  = 'IPBox Model Converter'
$Vendor       = 'IPBox Model Converter'
$Description  = 'Converte o CSV do IPBox para o formato do arquivo-modelo'
$MainClass    = 'br.com.ipboxmodelconverter.IPBoxModelConverterApp'
# GUID fixo: permite que novas versões do instalador atualizem a anterior.
$UpgradeUuid  = '6f4f6c1e-2b0d-4c55-9a51-3a3f1d0b7c21'
# Módulos detectados pelo jdeps + charsets (CP850), dados de localidade (pt-BR) e acessibilidade.
$ExtraModules = @('jdk.charsets', 'jdk.localedata', 'jdk.accessibility')
$JavaOptions  = @(
    '--enable-native-access=ALL-UNNAMED',
    '-Xms16m',
    '-Xmx512m',
    '-XX:+UseSerialGC',
    '-Dfile.encoding=UTF-8',
    '-Dsun.stdout.encoding=UTF-8'
)

$Root      = $PSScriptRoot
$Target    = Join-Path $Root 'target'
$Dist      = Join-Path $Root 'dist'
$Work      = Join-Path $Target 'dist-work'
$Icon      = Join-Path $Root 'packaging\windows\IPBoxModelConverter.ico'

function Write-Step([string]$text) { Write-Host ""; Write-Host "==> $text" -ForegroundColor Cyan }
function Fail([string]$text) { Write-Host ""; Write-Host "ERRO: $text" -ForegroundColor Red; exit 1 }

# Remove uma pasta com novas tentativas (o antivírus pode bloquear um EXE recém-criado por alguns segundos).
function Remove-Directory([string]$path) {
    for ($attempt = 1; (Test-Path $path); $attempt++) {
        try { Remove-Item $path -Recurse -Force -ErrorAction Stop }
        catch {
            if ($attempt -ge 10) { Fail "Não foi possível remover '$path': $($_.Exception.Message)" }
            Start-Sleep -Seconds 1
        }
    }
}

function Invoke-Native {
    param([string]$Exe, [string[]]$Arguments)
    & $Exe @Arguments
    if ($LASTEXITCODE -ne 0) { Fail "$([IO.Path]::GetFileName($Exe)) terminou com código $LASTEXITCODE." }
}

# ----------------------------------------------------------------------------- localizar ferramentas
function Find-Jdk {
    $candidates = @()
    if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
    $javaCmd = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($javaCmd) { $candidates += (Split-Path (Split-Path $javaCmd.Source)) }
    $candidates += 'C:\Program Files\Apache NetBeans\jdk'
    foreach ($base in @("$env:LOCALAPPDATA\Programs\Eclipse Adoptium", 'C:\Program Files\Eclipse Adoptium',
                        'C:\Program Files\Java', 'C:\Program Files\Microsoft', 'C:\Program Files\Zulu')) {
        if (Test-Path $base) { $candidates += (Get-ChildItem $base -Directory | Sort-Object Name -Descending | ForEach-Object FullName) }
    }
    foreach ($jdkDir in $candidates | Select-Object -Unique) {
        $jpackage = Join-Path $jdkDir 'bin\jpackage.exe'
        $release  = Join-Path $jdkDir 'release'
        if ((Test-Path $jpackage) -and (Test-Path $release)) {
            $line = Select-String -Path $release -Pattern '^JAVA_VERSION="(\d+)' | Select-Object -First 1
            if ($line -and [int]$line.Matches[0].Groups[1].Value -ge 25) { return $jdkDir }
        }
    }
    return $null
}

function Find-Maven {
    $mvn = Get-Command mvn.cmd -ErrorAction SilentlyContinue
    if ($mvn) { return $mvn.Source }
    foreach ($dir in @($env:MAVEN_HOME, $env:M2_HOME, 'C:\Program Files\Apache NetBeans\java\maven')) {
        if ($dir -and (Test-Path (Join-Path $dir 'bin\mvn.cmd'))) { return (Join-Path $dir 'bin\mvn.cmd') }
    }
    return $null
}

function Find-Wix {
    # WiX v4+ (wix.exe) ou WiX v3 (candle.exe + light.exe)
    $wix = Get-Command wix.exe -ErrorAction SilentlyContinue
    if ($wix) { return (Split-Path $wix.Source) }
    $candle = Get-Command candle.exe -ErrorAction SilentlyContinue
    if ($candle) { return (Split-Path $candle.Source) }
    $dirs = @()
    if ($env:WIX) { $dirs += (Join-Path $env:WIX 'bin') }
    $dirs += Get-ChildItem 'C:\Program Files (x86)', 'C:\Program Files' -Directory -Filter 'WiX Toolset*' -ErrorAction SilentlyContinue |
             ForEach-Object { Join-Path $_.FullName 'bin' }
    $dirs += Join-Path $env:USERPROFILE '.dotnet\tools'
    foreach ($d in $dirs) {
        if ((Test-Path (Join-Path $d 'candle.exe')) -or (Test-Path (Join-Path $d 'wix.exe'))) { return $d }
    }
    return $null
}

Write-Step 'Localizando ferramentas'
$JdkHome = Find-Jdk
if (-not $JdkHome) { Fail 'JDK 25 ou superior com jpackage não encontrado. Instale o JDK 25 (ex.: Eclipse Temurin) ou defina JAVA_HOME.' }
$Mvn = Find-Maven
if (-not $Mvn) { Fail 'Maven não encontrado. Instale o Maven 3.9+ ou defina MAVEN_HOME.' }
$env:JAVA_HOME = $JdkHome
$env:Path = "$JdkHome\bin;$env:Path"
$Jpackage = Join-Path $JdkHome 'bin\jpackage.exe'
$Jlink    = Join-Path $JdkHome 'bin\jlink.exe'
$Jdeps    = Join-Path $JdkHome 'bin\jdeps.exe'
Write-Host "JDK:   $JdkHome"
Write-Host "Maven: $Mvn"

# ----------------------------------------------------------------------------- versão do projeto
[xml]$pom = Get-Content (Join-Path $Root 'pom.xml') -Raw -Encoding UTF8
$Version  = $pom.project.version
$Artifact = $pom.project.artifactId
if ($Version -notmatch '^\d+(\.\d+){0,2}$') { Fail "Versão '$Version' inválida para o jpackage (use apenas números, ex.: 2.0.0)." }
$Jar = "$Artifact-$Version.jar"
Write-Host "Versão: $Version"

# ----------------------------------------------------------------------------- 1. Maven
Write-Step '1/5 Compilando e testando com Maven'
Remove-Directory $Work
$mvnArgs = @('-B', '-f', (Join-Path $Root 'pom.xml'), 'clean', 'verify')
if ($SkipTests) { $mvnArgs += '-DskipTests' }
Invoke-Native $Mvn $mvnArgs
if (-not (Test-Path (Join-Path $Target $Jar))) { Fail "JAR não encontrado: $Jar" }

# ----------------------------------------------------------------------------- 2. preparar entrada
Write-Step '2/5 Preparando arquivos do aplicativo'
Remove-Directory $Work
$InputDir = Join-Path $Work 'input'
New-Item -ItemType Directory -Force (Join-Path $InputDir 'lib') | Out-Null
Copy-Item (Join-Path $Target $Jar) $InputDir
Copy-Item (Join-Path $Target 'lib\*.jar') (Join-Path $InputDir 'lib')

# ----------------------------------------------------------------------------- 3. jlink
Write-Step '3/5 Criando runtime Java mínimo (jlink)'
$deps = & $Jdeps --multi-release $pom.project.properties.'java.release' --ignore-missing-deps --print-module-deps `
        --class-path (Join-Path $InputDir 'lib\*') (Join-Path $InputDir $Jar) 2>$null | Select-Object -Last 1
if ($LASTEXITCODE -ne 0 -or -not $deps) { Fail 'jdeps não conseguiu calcular os módulos.' }
$modules = (($deps.Trim() -split ',') + $ExtraModules | Sort-Object -Unique) -join ','
Write-Host "Módulos: $modules"
$Runtime = Join-Path $Work 'runtime'
Invoke-Native $Jlink @('--add-modules', $modules, '--output', $Runtime, '--strip-debug', '--no-header-files',
                      '--no-man-pages', '--compress=zip-9', '--include-locales=pt,pt-BR,en',
                      '--generate-cds-archive')

# ----------------------------------------------------------------------------- 4. jpackage (portátil)
Write-Step '4/5 Criando o aplicativo (jpackage)'
$ImageOut = Join-Path $Work 'image'
$common = @(
    '--name', $AppName,
    '--app-version', $Version,
    '--vendor', $Vendor,
    '--description', $Description,
    '--copyright', "Copyright (c) $((Get-Date).Year) $Vendor",
    '--icon', $Icon
)
$imageArgs = @('--type', 'app-image', '--dest', $ImageOut, '--input', $InputDir, '--main-jar', $Jar,
               '--main-class', $MainClass, '--runtime-image', $Runtime) + $common
foreach ($opt in $JavaOptions) { $imageArgs += @('--java-options', $opt) }
Invoke-Native $Jpackage $imageArgs

$Portable = Join-Path $Dist 'portable'
$Zip      = Join-Path $Dist "$AppName-Portable.zip"
$InstallerDir = Join-Path $Dist 'installer'
Remove-Directory $Portable
if (Test-Path $Zip) { Remove-Item $Zip -Force }
New-Item -ItemType Directory -Force $Dist | Out-Null
Move-Item (Join-Path $ImageOut $AppName) $Portable
$Exe = Join-Path $Portable "$AppName.exe"
if (-not (Test-Path $Exe)) { Fail "EXE não encontrado em $Exe" }

# Zip com uma pasta raiz "IPBoxModelConverter" para facilitar a extração.
$zipStage = Join-Path $Work 'zip'
New-Item -ItemType Directory -Force $zipStage | Out-Null
Copy-Item $Portable (Join-Path $zipStage $AppName) -Recurse
Compress-Archive -Path (Join-Path $zipStage $AppName) -DestinationPath $Zip -CompressionLevel Optimal

# ----------------------------------------------------------------------------- 5. instalador
Write-Step '5/5 Instalador'
$Installer = $null
if ($NoInstaller) {
    Write-Host 'Ignorado (-NoInstaller).'
} else {
    $wixDir = Find-Wix
    if (-not $wixDir) {
        Write-Host 'WiX Toolset não encontrado: o instalador não foi gerado.' -ForegroundColor Yellow
        Write-Host 'Para gerá-lo, instale o WiX Toolset (https://wixtoolset.org) e execute este script novamente.' -ForegroundColor Yellow
    } else {
        $env:Path = "$wixDir;$env:Path"
        Remove-Directory $InstallerDir
        $pkgOut = Join-Path $Work 'installer'
        $installerArgs = @('--type', $InstallerType, '--dest', $pkgOut, '--app-image', $Portable,
                           '--win-menu', '--win-menu-group', $DisplayName, '--win-shortcut', '--win-shortcut-prompt',
                           '--win-dir-chooser', '--win-per-user-install', '--win-upgrade-uuid', $UpgradeUuid) + $common
        Invoke-Native $Jpackage $installerArgs
        $built = Get-ChildItem $pkgOut -Filter "*.$InstallerType" | Select-Object -First 1
        if (-not $built) { Fail 'O jpackage não gerou o instalador.' }
        New-Item -ItemType Directory -Force $InstallerDir | Out-Null
        $Installer = Join-Path $InstallerDir "$AppName-Setup.$InstallerType"
        Move-Item $built.FullName $Installer -Force
    }
}

# ----------------------------------------------------------------------------- teste rápido
if ($SmokeTest) {
    Write-Step 'Teste de inicialização do EXE'
    # O launcher do jpackage inicia o aplicativo em um processo filho com o mesmo nome;
    # por isso a janela é procurada em todos os processos do aplicativo.
    $launcher = Start-Process -FilePath $Exe -PassThru
    $window = $null
    for ($i = 0; $i -lt 40 -and -not $window; $i++) {
        Start-Sleep -Milliseconds 500
        $window = Get-Process -Name $AppName -ErrorAction SilentlyContinue |
                  Where-Object { $_.MainWindowTitle -like "*$DisplayName*" } | Select-Object -First 1
        $launcher.Refresh()
        if ($launcher.HasExited -and -not $window) { break }
    }
    if (-not $window) {
        Get-Process -Name $AppName -ErrorAction SilentlyContinue | Stop-Process -Force
        Fail 'O aplicativo não abriu a janela principal. Veja os logs em %APPDATA%\IPBoxModelConverter\logs.'
    }
    Start-Sleep -Seconds 2
    $window.Refresh()
    Write-Host ("OK: janela '{0}' aberta em {1:N1} s. Memória: {2:N0} MB (working set), CPU na inicialização: {3:N1} s." -f `
        $window.MainWindowTitle, ($i * 0.5), ($window.WorkingSet64 / 1MB), $window.CPU) -ForegroundColor Green
    $null = $window.CloseMainWindow()
    $closed = $launcher.WaitForExit(15000)
    $left = @(Get-Process -Name $AppName -ErrorAction SilentlyContinue | Where-Object { $_.Path -eq $Exe })
    if (-not $closed -or $left.Count -gt 0) {
        $left | Stop-Process -Force
        Fail 'O aplicativo não encerrou corretamente ao fechar a janela.'
    }
    Write-Host 'OK: aplicativo encerrado corretamente (nenhum processo restante).' -ForegroundColor Green
}

Remove-Item $Work -Recurse -Force -ErrorAction SilentlyContinue

# ----------------------------------------------------------------------------- resumo
function Format-Size([long]$bytes) { '{0:N1} MB' -f ($bytes / 1MB) }
$portableSize = (Get-ChildItem $Portable -Recurse -File | Measure-Object Length -Sum).Sum
Write-Host ''
Write-Host '============================================================' -ForegroundColor Green
Write-Host " $DisplayName $Version gerado com sucesso" -ForegroundColor Green
Write-Host '============================================================' -ForegroundColor Green
Write-Host "Executável:  $Exe"
Write-Host "Portátil:    $Portable ($(Format-Size $portableSize))"
Write-Host "ZIP:         $Zip ($(Format-Size (Get-Item $Zip).Length))"
if ($Installer) { Write-Host "Instalador:  $Installer ($(Format-Size (Get-Item $Installer).Length))" }
else { Write-Host 'Instalador:  não gerado' }
Write-Host ''
Write-Host 'Para distribuir a versão portátil, envie o ZIP (ou a pasta portable inteira, não apenas o EXE).'
