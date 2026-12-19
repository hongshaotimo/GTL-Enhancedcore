param(
    [Parameter(Mandatory = $true)][string]$Source,
    [Parameter(Mandatory = $true)][string]$Fixture
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$sourceDirectory = (Resolve-Path -LiteralPath $Source).Path
$target = [IO.Path]::GetFullPath((Join-Path $root $Fixture))
if (-not $target.StartsWith((Join-Path $root '_audit/').Replace('/', '\'), [StringComparison]::OrdinalIgnoreCase)) {
    throw 'The fixture must be inside this workspace _audit directory'
}
if (Test-Path -LiteralPath $target) { throw 'Fixture exists; preserve it and choose a new path' }
$targetParent = Split-Path $target -Parent
while ($targetParent -and $targetParent.StartsWith($root, [StringComparison]::OrdinalIgnoreCase)) {
    if ((Test-Path -LiteralPath $targetParent) -and
        ((Get-Item -LiteralPath $targetParent -Force).Attributes -band [IO.FileAttributes]::ReparsePoint)) {
        throw 'Fixture parent contains a reparse point'
    }
    $targetParent = Split-Path $targetParent -Parent
}
if ($target.StartsWith($sourceDirectory.TrimEnd('\') + '\', [StringComparison]::OrdinalIgnoreCase)) {
    throw 'The fixture cannot be nested inside its source'
}
foreach ($name in @('mods', 'libraries', 'config', 'defaultconfigs', 'kubejs')) {
    if (-not (Test-Path -LiteralPath (Join-Path $sourceDirectory $name) -PathType Container)) {
        throw "Source is missing required directory: $name"
    }
}
if (@(Get-ChildItem -LiteralPath $sourceDirectory -Recurse -Force | Where-Object {
    $_.Attributes -band [IO.FileAttributes]::ReparsePoint
}).Count -ne 0) { throw 'Source contains reparse points; prepare an explicit isolated source first' }
$dependencies = Get-Content -LiteralPath (Join-Path $root 'gradle/local-dependencies.json') -Raw | ConvertFrom-Json
foreach ($name in $dependencies.implementation) {
    if ($name -notlike '*_mapped_*' -and -not (Test-Path -LiteralPath (Join-Path $root "libs/$name") -PathType Leaf)) {
        throw "Missing local dependency: $name"
    }
}
New-Item -ItemType Directory -Path $target | Out-Null
foreach ($name in @('mods', 'libraries', 'config', 'defaultconfigs', 'kubejs')) {
    Copy-Item -LiteralPath (Join-Path $sourceDirectory $name) -Destination $target -Recurse
}
$mods = Join-Path $target 'mods'
$backups = Join-Path $target 'original-mods'
New-Item -ItemType Directory -Path $backups | Out-Null
Get-ChildItem -LiteralPath $mods -File | Where-Object Name -Match '^(GTL-Enhancedcore|GTL-SHcore|SHcore)-' | ForEach-Object {
    Move-Item -LiteralPath $_.FullName -Destination $backups
}
foreach ($name in $dependencies.implementation) {
    if ($name -like '*_mapped_*') { continue }
    $matching = Join-Path $mods $name
    if (Test-Path -LiteralPath $matching) {
        Move-Item -LiteralPath $matching -Destination $backups
    }
    Copy-Item -LiteralPath (Join-Path $root "libs/$name") -Destination $mods
}
# Explicitly authorized by the user on 2026-09-25 for this isolated test server only.
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'fixtures/audit/eula.txt') -Destination $target
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'fixtures/audit/server.properties') -Destination $target
Write-Output "Prepared isolated fixture: $target"
