<#
  Checks and sets up a mod-development workspace. Run from the kit folder in Windows PowerShell:

      powershell -ExecutionPolicy Bypass -File .\setup-workspace.ps1            # check, then set up
      powershell -ExecutionPolicy Bypass -File .\setup-workspace.ps1 -Check     # report only, change nothing (alias -WhatIf)

  It:
    1. checks the tools you need: JDK 21, Python 3, git; and the optional ones: gh (GitHub CLI), ffmpeg;
    2. reads workspace.config.json (falls back to workspace.config.example.json; see that file for every setting);
    3. creates the workspace folders named in the config, and the archive and run folders;
    4. reports the game instance and mods folders (it never writes to them);
    5. runs `git init` in the kit folder and in each of your projects under mods\ that is not a repository yet (the template example-mod stays part of the kit repository);
    6. offers to decompile the jars in reference\jars (tools\decompile.ps1).

  With -Check nothing is created, initialised or downloaded. Nothing is ever deleted or moved.
  -Yes answers the questions with yes (for scripted runs).
#>
[CmdletBinding()]
param(
    [Alias('WhatIf')][switch]$Check,
    [switch]$Yes,
    [string]$Config
)
$ErrorActionPreference = 'Stop'
$WS = $PSScriptRoot

function Step($text) { Write-Host ''; Write-Host "== $text" -ForegroundColor Cyan }
function Note($text) { Write-Host "   $text" }
function Warn($text) { Write-Host "   ! $text" -ForegroundColor Yellow }
function Ask($text) {
    if ($Check) { return $false }
    if ($Yes) { return $true }
    return ((Read-Host "$text (y/N)") -match '^[yY]')
}
function Expand($p) {
    if ([string]::IsNullOrWhiteSpace($p)) { return '' }
    $e = [Environment]::ExpandEnvironmentVariables(($p -replace '/', '\'))
    # Also accept %HOME%-style tokens people copy from Unix habits.
    if ([System.IO.Path]::IsPathRooted($e)) { return $e }
    return (Join-Path $WS $e)
}
function Make($dir) {
    if (-not $dir) { return }
    if (Test-Path -LiteralPath $dir) { Note "exists:  $dir"; return }
    if ($Check) { Note "would create: $dir"; return }
    New-Item -ItemType Directory -Force $dir | Out-Null
    Note "created: $dir"
}

if ($Check) { Write-Host 'Check mode: nothing will be created, initialised or downloaded.' -ForegroundColor Green }

# ------------------------------------------------------------------ 1. tools
Step 'Tools'
$problems = 0
# Java 21
$javaCmd = Get-Command java -ErrorAction SilentlyContinue
if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) { $javaCmd = Get-Item (Join-Path $env:JAVA_HOME 'bin\java.exe') }
if ($javaCmd) {
    $path = if ($javaCmd.PSObject.Properties['Source']) { $javaCmd.Source } else { $javaCmd.FullName }
    $prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    $ver = (& $path -version 2>&1 | Select-Object -First 1) -as [string]
    $ErrorActionPreference = $prev
    if ($ver -match '"(\d+)') {
        if ([int]$Matches[1] -ge 21) { Note "OK    java: $ver" }
        else { Warn "java is version $($Matches[1]); NeoForge 1.21.1 needs JDK 21 (Gradle can download one, but set JAVA_HOME for the decompiler)."; $problems++ }
    } else { Warn "could not read the java version: $ver" }
} else { Warn 'java not found. Install a JDK 21 (for example Eclipse Temurin 21) and set JAVA_HOME.'; $problems++ }
# Python 3
$py = Get-Command python -ErrorAction SilentlyContinue
if ($py) {
    $prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    $pv = (& python --version 2>&1) -as [string]
    $ErrorActionPreference = $prev
    if ($pv -match 'Python 3') { Note "OK    python: $pv" } else { Warn "python is not Python 3 ($pv)"; $problems++ }
} else { Warn 'python not found. Install Python 3 (the kit tools use only its standard library).'; $problems++ }
# git
if (Get-Command git -ErrorAction SilentlyContinue) { Note "OK    git: $((& git --version) -as [string])" }
else { Warn 'git not found. Install Git for Windows.'; $problems++ }
# optional
if (Get-Command gh -ErrorAction SilentlyContinue) { Note 'OK    gh (optional): found' } else { Note 'optional, not found: gh (GitHub CLI, for repos and releases)' }
if (Get-Command ffmpeg -ErrorAction SilentlyContinue) { Note 'OK    ffmpeg (optional): found' } else { Note 'optional, not found: ffmpeg (converts sound recordings to Ogg)' }

# ------------------------------------------------------------------ 2. config
Step 'Configuration'
$cfgPath = if ($Config) { $Config } else { Join-Path $WS 'workspace.config.json' }
if (-not (Test-Path -LiteralPath $cfgPath)) {
    $cfgPath = Join-Path $WS 'workspace.config.example.json'
    Warn 'workspace.config.json not found; using workspace.config.example.json. Copy it to workspace.config.json and edit it.'
}
$cfg = Get-Content -LiteralPath $cfgPath -Raw | ConvertFrom-Json
Note "config: $cfgPath"

# ------------------------------------------------------------------ 3. folders
Step 'Workspace folders'
foreach ($f in $cfg.folders) { Make (Expand $f) }
Make (Expand $cfg.archiveDir)
if ($cfg.runDirs) { foreach ($p in $cfg.runDirs.PSObject.Properties) { Make (Expand $p.Value) } }

# ------------------------------------------------------------------ 4. game instance
Step 'Game instance (read only)'
$instance = Expand $cfg.gameInstanceDir
$modsDir = if ($cfg.modsDir) { Expand $cfg.modsDir } elseif ($instance) { Join-Path $instance 'mods' } else { '' }
if (-not $instance) { Note 'gameInstanceDir is empty: set it in the config when you have an instance to test in.' }
elseif (-not (Test-Path -LiteralPath $instance)) { Warn "game instance not found: $instance" }
else { Note "instance: $instance" }
if ($modsDir) {
    if (Test-Path -LiteralPath $modsDir) { Note "mods folder: $modsDir ($((Get-ChildItem -LiteralPath $modsDir -Filter *.jar -File).Count) jars)" }
    else { Warn "mods folder not found: $modsDir" }
}

# ------------------------------------------------------------------ 5. git
Step 'Git repositories'
if (-not (Get-Command git -ErrorAction SilentlyContinue)) { Warn 'git missing: skipped.' }
else {
    $repos = @($WS)
    $modsRoot = Join-Path $WS 'mods'
    if (Test-Path -LiteralPath $modsRoot) {
        $only = @($cfg.modsToInit)
        Get-ChildItem -LiteralPath $modsRoot -Directory | Where-Object { $only.Count -eq 0 -or $only -contains $_.Name } |
            ForEach-Object { $repos += $_.FullName }
    }
    foreach ($r in $repos) {
        $label = if ($r -eq $WS) { '(kit folder)' } else { "mods\$(Split-Path -Leaf $r)" }
        # The shipped template stays part of the kit repository: as a nested repository it would break `git add -A` there.
        $tracked = ($r -ne $WS -and (Split-Path -Leaf $r) -eq 'example-mod')
        if ($tracked) { Note "part of the kit repository: $label" }
        elseif (Test-Path (Join-Path $r '.git')) { Note "repository: $label" }
        elseif ($Check) { Note "would git init: $label" }
        else { & git -C $r init -q -b main; Note "git init: $label" }
    }
}

# ------------------------------------------------------------------ 6. decompile
Step 'Reference sources'
$jarsDir = Expand $cfg.referenceJarsDir
$jarCount = if (Test-Path -LiteralPath $jarsDir) { (Get-ChildItem -LiteralPath $jarsDir -Recurse -File -Filter *.jar).Count } else { 0 }
Note "jars in reference: $jarCount ($jarsDir)"
if ($jarCount -gt 0 -and (Ask 'Decompile them now? It takes a few minutes and downloads Vineflower')) {
    & (Join-Path $WS 'tools\decompile.ps1') -Config $cfgPath
} else { Note 'Later: powershell -ExecutionPolicy Bypass -File .\tools\decompile.ps1' }

Step 'Done'
if ($problems -gt 0) { Warn "$problems required tool(s) missing or too old (see above)." } else { Note 'All required tools found.' }
if ($Check) { Note 'Check mode: nothing was changed.' }
