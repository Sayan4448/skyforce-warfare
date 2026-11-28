# Validates every assets/skyforce/objects/*.bbmodel with Immersive Aircraft's real parser.
# Needs JDK 17 and the Gradle cache filled by one `gradlew compileJava` (IA jar, gson, joml, log4j).
$ErrorActionPreference = "Stop"
$Repo = Resolve-Path (Join-Path $PSScriptRoot "..\..")
$Out = Join-Path $Repo "tools\build\validate"
$Jdk = if ($env:JAVA_HOME) { $env:JAVA_HOME } else { "$env:USERPROFILE\.jdks\jdk-17.0.13+11" }
$Cache = "$env:USERPROFILE\.gradle\caches\modules-2\files-2.1"

function Find-Jar($dir, $pattern) {
    $j = Get-ChildItem -Recurse -File (Join-Path $Cache $dir) -Filter $pattern -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -notmatch "sources" } | Select-Object -First 1
    if (-not $j) { throw "Missing $pattern in Gradle cache ($dir). Run gradlew compileJava once." }
    return $j.FullName
}

$IaJar = Find-Jar "maven.modrinth\immersive-aircraft" "immersive-aircraft-*.jar"
$Jars = @(
    $IaJar,
    (Find-Jar "com.google.code.gson\gson\2.10.1" "gson-2.10.1.jar"),
    (Find-Jar "org.joml\joml\1.10.5" "joml-1.10.5.jar"),
    (Find-Jar "org.apache.logging.log4j\log4j-api\2.19.0" "log4j-api-2.19.0.jar"),
    (Find-Jar "org.apache.logging.log4j\log4j-core\2.19.0" "log4j-core-2.19.0.jar")
)
New-Item -ItemType Directory -Force $Out | Out-Null
# IA bundles mXparser as a jar-in-jar: extract it once
$MxJar = Join-Path $Out "mXparser.jar"
if (-not (Test-Path $MxJar)) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [System.IO.Compression.ZipFile]::OpenRead($IaJar)
    try {
        $entry = $zip.Entries | Where-Object { $_.FullName -like "META-INF/jars/MathParser*.jar" } | Select-Object -First 1
        [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $MxJar, $true)
    } finally { $zip.Dispose() }
}
$Cp = ($Jars + $MxJar) -join ";"
$Classes = Join-Path $Out "classes"
New-Item -ItemType Directory -Force $Classes | Out-Null
& "$Jdk\bin\javac.exe" -nowarn -cp $Cp -d $Classes `
    (Join-Path $PSScriptRoot "stub\net\minecraft\resources\ResourceLocation.java") `
    (Join-Path $PSScriptRoot "LoadTest.java")
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

$Files = Get-ChildItem (Join-Path $Repo "src\main\resources\assets\skyforce\objects") -Filter *.bbmodel
$Models = $Files | ForEach-Object { $_.FullName }
$Dump = Join-Path $Out "dump"
New-Item -ItemType Directory -Force $Dump | Out-Null
& "$Jdk\bin\java.exe" "-Ddump=$Dump" -cp "$Classes;$Cp" LoadTest (Join-Path $PSScriptRoot "contract.txt") @Models
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
# the UVs IA computed must match what the painter intended (= the Blender preview)
$Ids = $Files | ForEach-Object { $_.BaseName }
python (Join-Path $PSScriptRoot "check_uv.py") $Dump (Join-Path $Repo "tools\build") @Ids
exit $LASTEXITCODE
