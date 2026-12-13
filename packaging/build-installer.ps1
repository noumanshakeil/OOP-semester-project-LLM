# Build QuizSecureX on Windows without writing to C: or the user profile.
# Prerequisites are portable JDK 17+, Maven, and WiX 3 on another drive.
# Example:
#   powershell -ExecutionPolicy Bypass -File packaging\build-installer.ps1 `
#     -BuildRoot D:\dev\qsx-build `
#     -JavaHome D:\tools\jdk-21 `
#     -MavenHome D:\tools\apache-maven-3.9.9 `
#     -WixBin D:\tools\wix314

param(
    [string]$BuildRoot,
    [string]$JavaHome,
    [string]$MavenHome,
    [string]$WixBin
)

$ErrorActionPreference = "Stop"
$UpgradeUuid = "6f1e2d3c-4b5a-4968-8c7d-1a2b3c4d5e6f"

function Write-Hint {
    param([string]$Title, [string]$Body)
    Write-Host ""
    Write-Host $Title -ForegroundColor Yellow
    Write-Host $Body
}

function Test-AllowedPath {
    param([string]$Path)
    if ([string]::IsNullOrWhiteSpace($Path)) { return $false }
    $full = [System.IO.Path]::GetFullPath($Path)
    $root = [System.IO.Path]::GetPathRoot($full)
    if ($root -match '^[Cc]:\\') { return $false }
    foreach ($blocked in @($env:USERPROFILE, $env:ProgramFiles, ${env:ProgramFiles(x86)})) {
        if (-not [string]::IsNullOrWhiteSpace($blocked) -and
            $full.StartsWith($blocked, [System.StringComparison]::OrdinalIgnoreCase)) {
            return $false
        }
    }
    return $true
}

function Assert-Allowed {
    param([string]$Path, [string]$Label)
    if (-not (Test-AllowedPath $Path)) {
        throw "$Label is '$Path'. This script does not write to C:, %USERPROFILE%, or Program Files. Pass a path on the repo drive, for example D:\dev\qsx-build."
    }
}

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
if ([string]::IsNullOrWhiteSpace($BuildRoot)) {
    $drive = [System.IO.Path]::GetPathRoot($RepoRoot)
    if ($drive -match '^[Cc]:\\') {
        throw "The checkout is on C:. Re-run with -BuildRoot on another drive, for example -BuildRoot D:\dev\qsx-build. Nothing is written to C:."
    }
    $BuildRoot = Join-Path $drive "dev\qsx-build"
}
$BuildRoot = [System.IO.Path]::GetFullPath($BuildRoot)
Assert-Allowed $BuildRoot "BuildRoot"
if ($BuildRoot -match '\s') {
    throw "BuildRoot must not contain spaces ($BuildRoot). Use a path such as D:\dev\qsx-build so Maven and jpackage keep a single argument."
}

function Resolve-ToolRoot {
    param([string]$Explicit, [string]$EnvValue, [string]$Label, [string]$Example)
    if (-not [string]::IsNullOrWhiteSpace($Explicit)) {
        Assert-Allowed $Explicit $Label
        return [System.IO.Path]::GetFullPath($Explicit)
    }
    if (-not [string]::IsNullOrWhiteSpace($EnvValue) -and (Test-AllowedPath $EnvValue)) {
        return [System.IO.Path]::GetFullPath($EnvValue)
    }
    Write-Hint "Missing $Label" $Example
    throw "$Label was not provided, or the value on PATH / the environment is under C:, Program Files, or the user profile."
}

$JavaHome = Resolve-ToolRoot $JavaHome $env:JAVA_HOME "JDK" @"
Install a portable Temurin JDK 17 or newer on this drive (21 is a good match for WiX 3).
Re-run with -JavaHome D:\tools\jdk-21
jpackage.exe must exist in that folder's bin directory.
"@
$MavenHome = Resolve-ToolRoot $MavenHome $env:MAVEN_HOME "Maven" @"
Install a portable Apache Maven on this drive.
Re-run with -MavenHome D:\tools\apache-maven-3.9.9
"@
$WixBin = Resolve-ToolRoot $WixBin $env:WIX "WiX 3" @"
jpackage on JDK 17-21 needs WiX 3 (candle.exe and light.exe), not WiX 4.
Download the WiX 3.14 binaries zip and re-run with -WixBin D:\tools\wix314
https://github.com/wixtoolset/wix3/releases/download/wix3141rtm/wix314-binaries.zip
"@

