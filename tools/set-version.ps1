param([string]$Version)
$ErrorActionPreference = 'Stop'
if (-not $Version) { $Version = Read-Host 'New version' }
if ($Version -notmatch '^\d+\.\d+\.\d+(?:[-+][0-9A-Za-z.-]+)?$') { throw 'Invalid semantic version' }
$file = Join-Path (Split-Path $PSScriptRoot -Parent) 'gradle.properties'
$text = [IO.File]::ReadAllText($file)
$text = [regex]::Replace($text, '(?m)^modVersion=.*$', "modVersion=$Version")
[IO.File]::WriteAllText($file, $text, (New-Object System.Text.UTF8Encoding($false)))
Write-Host "Version updated to $Version. mods.toml and JAR metadata are generated during build."
