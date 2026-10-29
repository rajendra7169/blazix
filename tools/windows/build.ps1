# Builds the Windows installer, Blazix-<version>.msi, and puts it on the Desktop. In a PowerShell window in the
# Blazix folder:
#
#   powershell -ExecutionPolicy Bypass -File tools\windows\build.ps1
#
# Java 21 builds it. The installer's own tools (WiX) are fetched by the build the first time. Nothing here is
# uploaded anywhere: the installer is never put on GitHub.
$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..\..")

$java = Get-Command java -ErrorAction SilentlyContinue
# Through cmd: Java says its version on the error stream, which PowerShell would take for a failure.
$said = if ($java) { cmd /c "java -version 2>&1" | Select-Object -First 1 } else { "" }
if ($said -notmatch '"21\.') {
    Write-Host "Java 21 is needed to build Blazix. Install it with:"
    Write-Host "    winget install EclipseAdoptium.Temurin.21.JDK"
    Write-Host "then open a new PowerShell window and run this again."
    exit 1
}

.\gradlew.bat --no-daemon :desktop:packageMsi
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$msi = Get-ChildItem desktop\build\compose\binaries\main\msi\*.msi | Sort-Object LastWriteTime | Select-Object -Last 1
$target = Join-Path ([Environment]::GetFolderPath("Desktop")) $msi.Name
Copy-Item $msi.FullName $target -Force
Write-Host ""
Write-Host "Built: $target"
Write-Host "Blazix plays videos through VLC. A computer without it needs the 64-bit VLC too:"
Write-Host "    winget install VideoLAN.VLC"