$java = Join-Path $JavaHome "bin\java.exe"
$jpackage = Join-Path $JavaHome "bin\jpackage.exe"
$mvn = Join-Path $MavenHome "bin\mvn.cmd"
$candle = Join-Path $WixBin "candle.exe"
$light = Join-Path $WixBin "light.exe"
foreach ($tool in @($java, $jpackage, $mvn, $candle, $light)) {
    if (-not (Test-Path -LiteralPath $tool)) {
        throw "Required tool not found: $tool"
    }
}

$preference = $ErrorActionPreference
$ErrorActionPreference = "Continue"
$versionText = & $java -version 2>&1 | Out-String
$ErrorActionPreference = $preference
if ($versionText -notmatch 'version "(\d+)') {
    throw "Could not read the JDK version from $java"
}
$major = [int]$Matches[1]
if ($major -lt 17) {
    throw "JDK $major is too old. Use JDK 17 or newer. JDK 21 with WiX 3 is the combination this script expects."
}

$pom = Join-Path $RepoRoot "pom.xml"
[xml]$xml = Get-Content -LiteralPath $pom
$ns = New-Object System.Xml.XmlNamespaceManager($xml.NameTable)
$ns.AddNamespace("m", "http://maven.apache.org/POM/4.0.0")
$version = $xml.SelectSingleNode("/m:project/m:version", $ns).InnerText
if ([string]::IsNullOrWhiteSpace($version)) { throw "No version in pom.xml" }
$appVersion = ($version -replace '-.*$', '')
if ($appVersion -notmatch '^\d+(\.\d+){0,3}$') {
    throw "pom version '$version' is not a numeric jpackage app version. Use a version such as 1.0.1."
}

$tmp = Join-Path $BuildRoot "tmp"
$m2 = Join-Path $BuildRoot "m2"
$fakeHome = Join-Path $BuildRoot "home"
$jtmp = Join-Path $BuildRoot "jpackage-tmp"
$out = Join-Path $BuildRoot "dist-installer"
$imageRoot = Join-Path $BuildRoot "app-image"
$inputDir = Join-Path $BuildRoot "jpackage-input"
foreach ($dir in @($tmp, $m2, $fakeHome, $jtmp, $out, $imageRoot, $inputDir,
        (Join-Path $fakeHome "AppData\Roaming"), (Join-Path $fakeHome "AppData\Local"))) {
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
}
Get-ChildItem $inputDir -ErrorAction SilentlyContinue | Remove-Item -Force
Get-ChildItem $jtmp -ErrorAction SilentlyContinue | Remove-Item -Recurse -Force

$saved = @{
    TEMP = $env:TEMP
    TMP = $env:TMP
    USERPROFILE = $env:USERPROFILE
    APPDATA = $env:APPDATA
    LOCALAPPDATA = $env:LOCALAPPDATA
    HOME = $env:HOME
    PATH = $env:PATH
    JAVA_HOME = $env:JAVA_HOME
}
$env:TEMP = $tmp
$env:TMP = $tmp
$env:USERPROFILE = $fakeHome
$env:APPDATA = Join-Path $fakeHome "AppData\Roaming"
$env:LOCALAPPDATA = Join-Path $fakeHome "AppData\Local"
$env:HOME = $fakeHome
$env:JAVA_HOME = $JavaHome
$env:PATH = "$WixBin;$JavaHome\bin;$MavenHome\bin;" + $env:PATH

