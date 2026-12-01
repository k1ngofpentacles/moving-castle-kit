<#
.SYNOPSIS
  Image helper for screenshot comparison (PowerShell 5.1 + System.Drawing, nothing else).

.DESCRIPTION
  powershell -File tools/img.ps1 crop  <in> <out> <x> <y> <w> <h> [-Zoom n]
      Cut a rectangle; -Zoom n enlarges it n times with nearest-neighbour (pixels stay square).
  powershell -File tools/img.ps1 pair  <ours> <reference> <out> [-Label a,b]
      The two images side by side at the same height with a thin gutter. Labels (optional) are drawn small in the
      top-left corner of each half. Contact sheets (names ending _strip) have different heights per side: those are
      not scaled, the shorter one is padded below (-NoScale does the same for any pair).
  powershell -File tools/img.ps1 pairs [<scriptName>] [-OursDir d] [-RefDir d] [-OutDir d]
      For every screenshot name present in BOTH the render harness's screenshots (ours) and the reference harness's
      screenshots (reference), as PNG stills and _strip.png sheets, write <name>.png (ours left, reference right) into
      the pairs folder, plus one contact sheet _all.png of the still pairs at reduced size (two pairs per row, name
      under each). The folders come from workspace.config.json: ours = runDirs.renderHarness/screenshots, reference =
      runDirs.referenceHarness/obfuscated/screenshots, pairs = runDirs.renderHarness/pairs; -OursDir, -RefDir and
      -OutDir override them. <scriptName> (optional) limits the names to the scenes listed in
      tools/render-harness/scenes/<scriptName>.json (a path to a .json also works). Prints every path written. The
      pairs folder is emptied of .png files first, so give it a folder that only holds generated pairs.

  powershell -File tools/img.ps1 info <png>
      Print size, alpha bounding box, mean and peak RGB (visible pixels) and mean and peak alpha. Match these between
      the original texture and ours before the first harness run.

  Paths may be relative to the current directory; run from the kit folder.
#>
param(
    [Parameter(Position = 0)][string]$Command,
    [Parameter(Position = 1)][string]$A1,
    [Parameter(Position = 2)][string]$A2,
    [Parameter(Position = 3)][string]$A3,
    [Parameter(Position = 4)][string]$A4,
    [Parameter(Position = 5)][string]$A5,
    [Parameter(Position = 6)][string]$A6,
    [int]$Zoom = 1,
    [string]$Label = '',
    [string]$OursDir = '',
    [string]$RefDir = '',
    [string]$OutDir = '',
    [switch]$NoScale
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

function Resolve-Out([string]$p) {
    if (-not [System.IO.Path]::IsPathRooted($p)) { $p = Join-Path (Get-Location).Path $p }
    $dir = Split-Path -Parent $p
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir -Force | Out-Null }
    return $p
}
function Resolve-In([string]$p) {
    if (-not [System.IO.Path]::IsPathRooted($p)) { $p = Join-Path (Get-Location).Path $p }
    if (-not (Test-Path $p)) { throw "not found: $p" }
    return $p
}
# Load through a stream copy so the file is not locked afterwards.
function Load-Bitmap([string]$p) {
    $img = [System.Drawing.Image]::FromFile($p)
    try { $bmp = New-Object System.Drawing.Bitmap($img) } finally { $img.Dispose() }
    return $bmp
}
function New-Canvas([int]$w, [int]$h) {
    $bmp = New-Object System.Drawing.Bitmap($w, $h, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.Clear([System.Drawing.Color]::FromArgb(255, 24, 24, 28))
    return @($bmp, $g)
}
function Draw-Scaled($g, $src, [int]$x, [int]$y, [int]$w, [int]$h, [bool]$smooth) {
    if ($smooth) {
        $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    } else {
        $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::NearestNeighbor
        $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::Half
    }
    $g.DrawImage($src, (New-Object System.Drawing.Rectangle($x, $y, $w, $h)), 0, 0, $src.Width, $src.Height, [System.Drawing.GraphicsUnit]::Pixel)
}
function Draw-Label($g, [string]$text, [int]$x, [int]$y) {
    if (-not $text) { return }
    $font = New-Object System.Drawing.Font('Consolas', 11, [System.Drawing.FontStyle]::Bold)
    $size = $g.MeasureString($text, $font)
    $g.FillRectangle((New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(170, 0, 0, 0))), $x, $y, [int]$size.Width, [int]$size.Height)
    $g.DrawString($text, $font, [System.Drawing.Brushes]::White, $x, $y)
    $font.Dispose()
}
function Save-Png($bmp, [string]$out) {
    $bmp.Save($out, [System.Drawing.Imaging.ImageFormat]::Png)
}

