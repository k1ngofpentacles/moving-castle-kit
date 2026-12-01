<#
Contact sheet: draws the images listed in a text file in rows, scaled up with nearest-neighbour, each with a short label.
List format: one row per line, images separated by "|"; an empty entry leaves a gap. Label = file name without extension.
  powershell -ExecutionPolicy Bypass -File tools/asset-audit/sheet.ps1 <list.txt> <out.png> [-Cell 96]
#>
param([string]$List, [string]$Out, [int]$Cell = 96)
if (-not $List -or -not $Out) { Get-Content $PSCommandPath -TotalCount 5; exit 2 }
Add-Type -AssemblyName System.Drawing
$rows = @(Get-Content $List | Where-Object { $_.Trim() -ne "" } | ForEach-Object { ,($_ -split "\|") })
$cols = [int](($rows | ForEach-Object { $_.Count } | Measure-Object -Maximum).Maximum)
$lab = 14
$bmp = New-Object System.Drawing.Bitmap ($cols * ($Cell + 6)), ($rows.Count * ($Cell + $lab + 6))
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.Clear([System.Drawing.Color]::FromArgb(70, 70, 78))
$g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::NearestNeighbor
$g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::Half
$font = New-Object System.Drawing.Font "Arial", 7
for ($r = 0; $r -lt $rows.Count; $r++) {
    for ($c = 0; $c -lt $rows[$r].Count; $c++) {
        $p = $rows[$r][$c].Trim()
        if ($p -eq "" -or -not (Test-Path $p)) { continue }
        $img = [System.Drawing.Image]::FromFile((Resolve-Path $p))
        # first animation frame only (tall strips)
        $h = [Math]::Min($img.Height, $img.Width)
        $x = $c * ($Cell + 6) + 3; $y = $r * ($Cell + $lab + 6) + 3
        $g.DrawImage($img, (New-Object System.Drawing.Rectangle $x, $y, $Cell, $Cell), (New-Object System.Drawing.Rectangle 0, 0, $img.Width, $h), [System.Drawing.GraphicsUnit]::Pixel)
        $name = [IO.Path]::GetFileNameWithoutExtension($p)
        if ($name.Length -gt 18) { $name = $name.Substring(0, 18) }
        $g.DrawString($name, $font, [System.Drawing.Brushes]::White, $x, $y + $Cell)
        $img.Dispose()
    }
}
$bmp.Save($Out, [System.Drawing.Imaging.ImageFormat]::Png)
"$Out ($($rows.Count) rows)"
