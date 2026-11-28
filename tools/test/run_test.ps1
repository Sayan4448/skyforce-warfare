# Runs one scripted in-game test: dev server (kept running between tests) + dev client driven by AutoTestDriver.
# Usage: powershell -File tools\test\run_test.ps1 -Script tools\test\scenarios\v1_smoke.txt [-Rcon "cmd1","cmd2"]
param(
    [Parameter(Mandatory = $true)][string]$Script,
    [string[]]$Rcon = @(),
    [int]$TimeoutSec = 600
)
$ErrorActionPreference = 'Stop'
$P = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
Set-Location $P
$env:JAVA_HOME = "C:\Users\Sayan\.jdks\jdk-17.0.13+11"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

function Test-Rcon { try { python tools\test\rcon.py test "list" *> $null; return $LASTEXITCODE -eq 0 } catch { return $false } }

if (-not (Test-Rcon)) {
    Write-Output "starting server..."
    Remove-Item server-log.txt -ErrorAction SilentlyContinue
    Start-Process -FilePath "cmd.exe" -ArgumentList "/c .\gradlew.bat runServer --no-daemon > server-log.txt 2>&1" -WorkingDirectory $P -WindowStyle Hidden
    $t = 0; $ready = $false
    while ($t -lt 300) {
        Start-Sleep -Seconds 3; $t += 3
        if (Test-Path server-log.txt) {
            $log = Get-Content server-log.txt -Raw
            if ($log -match "BUILD FAILED|Crash report|Failed to start|n'est pas reconnu") { Write-Output "SERVER FAILED"; Get-Content server-log.txt -Tail 40; exit 1 }
            if ($log -match "RCON running" -and (Test-Rcon)) { $ready = $true; break }
        }
    }
    if (-not $ready) { Write-Output "SERVER NOT READY after ${t}s"; exit 1 }
    Write-Output "server ready after ${t}s"
    python tools\test\rcon.py test "gamerule doDaylightCycle false" "gamerule doWeatherCycle false" "gamerule doMobSpawning false" "time set 6000" "weather clear" "setworldspawn 0 -60 0" | Out-Null
}
# test scene functions (function sft:...) -- commands typed by the client are capped at 256 chars
$dp = "run\world\datapacks\sft"
if (Test-Path run\world) {
    Remove-Item -Recurse -Force $dp -ErrorAction SilentlyContinue
    Copy-Item -Recurse tools\test\datapack $dp
    python tools\test\rcon.py test "reload" | Out-Null
}
if ($Rcon.Count -gt 0) { python tools\test\rcon.py test @Rcon }

New-Item -ItemType Directory -Force run-client\screenshots | Out-Null
$before = @(Get-ChildItem run-client\screenshots -Filter *.png | ForEach-Object Name)
Copy-Item $Script run-client\autotest.txt -Force
Remove-Item client-log.txt -ErrorAction SilentlyContinue
$client = Start-Process -FilePath "cmd.exe" -ArgumentList "/c .\gradlew.bat runClient --no-daemon > client-log.txt 2>&1" -WorkingDirectory $P -WindowStyle Hidden -PassThru
$t = 0; $status = "TIMEOUT"; $connectAt = -1
while ($t -lt $TimeoutSec) {
    Start-Sleep -Seconds 2; $t += 2
    if (Test-Path client-log.txt) {
        $log = Get-Content client-log.txt -Raw
        if ($log -match "\[AUTOTEST\] script finished") { $status = "FINISHED"; break }
        if ($log -match "BUILD FAILED|---- Minecraft Crash Report|Exception in thread `"Render thread`"") { $status = "CLIENT FAILED"; break }
        if ($client.HasExited) { $status = "CLIENT EXITED"; break }
        # a second login sometimes stays on "Connecting" forever: give up after 90 s without the script loading
        if ($connectAt -lt 0 -and $log -match "ConnectScreen\]: Connecting to") { $connectAt = $t }
        if ($connectAt -ge 0 -and ($t - $connectAt) -gt 90 -and $log -notmatch "\[AUTOTEST\] loaded") { $status = "CONNECT HANG"; break }
    }
}
if ($status -ne "FINISHED") { # never leave a stuck client behind (it would hold the next login)
    Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -match 'forgeclientuserdev' } |
        ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
}
Start-Sleep -Seconds 3
Write-Output "STATUS: $status after ${t}s"
Get-Content client-log.txt | Select-String -Pattern "AUTOTEST\] (pos|screenshot|failed|unknown)|\[AUTOTEST\] [^>]|ERROR|Exception" |
    Where-Object { $_.Line -notmatch "Chat messages|Failed to verify|Missing sound for event" } | Select-Object -Last 40 | ForEach-Object { $_.Line.Substring(0, [Math]::Min(260, $_.Line.Length)) }
$new = @(Get-ChildItem run-client\screenshots -Filter *.png | Where-Object { $before -notcontains $_.Name } | ForEach-Object Name)
Write-Output "NEW SCREENSHOTS: $($new -join ', ')"
