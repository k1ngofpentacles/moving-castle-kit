<#
  Decompiles jars into readable Java sources (Vineflower) and unpacks their resources.
  Safe to re-run: a jar that already has output is skipped (delete its folder to redo it).
  Needs Java 21 on PATH (or JAVA_HOME). Downloads Vineflower from its official GitHub release on first run into
  <output>\..\tools; the kit never ships it.

  Input and output come from parameters, or else from workspace.config.json (referenceJarsDir, referenceSrcDir,
  referenceUnpackedDir, vineflowerVersion), or else from the defaults below.

    .\tools\decompile.ps1                                   # everything in reference\jars
    .\tools\decompile.ps1 -Jars C:\path\a.jar,C:\path\b.jar # just these
    .\tools\decompile.ps1 -JarsDir D:\jars -OutDir D:\src

  Everything decompiled is for reading only. Much of it is All Rights Reserved: never copy it into a repo.
#>
param(
    [string[]]$Jars,
    [string]$JarsDir,
    [string]$OutDir,
    [string]$UnpackedDir,
    [string]$VineflowerVersion,
    [string]$Config
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem

$kit = Split-Path -Parent $PSScriptRoot
function Resolve-Cfg($p, $default) {
    if ([string]::IsNullOrWhiteSpace($p)) { $p = $default }
    $e = [Environment]::ExpandEnvironmentVariables(($p -replace '/', '\'))
    if ([System.IO.Path]::IsPathRooted($e)) { return $e }
    return (Join-Path $kit $e)
}

$cfg = $null
$cfgPath = if ($Config) { $Config } else { Join-Path $kit 'workspace.config.json' }
if (Test-Path -LiteralPath $cfgPath) { $cfg = Get-Content -LiteralPath $cfgPath -Raw | ConvertFrom-Json }
function FromCfg($name) { if ($cfg -and $cfg.PSObject.Properties[$name]) { return [string]$cfg.$name } return '' }

if (-not $JarsDir)           { $JarsDir = FromCfg 'referenceJarsDir' }
if (-not $OutDir)            { $OutDir = FromCfg 'referenceSrcDir' }
if (-not $UnpackedDir)       { $UnpackedDir = FromCfg 'referenceUnpackedDir' }
if (-not $VineflowerVersion) { $VineflowerVersion = FromCfg 'vineflowerVersion' }
if (-not $VineflowerVersion) { $VineflowerVersion = '1.10.1' }

$jarsDir  = Resolve-Cfg $JarsDir 'reference/jars'
$srcDir   = Resolve-Cfg $OutDir 'reference/src'
$unpacked = Resolve-Cfg $UnpackedDir 'reference/unpacked'
$toolDir  = Join-Path (Split-Path -Parent $srcDir) 'tools'
New-Item -ItemType Directory -Force $srcDir, $unpacked, $toolDir | Out-Null

$java = 'java'
if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) { $java = Join-Path $env:JAVA_HOME 'bin\java.exe' }

$vf = Join-Path $toolDir "vineflower-$VineflowerVersion.jar"
if (-not (Test-Path $vf)) {
    $url = "https://github.com/Vineflower/vineflower/releases/download/$VineflowerVersion/vineflower-$VineflowerVersion.jar"
    Write-Host "Downloading Vineflower $VineflowerVersion from $url"
    Invoke-WebRequest -Uri $url -OutFile $vf -UseBasicParsing
}

if ($Jars) { $list = $Jars | ForEach-Object { Get-Item -LiteralPath $_ } }
else {
    if (-not (Test-Path -LiteralPath $jarsDir)) { throw "No jar folder at $jarsDir. Pass -Jars or -JarsDir, or set referenceJarsDir in workspace.config.json." }
    $list = Get-ChildItem -LiteralPath $jarsDir -Recurse -File | Where-Object { $_.Extension -eq '.jar' }
}

foreach ($jar in $list) {
    $name = $jar.BaseName

    $res = Join-Path $unpacked $name
    if (-not (Test-Path $res)) {
        Write-Host "Unpacking $name"
        [System.IO.Compression.ZipFile]::ExtractToDirectory($jar.FullName, $res)
    }

    $out = Join-Path $srcDir $name
    if (Test-Path $out) { Write-Host "Skipping $name (already decompiled)"; continue }
    New-Item -ItemType Directory -Force $out | Out-Null
    Write-Host "Decompiling $name"
    & $java -jar $vf -dgs=1 -rsy=1 -log=WARN $jar.FullName $out
    if ($LASTEXITCODE -ne 0) { Write-Warning "Vineflower failed on $name (exit $LASTEXITCODE)"; continue }

    # Depending on the Vineflower version, an archive input is written as a source jar inside $out: unpack it.
    Get-ChildItem -LiteralPath $out -File | Where-Object { $_.Extension -in '.jar', '.zip' } | ForEach-Object {
        [System.IO.Compression.ZipFile]::ExtractToDirectory($_.FullName, $out)
        Remove-Item -LiteralPath $_.FullName
    }
}
Write-Host "Done. Sources: $srcDir   Resources: $unpacked"
