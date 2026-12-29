# One command per update: bump, build, publish, print the release URL.
#
# The old flow was build-bootstrapper.ps1 followed by a hand-run publish step, so a
# build that shipped became a release only if someone remembered the second half.
# This wraps both halves and moves the patch version first, which guarantees the new
# build cannot land on the previous release's tag.
#
#   ./dist/release.ps1                        bump patch, build, publish
#   ./dist/release.ps1 -Notes "menu fixes"    same, with a release body
#   ./dist/release.ps1 -NoBump -SkipBuild     publish the current build folder
#   ./dist/release.ps1 -NoPublish             build and print the tag, publish nothing
[CmdletBinding()]
param(
    [string]$Jdk = $env:JAVA_HOME,
    [string]$Python = 'python',
    [switch]$SkipBuild,
    [switch]$NoBump,
    [switch]$NoPublish,
    [string]$Notes,
    [string]$LinuxBundle,
    [string]$Repository = 'gopirate2/utilityclients'
)
$ErrorActionPreference = 'Stop'
# No token check here: publish-release.py resolves a credential itself, from
# GH_TOKEN/GITHUB_TOKEN or from the keyring entry `gh auth login` writes.

$project = Split-Path -Parent $PSScriptRoot
$properties = Join-Path $project 'gradle.properties'
$lines = Get-Content -LiteralPath $properties
$index = -1
for ($i = 0; $i -lt $lines.Count; $i++) { if ($lines[$i] -match '^version=') { $index = $i; break } }
if ($index -lt 0) { throw 'gradle.properties has no version= line.' }
$current = ($lines[$index] -replace '^version=', '').Trim()
if ($current -notmatch '^(\d+)\.(\d+)\.(\d+)$') { throw "Version '$current' is not major.minor.patch; bump it by hand once." }

$version = $current
$originalProperties = $null
try {
    if (-not $NoBump) {
        $originalProperties = [IO.File]::ReadAllBytes($properties)
        $null = $current -match '^(\d+)\.(\d+)\.(\d+)$'
        $version = '{0}.{1}.{2}' -f [int]$Matches[1], [int]$Matches[2], ([int]$Matches[3] + 1)
        $lines[$index] = 'version=' + $version
        # No BOM: gradle.properties is read by Gradle's own parser, which would rather
        # not see EF BB BF in front of the first key.
        [IO.File]::WriteAllLines($properties, [string[]]$lines, (New-Object Text.UTF8Encoding($false)))
        Write-Host "Version $current -> $version"
    }

    $build = @{ Jdk = $Jdk; Python = $Python; SkipBuild = [bool]$SkipBuild }
    if ($LinuxBundle) { $build.LinuxBundle = $LinuxBundle }
    & (Join-Path $PSScriptRoot 'build-bootstrapper.ps1') @build
} catch {
    if ($null -ne $originalProperties) {
        [IO.File]::WriteAllBytes($properties, $originalProperties)
    }
    throw
}

$output = Join-Path $project 'build\bootstrapper'
if ($NoPublish) {
    $preview = & $Python -B (Join-Path $PSScriptRoot 'publish-release.py') --directory $output --repository $Repository
    if ($LASTEXITCODE -ne 0) { throw 'Release preview failed.' }
    Write-Host $preview
    Write-Host "Built UtilityClient $version without publishing."
    return
}
$publish = @((Join-Path $PSScriptRoot 'publish-release.py'), '--directory', $output, '--repository', $Repository, '--publish')
if ($Notes) { $publish += @('--notes', $Notes) }
$result = & $Python -B @publish
if ($LASTEXITCODE -ne 0) { throw 'Release submission failed; successful uploads stay in a draft for retry.' }
Write-Host $result
Write-Host "Published UtilityClient $version."