function Do-Crop([string]$in, [string]$out, [int]$x, [int]$y, [int]$w, [int]$h, [int]$zoom) {
    $src = Load-Bitmap (Resolve-In $in)
    try {
        if ($x -lt 0 -or $y -lt 0 -or $w -lt 1 -or $h -lt 1 -or ($x + $w) -gt $src.Width -or ($y + $h) -gt $src.Height) {
            throw "crop $x,$y ${w}x$h is outside the $($src.Width)x$($src.Height) image"
        }
        if ($zoom -lt 1) { $zoom = 1 }
        $c = New-Canvas ($w * $zoom) ($h * $zoom)
        $bmp = $c[0]; $g = $c[1]
        $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::NearestNeighbor
        $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::Half
        $g.DrawImage($src, ([System.Drawing.Rectangle]::new(0, 0, ($w * $zoom), ($h * $zoom))), $x, $y, $w, $h, [System.Drawing.GraphicsUnit]::Pixel)
        $g.Dispose()
        $o = Resolve-Out $out
        Save-Png $bmp $o
        $bmp.Dispose()
        return $o
    } finally { $src.Dispose() }
}

function Do-Pair([string]$ours, [string]$ref, [string]$out, [string]$label, [bool]$noScale) {
    $a = Load-Bitmap (Resolve-In $ours)
    $b = Load-Bitmap (Resolve-In $ref)
    try {
        $names = @('', '')
        if ($label) { $parts = $label.Split(','); $names[0] = $parts[0].Trim(); if ($parts.Count -gt 1) { $names[1] = $parts[1].Trim() } }
        $gutter = 6
        if ($noScale) {
            $wa = $a.Width; $ha = $a.Height; $wb = $b.Width; $hb = $b.Height
            $H = [Math]::Max($ha, $hb)
        } else {
            $H = [Math]::Max($a.Height, $b.Height)
            $wa = [int][Math]::Round($a.Width * $H / $a.Height); $ha = $H
            $wb = [int][Math]::Round($b.Width * $H / $b.Height); $hb = $H
        }
        $c = New-Canvas ($wa + $gutter + $wb) $H
        $bmp = $c[0]; $g = $c[1]
        $smooth = (-not $noScale)
        Draw-Scaled $g $a 0 0 $wa $ha ($smooth -and $ha -ne $a.Height)
        Draw-Scaled $g $b ($wa + $gutter) 0 $wb $hb ($smooth -and $hb -ne $b.Height)
        Draw-Label $g $names[0] 2 2
        Draw-Label $g $names[1] ($wa + $gutter + 2) 2
        $g.Dispose()
        $o = Resolve-Out $out
        Save-Png $bmp $o
        $bmp.Dispose()
        return $o
    } finally { $a.Dispose(); $b.Dispose() }
}

$KitRoot = Split-Path -Parent $PSScriptRoot

# A run dir from workspace.config.json (runDirs.<name>), env vars expanded, relative paths against the kit folder.
function Get-RunDir([string]$name) {
    $cfgPath = Join-Path $KitRoot 'workspace.config.json'
    if (-not (Test-Path $cfgPath)) { $cfgPath = Join-Path $KitRoot 'workspace.config.example.json' }
    if (-not (Test-Path $cfgPath)) { return '' }
    $cfg = Get-Content -Raw -Path $cfgPath | ConvertFrom-Json
    $v = $cfg.runDirs.$name
    if (-not $v) { return '' }
    $v = [Environment]::ExpandEnvironmentVariables($v)
    if ($v.StartsWith('~')) { $v = $env:USERPROFILE + $v.Substring(1) }
    if (-not [System.IO.Path]::IsPathRooted($v)) { $v = Join-Path $KitRoot $v }
    return [System.IO.Path]::GetFullPath($v)
}