try {
    $repoTarget = Join-Path $RepoRoot "target"
    Write-Host "Maven package (tests on) -> $repoTarget"
    & $mvn -B clean package `
        "-Dmaven.repo.local=$m2" `
        "-Duser.home=$fakeHome" `
        "-Djava.io.tmpdir=$tmp" `
        "-DargLine=-Djava.io.tmpdir=$tmp" `
        -f $pom
    if ($LASTEXITCODE -ne 0) { throw "Maven failed with exit code $LASTEXITCODE" }

    $jar = Join-Path $repoTarget "quizsecurex.jar"
    if (-not (Test-Path -LiteralPath $jar)) { throw "Shaded jar not found at $jar" }
    Copy-Item -LiteralPath $jar -Destination (Join-Path $inputDir "quizsecurex.jar")
    $icon = Join-Path $RepoRoot "packaging\quizsecurex.ico"

    $common = @(
        "--name", "QuizSecureX",
        "--app-version", $appVersion,
        "--vendor", "QuizSecureX",
        "--description", "CS-353 secure desktop quiz",
        "--input", $inputDir,
        "--temp", $jtmp,
        "--main-jar", "quizsecurex.jar",
        "--main-class", "main.app.Launcher",
        "--icon", $icon
    )

    Write-Host "jpackage exe -> $out"
    & $jpackage @common `
        --type exe `
        --dest $out `
        --win-menu `
        --win-shortcut `
        --win-menu-group "QuizSecureX" `
        --win-per-user-install `
        --win-upgrade-uuid $UpgradeUuid
    if ($LASTEXITCODE -ne 0) { throw "jpackage exe failed with exit code $LASTEXITCODE" }

    $produced = Get-ChildItem -LiteralPath $out -Filter "QuizSecureX-*.exe" | Select-Object -First 1
    if (-not $produced) { throw "jpackage did not write an exe in $out" }
    $setup = Join-Path $out ("QuizSecureX-Setup-" + $version + ".exe")
    if ($produced.FullName -ne $setup) {
        Move-Item -LiteralPath $produced.FullName -Destination $setup -Force
    }

    if (Test-Path -LiteralPath $jtmp) {
        Remove-Item -LiteralPath $jtmp -Recurse -Force
    }
    New-Item -ItemType Directory -Force -Path $jtmp | Out-Null

    # jpackage refuses to overwrite an existing application directory.
    # Delete only <BuildRoot>\app-image\QuizSecureX, never a sibling or a parent.
    $rootFull = $BuildRoot.TrimEnd('\')
    $staleImage = [System.IO.Path]::GetFullPath((Join-Path (Join-Path $rootFull "app-image") "QuizSecureX"))
    $insideRoot = $staleImage.StartsWith($rootFull + '\', [System.StringComparison]::OrdinalIgnoreCase)
    $leaf = [System.IO.Path]::GetFileName($staleImage)
    $parentName = [System.IO.Path]::GetFileName([System.IO.Path]::GetDirectoryName($staleImage))
    if (-not $insideRoot -or $leaf -ne "QuizSecureX" -or $parentName -ne "app-image") {
        throw "Refusing to delete '$staleImage'. Only <BuildRoot>\app-image\QuizSecureX may be removed."
    }
    Assert-Allowed $staleImage "app-image"
    if (Test-Path -LiteralPath $staleImage) {
        Write-Host "Removing previous app-image $staleImage"
        Remove-Item -LiteralPath $staleImage -Recurse -Force
    }

    Write-Host "jpackage app-image -> $imageRoot"
    & $jpackage @common --type app-image --dest $imageRoot
    if ($LASTEXITCODE -ne 0) { throw "jpackage app-image failed with exit code $LASTEXITCODE" }
    $zip = Join-Path $out ("QuizSecureX-" + $version + "-windows.zip")
    if (Test-Path -LiteralPath $zip) { Remove-Item -LiteralPath $zip -Force }
    Compress-Archive -Path (Join-Path $imageRoot "QuizSecureX") -DestinationPath $zip

    Write-Host ""
    Write-Host "Installer: $setup"
    Write-Host "Portable:  $zip"
    Write-Host "The installer is not code-signed. Windows SmartScreen will warn: More info, then Run anyway."
    Write-Host "App data stays in %USERPROFILE%\.quizsecurex when the installed app runs. This build did not write there."
}
finally {
    $env:TEMP = $saved.TEMP
    $env:TMP = $saved.TMP
    $env:USERPROFILE = $saved.USERPROFILE
    $env:APPDATA = $saved.APPDATA
    $env:LOCALAPPDATA = $saved.LOCALAPPDATA
    $env:HOME = $saved.HOME
    $env:PATH = $saved.PATH
    $env:JAVA_HOME = $saved.JAVA_HOME
}
