# Runs several scenarios in a row (server kept alive) and builds one contact sheet per scenario in <OutDir>/shots_<name>.png.
# Usage: pwsh -File tools\test\run_suite.ps1 -Scenarios v3_jet_kb,v3_heli,v3_remotes,v3_ground_kb [-RestartServer]
#        [-OutDir docs\x20] [-Cols 4] [-Width 420] [-Export]   (-Export: also full-size JPEGs in <OutDir>\<name>\)
param(
    [Parameter(Mandatory = $true)][string[]]$Scenarios,
    [switch]$RestartServer,
    [string]$OutDir = "docs",
    [int]$Cols = 4,
    [int]$Width = 420,
    [switch]$Export
)
$Scenarios = @($Scenarios | ForEach-Object { $_ -split ',' } | Where-Object { $_ })
$P = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
Set-Location $P
New-Item -ItemType Directory -Force $OutDir | Out-Null
if ($RestartServer) { python tools\test\rcon.py test "stop" *> $null; Start-Sleep -Seconds 8 }
foreach ($s in $Scenarios) {
    $script = "tools\test\scenarios\$s.txt"
    Write-Output "===== $s"
    $before = @(Get-ChildItem run-client\screenshots -Filter *.png -ErrorAction SilentlyContinue | ForEach-Object { $_.Name + $_.LastWriteTime.Ticks })
    $start = Get-Date
    pwsh -NoProfile -ExecutionPolicy Bypass -File tools\test\run_test.ps1 -Script $script -TimeoutSec 600 |
        Select-String -Pattern "STATUS|server ready|pos |trace|failed|ERROR|Exception" | ForEach-Object { $_.Line }
    $shots = @(Get-ChildItem run-client\screenshots -Filter *.png | Where-Object { $_.LastWriteTime -ge $start } | Sort-Object Name | ForEach-Object FullName)
    if ($shots.Count -gt 0) {
        python tools\test\montage.py "$OutDir\shots_$s.png" @shots --cols $Cols --width $Width
        if ($Export) { python tools\test\export_shots.py "$OutDir\$s" @shots }
    }
    Get-Content server-log.txt | Select-String -Pattern "ERROR|Exception" | Where-Object { $_.Line -notmatch "key layers" } |
        Select-Object -Last 5 | ForEach-Object { "SERVER: " + $_.Line.Substring(0, [Math]::Min(220, $_.Line.Length)) }
}