function Do-Pairs([string]$script) {
    $renderRun = Get-RunDir 'renderHarness'
    $refRun = Get-RunDir 'referenceHarness'
    $ours = if ($OursDir) { $OursDir } elseif ($renderRun) { Join-Path $renderRun 'screenshots' } else { '' }
    $ref = if ($RefDir) { $RefDir } elseif ($refRun) { Join-Path $refRun 'obfuscated\screenshots' } else { '' }
    $outDir = if ($OutDir) { $OutDir } elseif ($renderRun) { Join-Path $renderRun 'pairs' } else { '' }
    if (-not $ours -or -not (Test-Path $ours)) { throw "no screenshots folder: '$ours' (set runDirs.renderHarness in workspace.config.json, or pass -OursDir)" }
    if (-not $ref -or -not (Test-Path $ref)) { throw "no reference screenshots folder: '$ref' (set runDirs.referenceHarness, or pass -RefDir)" }
    if (-not $outDir) { throw 'no output folder: set runDirs.renderHarness or pass -OutDir' }
    $only = $null
    if ($script) {
        $sp = $script
        if (-not $sp.EndsWith('.json')) { $sp = Join-Path $KitRoot ("tools\render-harness\scenes\" + $script + ".json") }
        $json = Get-Content -Raw -Path (Resolve-In $sp) | ConvertFrom-Json
        $only = @($json.scenes | ForEach-Object { $_.name })
    }
    $names = Get-ChildItem -Path $ours -Filter '*.png' -File | ForEach-Object { $_.Name } | Where-Object { Test-Path (Join-Path $ref $_) }
    if (-not (Test-Path $outDir)) { New-Item -ItemType Directory -Path $outDir -Force | Out-Null }
    Get-ChildItem -Path $outDir -Filter '*.png' -File | Remove-Item -Force   # only ever holds generated pairs
    $stills = @()
    foreach ($n in $names) {
        $base = [System.IO.Path]::GetFileNameWithoutExtension($n)
        $scene = if ($base.EndsWith('_strip')) { $base.Substring(0, $base.Length - 6) } else { $base }
        if ($only -and ($only -notcontains $scene)) { continue }
        $isStrip = $base.EndsWith('_strip')
        $o = Do-Pair (Join-Path $ours $n) (Join-Path $ref $n) (Join-Path $outDir $n) 'ours,reference' $isStrip
        Write-Output $o
        if (-not $isStrip) { $stills += $n }
    }
    if ($stills.Count -eq 0) { Write-Output 'no still pairs found'; return }
    # contact sheet: two pairs per row, each scaled to 0.4, name below
    $scale = 0.4; $cols = 2; $pad = 8; $cap = 18
    $first = Load-Bitmap (Join-Path $outDir $stills[0])
    $cw = [int]($first.Width * $scale); $ch = [int]($first.Height * $scale); $first.Dispose()
    $rows = [int][Math]::Ceiling($stills.Count / $cols)
    $c = New-Canvas ($cols * ($cw + $pad) + $pad) ($rows * ($ch + $cap + $pad) + $pad)
    $bmp = $c[0]; $g = $c[1]
    for ($i = 0; $i -lt $stills.Count; $i++) {
        $p = Load-Bitmap (Join-Path $outDir $stills[$i])
        $x = $pad + ($i % $cols) * ($cw + $pad)
        $y = $pad + [int][Math]::Floor($i / $cols) * ($ch + $cap + $pad)
        Draw-Scaled $g $p $x $y $cw $ch $true
        $p.Dispose()
        Draw-Label $g ([System.IO.Path]::GetFileNameWithoutExtension($stills[$i])) $x ($y + $ch)
    }
    $g.Dispose()
    $all = Join-Path $outDir '_all.png'
    Save-Png $bmp $all
    $bmp.Dispose()
    Write-Output $all
}

function Do-Info([string]$in) {
    $bmp = Load-Bitmap (Resolve-In $in)
    try {
        $w = $bmp.Width; $h = $bmp.Height
        $rect = New-Object System.Drawing.Rectangle(0, 0, $w, $h)
        $data = $bmp.LockBits($rect, [System.Drawing.Imaging.ImageLockMode]::ReadOnly, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
        $bytes = New-Object byte[] ([math]::Abs($data.Stride) * $h)
        [System.Runtime.InteropServices.Marshal]::Copy($data.Scan0, $bytes, 0, $bytes.Length)
        $stride = $data.Stride
        $bmp.UnlockBits($data)
        $minX = $w; $minY = $h; $maxX = -1; $maxY = -1
        $n = 0; $sr = 0.0; $sg = 0.0; $sb = 0.0; $sa = 0.0
        $pr = 0; $pg = 0; $pb = 0; $pa = 0
        for ($y = 0; $y -lt $h; $y++) {
            for ($x = 0; $x -lt $w; $x++) {
                $i = $y * $stride + $x * 4
                $a = $bytes[$i + 3]
                $sa += $a
                if ($a -gt $pa) { $pa = $a }
                if ($a -gt 0) {
                    $n++
                    $b = $bytes[$i]; $g = $bytes[$i + 1]; $r = $bytes[$i + 2]
                    $sr += $r; $sg += $g; $sb += $b
                    if ($r -gt $pr) { $pr = $r }; if ($g -gt $pg) { $pg = $g }; if ($b -gt $pb) { $pb = $b }
                    if ($x -lt $minX) { $minX = $x }; if ($x -gt $maxX) { $maxX = $x }
                    if ($y -lt $minY) { $minY = $y }; if ($y -gt $maxY) { $maxY = $y }
                }
            }
        }
        $inv = [System.Globalization.CultureInfo]::InvariantCulture
        $total = $w * $h
        Write-Output ("size {0}x{1}" -f $w, $h)
        if ($n -eq 0) {
            Write-Output 'alpha box: empty (fully transparent)'
        } else {
            Write-Output ("alpha box: x {0}..{1} y {2}..{3} ({4}x{5}), {6} of {7} px visible" -f $minX, $maxX, $minY, $maxY, ($maxX - $minX + 1), ($maxY - $minY + 1), $n, $total)
            Write-Output ("mean rgb (visible px): {0} {1} {2}" -f ($sr / $n).ToString('0.0', $inv), ($sg / $n).ToString('0.0', $inv), ($sb / $n).ToString('0.0', $inv))
            Write-Output ("peak rgb (per channel): {0} {1} {2}" -f $pr, $pg, $pb)
        }
        Write-Output ("mean alpha (all px): {0}  peak alpha: {1}" -f ($sa / $total).ToString('0.0', $inv), $pa)
    } finally { $bmp.Dispose() }
}

switch ($Command) {
    'crop' {
        if (-not $A6) { throw 'usage: img.ps1 crop <in> <out> <x> <y> <w> <h> [-Zoom n]' }
        Write-Output (Do-Crop $A1 $A2 ([int]$A3) ([int]$A4) ([int]$A5) ([int]$A6) $Zoom)
    }
    'pair' {
        if (-not $A3) { throw 'usage: img.ps1 pair <ours> <reference> <out> [-Label a,b]' }
        Write-Output (Do-Pair $A1 $A2 $A3 $Label $NoScale.IsPresent)
    }
    'pairs' { Do-Pairs $A1 }
    'info' {
        if (-not $A1) { throw 'usage: img.ps1 info <png>' }
        Do-Info $A1
    }
    default { Get-Help $MyInvocation.MyCommand.Path -Full | Out-String | Write-Output; if ($Command) { throw "unknown command: $Command" } }
}
