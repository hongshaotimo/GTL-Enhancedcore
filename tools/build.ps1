param(
    [switch]$Deploy,
    [switch]$SyncDependencies,
    [switch]$Offline,
    [switch]$SkipTests,
    [switch]$NoPause,
    [string]$GameDirectory = $env:SHCORE_GAME_DIR
)
$ErrorActionPreference = 'Stop'
$projectDirectory = Split-Path $PSScriptRoot -Parent
Set-Location -LiteralPath $projectDirectory
if (-not $GameDirectory) { $GameDirectory = 'C:\Minecraft\.minecraft\versions\GregTech Leisure-Enhanced' }
$env:TEMP = 'C:\Windows\Temp'
$env:TMP = 'C:\Windows\Temp'
function Get-ArtifactHash([string]$Path) {
    $stream = [IO.File]::OpenRead($Path)
    $sha = [Security.Cryptography.SHA256]::Create()
    try { return [BitConverter]::ToString($sha.ComputeHash($stream)).Replace('-', '') }
    finally { $stream.Dispose(); $sha.Dispose() }
}
try {
    $dependencies = Get-Content -LiteralPath 'gradle/local-dependencies.json' -Raw | ConvertFrom-Json
    if ($SyncDependencies) {
        # Verify the selected ADD before the first copy and before extracting its bundled Kotlin.
        $addons = @($dependencies.implementation | Where-Object { $_ -like 'gtladditions-*' })
        $pins = Get-Content -LiteralPath 'gradle/gtladditions-lock.json' -Raw | ConvertFrom-Json
        if ($addons.Count -ne 1 -or @($dependencies.compileOnly | Where-Object { $_ -like 'gtladditions-*' }).Count -ne 0 -or
                $pins.PSObject.Properties.Name -cnotcontains $addons[0]) {
            throw 'Select one pinned GTLAdditions implementation before syncing dependencies.'
        }
        $addName = $addons[0]
        $addPath = Join-Path $GameDirectory ('mods/' + $addName)
        if ((Get-ArtifactHash $addPath) -ne $pins.$addName) { throw "GTLAdditions SHA-256 mismatch: $addName" }
        foreach ($dependency in @($dependencies.implementation) + @($dependencies.compileOnly)) {
            # The mapped Registrate jar is a development dependency, never a runtime game jar.
            if ($dependency -like '*_mapped_*') { continue }
            # Kotlin's compile-only ABI is already bundled inside the installed ADD artifact.
            if ($dependency -eq 'kotlinforforge-4.11.0-all.jar') {
                Add-Type -AssemblyName System.IO.Compression.FileSystem
                $addArchive = [IO.Compression.ZipFile]::OpenRead($addPath)
                try {
                    $entry = $addArchive.GetEntry('META-INF/jars/' + $dependency)
                    if (-not $entry) { throw "Missing bundled Kotlin dependency in $addName" }
                    [IO.Compression.ZipFileExtensions]::ExtractToFile($entry,
                        (Join-Path $projectDirectory ('libs/' + $dependency)), $true)
                } finally { $addArchive.Dispose() }
                continue
            }
            $source = Join-Path $GameDirectory ('mods/' + $dependency)
            if (-not (Test-Path -LiteralPath $source)) { throw "Missing game dependency: $source" }
            Copy-Item -LiteralPath $source -Destination (Join-Path $projectDirectory ('libs/' + $dependency))
        }
    }
    $buildArguments = @('clean', 'build', '--no-daemon')
    if ($SkipTests) { $buildArguments += @('-x', 'regressionTest', '-x', 'campusMaterialRegistryTest', '-x', 'shellFootprintTest', '-x', 'test') }
    if ($Offline) { $buildArguments += '--offline' }
    & .\gradlew.bat @buildArguments
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed with exit code $LASTEXITCODE" }
    $versionLine = Get-Content -LiteralPath 'gradle.properties' | Where-Object { $_ -match '^modVersion=' }
    $version = $versionLine.Substring('modVersion='.Length).Trim()
    $artifact = Join-Path $projectDirectory "build/libs/GTL-Enhancedcore-$version.jar"
    if (-not (Test-Path -LiteralPath $artifact)) { throw "Expected artifact missing: $artifact" }
    $auditScope = if ($Deploy) { '--resources-only' } else { '--namespace-only' }
    & python -B (Join-Path $PSScriptRoot 'audit_artifacts.py') $auditScope
    if ($LASTEXITCODE -ne 0) { throw "Artifact audit failed with exit code $LASTEXITCODE" }
    Write-Host "Built: $artifact"
    Write-Host ('SHA256: ' + (Get-ArtifactHash $artifact))
    if ($Deploy) {
        $modsDirectory = (Resolve-Path -LiteralPath (Join-Path $GameDirectory 'mods')).Path
        & python -B -I (Join-Path $PSScriptRoot 'deploy_guard.py') $artifact $modsDirectory --apply
        if ($LASTEXITCODE -ne 0) { throw "Deployment was not verified, exit code $LASTEXITCODE" }
    }
    if (-not $NoPause) { Read-Host 'Press Enter to close' | Out-Null }
    exit 0
} catch {
    Write-Error $_ -ErrorAction Continue
    if (-not $NoPause) { Read-Host 'Press Enter to close' | Out-Null }
    exit 1
}
