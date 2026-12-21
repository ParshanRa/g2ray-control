$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot

$androidLibs = Join-Path $root "android\app\libs"
$winEmbedded = Join-Path $root "windows\embedded"
New-Item -ItemType Directory -Path $androidLibs -Force | Out-Null
New-Item -ItemType Directory -Path $winEmbedded -Force | Out-Null

Write-Host "[1/3] Downloading AndroidLibXrayLite v26.12.2 (libv2ray.aar)..."
$aarOut = Join-Path $androidLibs "libv2ray.aar"
Invoke-WebRequest -Uri "https://github.com/2dust/AndroidLibXrayLite/releases/download/v26.12.2/libv2ray.aar" -OutFile $aarOut

Write-Host "[2/3] Downloading Xray-core v26.3.27 (windows/amd64)..."
$tmp = Join-Path $env:TEMP ("g2ray_deps_" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $tmp -Force | Out-Null
try {
    $xrayZip = Join-Path $tmp "xray.zip"
    Invoke-WebRequest -Uri "https://github.com/XTLS/Xray-core/releases/download/v26.3.27/Xray-windows-64.zip" -OutFile $xrayZip
    Expand-Archive -Path $xrayZip -DestinationPath (Join-Path $tmp "xray") -Force
    $xrayExe = Join-Path $tmp "xray\xray.exe"
    $xrayGz = Join-Path $winEmbedded "xray.exe.gz"
    $in = [IO.File]::OpenRead($xrayExe)
    $out = [IO.File]::Create($xrayGz)
    $gz = New-Object IO.Compression.GzipStream($out, [IO.Compression.CompressionLevel]::Optimal)
    $in.CopyTo($gz); $gz.Dispose(); $out.Dispose(); $in.Dispose()

    Write-Host "[3/3] Downloading Wintun v0.14.1 (amd64)..."
    $wtZip = Join-Path $tmp "wintun.zip"
    Invoke-WebRequest -Uri "https://www.wintun.net/builds/wintun-0.14.1.zip" -OutFile $wtZip
    Expand-Archive -Path $wtZip -DestinationPath (Join-Path $tmp "wt") -Force
    $wtDll = Join-Path $tmp "wt\wintun\bin\amd64\wintun.dll"
    $wtGz = Join-Path $winEmbedded "wintun.dll.gz"
    $in = [IO.File]::OpenRead($wtDll)
    $out = [IO.File]::Create($wtGz)
    $gz = New-Object IO.Compression.GzipStream($out, [IO.Compression.CompressionLevel]::Optimal)
    $in.CopyTo($gz); $gz.Dispose(); $out.Dispose(); $in.Dispose()
} finally {
    Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
}

Write-Host "Done! All dependencies are ready."
