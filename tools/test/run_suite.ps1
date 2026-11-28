# Runs several scenarios in a row (server kept alive) and builds one contact sheet per scenario in docs/shots_<name>.png.
# Usage: pwsh -File tools\test\run_suite.ps1 -Scenarios v3_jet_kb,v3_heli,v3_remotes,v3_ground_kb [-RestartServer]
param(
    [Parameter(Mandatory = $true)][string[]]$Scenarios,
    [switch]$RestartServer
)
$Scenarios = @($Scenarios | ForEach-Object { $_ -split ',' } | Where-Object { $_ })
$P = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
Set-Location $P
if ($RestartServer) { python tools\test\rcon.py test "stop" *> $null; Start-Sleep -Seconds 8 }
foreach ($s in $Scenarios) {
    $script = "tools\test\scenarios\$s.txt"
    Write-Output "===== $s"
    $before = @(Get-ChildItem run-client\screenshots -Filter *.png -ErrorAction SilentlyContinue | ForEach-Object { $_.Name + $_.LastWriteTime.Ticks })
    $start = Get-Date
    pwsh -NoProfile -ExecutionPolicy Bypass -File tools\test\run_test.ps1 -Script $script -TimeoutSec 600 |
        Select-String -Pattern "STATUS|server ready|pos |trace|failed|ERROR|Exception" | ForEach-Object { $_.Line }
    $shots = @(Get-ChildItem run-client\screenshots -Filter *.png | Where-Object { $_.LastWriteTime -ge $start } | Sort-Object Name | ForEach-Object FullName)
    if ($shots.Count -gt 0) { python tools\test\montage.py "docs\shots_$s.png" @shots --cols 4 --width 420 }
    Get-Content server-log.txt | Select-String -Pattern "ERROR|Exception" | Where-Object { $_.Line -notmatch "key layers" } |
        Select-Object -Last 5 | ForEach-Object { "SERVER: " + $_.Line.Substring(0, [Math]::Min(220, $_.Line.Length)) }
}
