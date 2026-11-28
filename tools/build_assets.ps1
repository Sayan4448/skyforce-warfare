# Rebuilds every SkyForce model, texture, icon and preview, then validates with IA's parser.
# V3: models are scaled per tools/blender/scales.py; cockpit previews put a stand-in seated player at each seat.
#   powershell -ExecutionPolicy Bypass -File tools\build_assets.ps1            (everything)
#   powershell -ExecutionPolicy Bypass -File tools\build_assets.ps1 faucon     (some models)
# Needs: Python 3 with Pillow + numpy, Blender 5.x (set $env:BLENDER to override the path),
# JDK 17 and a Gradle cache filled by `gradlew compileJava` (for the validator).
param([string[]]$Only = @())
$ErrorActionPreference = "Stop"
$Repo = Resolve-Path (Join-Path $PSScriptRoot "..")
$Blender = if ($env:BLENDER) { $env:BLENDER } else { "C:\Program Files\Blender Foundation\Blender 5.2\blender.exe" }
$Assets = Join-Path $Repo "src\main\resources\assets\skyforce"

Push-Location $Repo
try {
    # 1. specs -> UV atlas + painted textures + layouts (tools/build/<id>.json)
    python tools\textures\paint.py @Only
    if ($LASTEXITCODE -ne 0) { throw "paint.py failed" }

    # 2. Blender: build scene, render previews, save .blend, export .bbmodel
    $ids = if ($Only.Count) { $Only } else { Get-ChildItem tools\build -Filter *.json | ForEach-Object { $_.BaseName } }
    foreach ($id in $ids) {
        # Windows PowerShell turns native stderr lines into errors under "Stop": relax it for Blender
        $ErrorActionPreference = "Continue"
        $log = & $Blender -b --factory-startup --python-exit-code 1 --python tools\blender\build_scene.py -- `
            "tools\build\$id.json" "$Assets\textures\entity\$id.png" "docs\previews" `
            "tools\blender\blend\$id.blend" "$Assets\objects\$id.bbmodel" 2>&1 | ForEach-Object { "$_" }
        $ErrorActionPreference = "Stop"
        $ok = $log | Select-String "SKYFORCE_OK"
        if ($LASTEXITCODE -ne 0 -or -not $ok) { $log | Select-Object -Last 30; throw "Blender failed on $id" }
        Write-Host $ok
    }
    # armed aircraft (4 jets + Frelon: weapon models at the scaled contract mount points) for the contact sheet
    $ErrorActionPreference = "Continue"
    $log = & $Blender -b --factory-startup --python-exit-code 1 --python tools\blender\preview_loadout.py 2>&1 | ForEach-Object { "$_" }
    $ErrorActionPreference = "Stop"
    if ($LASTEXITCODE -ne 0) { $log | Select-Object -Last 30; throw "loadout preview failed" }
    # V3 crew check: stand-in seated player at every JSON seat (close-up, side and first-person views)
    $ErrorActionPreference = "Continue"
    $log = & $Blender -b --factory-startup --python-exit-code 1 --python tools\blender\preview_cockpit.py 2>&1 | ForEach-Object { "$_" }
    $ErrorActionPreference = "Stop"
    if ($LASTEXITCODE -ne 0) { $log | Select-Object -Last 30; throw "cockpit preview failed" }
    # V4 special bombs: size lineup next to the classic bomb
    $ErrorActionPreference = "Continue"
    $log = & $Blender -b --factory-startup --python-exit-code 1 --python tools\blender\preview_bombs.py 2>&1 | ForEach-Object { "$_" }
    $ErrorActionPreference = "Stop"
    if ($LASTEXITCODE -ne 0) { $log | Select-Object -Last 30; throw "bomb lineup preview failed" }

    # 3. item icons, preview compression, contact sheet
    python tools\textures\icons.py
    if ($LASTEXITCODE -ne 0) { throw "icons.py failed" }
    python tools\textures\contact_sheet.py
    if ($LASTEXITCODE -ne 0) { throw "contact_sheet.py failed" }

    # 4. validate every .bbmodel with Immersive Aircraft's real parser
    & powershell -NoProfile -ExecutionPolicy Bypass -File tools\validate\validate.ps1
    if ($LASTEXITCODE -ne 0) { throw "validation failed" }
} finally {
    Pop-Location
}
