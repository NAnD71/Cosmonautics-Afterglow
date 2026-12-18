<#
.SYNOPSIS
Build or validate Afterglow against a pre-populated local Gradle cache.
.DESCRIPTION
Requires JDK 21, Python 3.10+, Gradle 9.2.1 and NeoForge 21.1.268 artifacts.
Place the pinned Cosmonautics release in deps/cosmonautics-26.12.310.jar.
For a fresh machine with Internet access, run ./gradlew.bat jar first.
GradleHome is the Gradle user home containing caches/ and wrapper/dists/.
Artifacts is a prior ModDevGradle build/moddev/artifacts directory.
The check action builds the jar and verifies the included example datapack.
FlightMods selects matching Create, Aeronautics and Sable jars by SHA-256.
Tests use isolated run-test/probe-* folders and leave a verified.txt report.
.EXAMPLE
pwsh -File ./tools/offline.ps1 build
.EXAMPLE
pwsh -File ./tools/offline.ps1 check -FlightMods 'D:\Minecraft\mods'
.EXAMPLE
pwsh -File ./tools/offline.ps1 probe -GradleHome 'D:\gradle-home' -Artifacts 'D:\dev\build\moddev\artifacts'
#>
[CmdletBinding()]
param(
    [ValidateSet('build','probe','check')]
    [string]$Action = 'build',
    [string]$JavaHome,
    [string]$GradleHome,
    [string]$Artifacts,
    [string]$Example,
    [string]$FlightMods
)
$ErrorActionPreference = 'Stop'
$arguments = @((Join-Path $PSScriptRoot 'offline.py'), $Action)
if ($JavaHome) { $arguments += @('--jdk', $JavaHome) }
if ($GradleHome) { $arguments += @('--cache', $GradleHome) }
if ($Artifacts) { $arguments += @('--artifacts', $Artifacts) }
if ($Example) { $arguments += @('--example', $Example) }
if ($FlightMods) { $arguments += @('--flight-mods', $FlightMods) }
& python @arguments
if ($LASTEXITCODE -ne 0) { throw "Afterglow $Action failed with exit code $LASTEXITCODE." }
