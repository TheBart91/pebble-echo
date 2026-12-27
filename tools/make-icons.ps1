# Genera le icone e il banner di Pebble Echo (PNG) con System.Drawing.
# Uso: powershell -ExecutionPolicy Bypass -File tools\make-icons.ps1
# Disegno di Bart (design/watch-center.svg, coordinate 400x456): sagoma del Pebble con la
# punta del fumetto, bianca con bordo nero, su azzurro. Per l'icona si inquadra un
# quadrato di 260 unita da (40, 69), come nei vettoriali Android (ic_logo.xml,
# ic_launcher_fg.xml): se cambi il disegno, cambia anche la.
# L'icona del menu Pebble (25x25) e disegnata a parte, a linea singola, pixel per pixel.
Add-Type -AssemblyName System.Drawing
$root = Split-Path -Parent $PSScriptRoot
$cyan = [Drawing.Color]::FromArgb(255, 0x00, 0xAA, 0xFF)

function Bubble-Path {
  $p = New-Object Drawing.Drawing2D.GraphicsPath
  $p.AddLine(158, 272, 128, 272)
  $p.AddBezier(128, 272, 108, 272, 96, 262, 96, 242)
  $p.AddBezier(96, 242, 94.4, 212.667, 94.4, 183.333, 96, 154)
  $p.AddBezier(96, 154, 96, 134, 108, 124, 128, 124)
  $p.AddBezier(128, 124, 154, 122.4, 186, 122.4, 212, 124)
  $p.AddBezier(212, 124, 232, 124, 244, 134, 244, 154)
  $p.AddBezier(244, 154, 245.6, 183.333, 245.6, 212.667, 244, 242)
  $p.AddBezier(244, 242, 244, 262, 232, 272, 212, 272)
  $p.AddLine(212, 272, 184, 272)
  return $p
}

function Pts($a) { [Drawing.PointF[]]($a | ForEach-Object { New-Object Drawing.PointF($_[0], $_[1]) }) }

function Draw-Bubble($g) {
  $k = [Drawing.Color]::Black; $w = [Drawing.Color]::White
  $g.DrawPath((New-Object Drawing.Pen($k, 32)), (Bubble-Path))
  $tri = Pts @(@(184, 262), @(184, 282), @(160.4, 282))
  $pk = New-Object Drawing.Pen($k, 12); $pk.LineJoin = 'Round'
  $g.FillPolygon((New-Object Drawing.SolidBrush($k)), $tri); $g.DrawPolygon($pk, $tri)
  $g.DrawPath((New-Object Drawing.Pen($w, 20)), (Bubble-Path))
  $g.FillPolygon((New-Object Drawing.SolidBrush($w)), (Pts @(@(184, 262), @(187.025, 262.329), @(187.025, 281.631), @(184, 282), @(160.4, 282))))
  $g.DrawLine((New-Object Drawing.Pen($k, 7)), 154.629, 255.998, 154.629, 284.603)
  $g.DrawLine((New-Object Drawing.Pen($k, 4)), 173.494, 286.025, 144.889, 286.025)
}

function New-Icon([int]$size, [string]$file) {
  $bmp = New-Object Drawing.Bitmap($size, $size, [Drawing.Imaging.PixelFormat]::Format32bppArgb)
  $g = [Drawing.Graphics]::FromImage($bmp)
  $g.SmoothingMode = 'AntiAlias'
  $g.Clear([Drawing.Color]::Transparent)
  $s = $size / 260.0
  $g.ScaleTransform($s, $s)
  # riquadro azzurro arrotondato
  $p = New-Object Drawing.Drawing2D.GraphicsPath; $r = 57
  $p.AddArc(0, 0, 2*$r, 2*$r, 180, 90); $p.AddArc(260 - 2*$r, 0, 2*$r, 2*$r, 270, 90)
  $p.AddArc(260 - 2*$r, 260 - 2*$r, 2*$r, 2*$r, 0, 90); $p.AddArc(0, 260 - 2*$r, 2*$r, 2*$r, 90, 90)
  $p.CloseFigure()
  $g.FillPath((New-Object Drawing.SolidBrush($cyan)), $p)
  $g.TranslateTransform(-40, -69)
  Draw-Bubble $g
  $bmp.Save($file, [Drawing.Imaging.ImageFormat]::Png)
  $g.Dispose(); $bmp.Dispose()
  Write-Output "scritto $file"
}

