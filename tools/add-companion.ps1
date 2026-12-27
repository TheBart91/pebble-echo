# Aggiunge "companionApp" all'appinfo.json di un .pbw (CloudPebble non ha un campo per farlo).
# Serve perche' l'app Pebble consegni i messaggi dell'orologio all'app Android Pebble Echo
# (PebbleKit Android 2). Ripreso da Pebble Mouse.
# Uso: powershell -ExecutionPolicy Bypass -File tools\add-companion.ps1 -In dist\echowrist-cp.pbw -Out dist\echowrist.pbw
param(
  [Parameter(Mandatory)][string]$In,
  [Parameter(Mandatory)][string]$Out,
  [string]$Package = 'it.bart.echowrist'
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem
$utf8 = New-Object Text.UTF8Encoding($false)

$In = (Resolve-Path $In).Path
$Out = [IO.Path]::GetFullPath($Out)
Copy-Item $In $Out -Force
$zip = [IO.Compression.ZipFile]::Open($Out, 'Update')
try {
  $e = $zip.GetEntry('appinfo.json')
  $r = New-Object IO.StreamReader($e.Open()); $info = $r.ReadToEnd() | ConvertFrom-Json; $r.Close()
  $companion = [pscustomobject]@{
    android = [pscustomobject]@{
      url      = 'https://github.com/TheBart91/pebble-echo/releases/latest'
      required = $true
      apps     = @([pscustomobject]@{ package = $Package })
    }
  }
  $info | Add-Member -NotePropertyName companionApp -NotePropertyValue $companion -Force
  $e.Delete()
  $w = New-Object IO.StreamWriter($zip.CreateEntry('appinfo.json').Open(), $utf8)
  $w.Write(($info | ConvertTo-Json -Depth 10)); $w.Close()
} finally { $zip.Dispose() }
Write-Output "Scritto $Out"