# Banner dello store 720x320, come quello di Pebble Mouse: icona a sinistra, nome e motto.
function New-Banner([string]$file) {
  $bmp = New-Object Drawing.Bitmap(720, 320, [Drawing.Imaging.PixelFormat]::Format32bppArgb)
  $g = [Drawing.Graphics]::FromImage($bmp)
  $g.SmoothingMode = "AntiAlias"; $g.TextRenderingHint = "AntiAliasGridFit"
  $bg = New-Object Drawing.Drawing2D.LinearGradientBrush((New-Object Drawing.Point(0, 0)), (New-Object Drawing.Point(720, 320)), [Drawing.Color]::FromArgb(255, 0x1F, 0xB8, 0xFF), [Drawing.Color]::FromArgb(255, 0x00, 0x86, 0xD6))
  $g.FillRectangle($bg, 0, 0, 720, 320)
  # stesse misure del banner di Pebble Mouse: icona 176 px con ombra, titolo 46 px grassetto, motto 23 px
  $ic = 176; $ix = 56; $iy = (320 - $ic) / 2
  $tmp = Join-Path $env:TEMP "pebble-echo-icon.png"
  New-Icon $ic $tmp | Out-Null
  $icon = [Drawing.Image]::FromFile($tmp)
  $sh = New-Object Drawing.Drawing2D.GraphicsPath; $r = $ic * 57 / 260; $x0 = $ix + 4; $y0 = $iy + 6
  $sh.AddArc($x0, $y0, 2*$r, 2*$r, 180, 90); $sh.AddArc($x0 + $ic - 2*$r, $y0, 2*$r, 2*$r, 270, 90)
  $sh.AddArc($x0 + $ic - 2*$r, $y0 + $ic - 2*$r, 2*$r, 2*$r, 0, 90); $sh.AddArc($x0, $y0 + $ic - 2*$r, 2*$r, 2*$r, 90, 90); $sh.CloseFigure()
  $g.FillPath((New-Object Drawing.SolidBrush([Drawing.Color]::FromArgb(60, 0, 0, 0))), $sh)
  $g.DrawImage($icon, $ix, $iy, $ic, $ic)
  $white = New-Object Drawing.SolidBrush([Drawing.Color]::White)
  $soft = New-Object Drawing.SolidBrush([Drawing.Color]::FromArgb(235, 255, 255, 255))
  $f1 = New-Object Drawing.Font("Segoe UI", 46, [Drawing.FontStyle]::Bold, [Drawing.GraphicsUnit]::Pixel)
  $f2 = New-Object Drawing.Font("Segoe UI", 23, [Drawing.FontStyle]::Regular, [Drawing.GraphicsUnit]::Pixel)
  $tx = $ix + $ic + 40
  $g.DrawString("Pebble Echo", $f1, $white, $tx, 92)
  $g.DrawString("Your Pebble becomes", $f2, $soft, ($tx + 3), 160)
  $g.DrawString("an Echo on your wrist", $f2, $soft, ($tx + 3), 190)
  $bmp.Save($file, [Drawing.Imaging.ImageFormat]::Png)
  $icon.Dispose(); $g.Dispose(); $bmp.Dispose(); Remove-Item $tmp
  Write-Output "scritto $file"
}
# Icona del menu Pebble, 25x25, disegnata a mano pixel per pixel (niente bordi sfumati):
# la sagoma del Pebble con la punta del fumetto, linea nera di 2 px, dentro bianco.
# '#' = nero, 'o' = bianco, '.' = trasparente.
function New-MenuIcon([string]$file) {
  $rows = @(
    '.........................',
    '.........................',
    '.......###########.......',
    '.....###############.....',
    '....###ooooooooooo###....',
    '...###ooooooooooooo###...',
    '...##ooooooooooooooo##...',
    '...##ooooooooooooooo##...',
    '...##ooooooooooooooo##...',
    '...##ooooooooooooooo##...',
    '...##ooooooooooooooo##...',
    '...##ooooooooooooooo##...',
    '...##ooooooooooooooo##...',
    '...##ooooooooooooooo##...',
    '...##ooooooooooooooo##...',
    '...##ooooooooooooooo##...',
    '...##ooooooooooooooo##...',
    '...##ooooooooooooooo##...',
    '...###ooooooooooooo###...',
    '....###ooooooooooo###....',
    '.....######oo#######.....',
    '.......####o######.......',
    '..........###............',
    '..........##.............',
    '.........................')
  $bmp = New-Object Drawing.Bitmap(25, 25, [Drawing.Imaging.PixelFormat]::Format32bppArgb)
  for ($y = 0; $y -lt 25; $y++) {
    for ($x = 0; $x -lt 25; $x++) {
      $col = switch ($rows[$y][$x]) { '#' { [Drawing.Color]::Black } 'o' { [Drawing.Color]::White } default { [Drawing.Color]::Transparent } }
      $bmp.SetPixel($x, $y, $col)
    }
  }
  $bmp.Save($file, [Drawing.Imaging.ImageFormat]::Png)
  $bmp.Dispose()
  Write-Output "scritto $file"
}

New-MenuIcon (Join-Path $root 'pebble-app\resources\images\menu_icon.png')

$store = Join-Path $root 'store'
New-Item -ItemType Directory -Force $store | Out-Null
New-Icon 80 (Join-Path $store 'icon-80.png')
New-Icon 144 (Join-Path $store 'icon-144.png')
New-Icon 512 (Join-Path $store 'icon-512.png')
New-Banner (Join-Path $store 'banner-720x320.png')
