# Installs a validated client JAR or a client and injector bundle.
[CmdletBinding()]
param([string]$Url = $env:UC_URL, [string]$From, [string]$ModsDir)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$root = Join-Path $env:APPDATA 'depends'
$work = Join-Path $env:TEMP ("uc-install-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force -Path $work | Out-Null
function Test-Client([string]$Path) {
    $zip = [IO.Compression.ZipFile]::OpenRead($Path)
    try {
        $entry = $zip.GetEntry('fabric.mod.json')
        if (-not $entry) { return $false }
        $reader = [IO.StreamReader]::new($entry.Open())
        try { $metadata = $reader.ReadToEnd() | ConvertFrom-Json }
        finally { $reader.Dispose() }
        return $metadata.id -in @('utilityclient', 'cheatclient')
    } finally { $zip.Dispose() }
}
function Test-Injector([string]$Path) {
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { return $false }
    $zip = [IO.Compression.ZipFile]::OpenRead($Path)
    try {
        $entry = $zip.GetEntry('META-INF/MANIFEST.MF')
        if (-not $entry) { return $false }
        $reader = [IO.StreamReader]::new($entry.Open())
        try { $manifest = $reader.ReadToEnd() } finally { $reader.Dispose() }
        return $manifest -match 'Main-Class: com.baggute.cheatclient.injector.InjectorMain' -and
            $manifest -match 'Agent-Class: com.baggute.cheatclient.injector.agent.ClientAgent'
    } finally { $zip.Dispose() }
}
function Get-BundleChecksumEntries([string]$Text) {
    $entries = [Collections.Generic.Dictionary[string,string]]::new([StringComparer]::Ordinal)
    foreach ($line in ($Text -split "\r\n|\n|\r")) {
        if (-not $line.Trim()) { continue }
        if ($line.Length -lt 66 -or $line.Substring(0, 64) -notmatch '^[0-9a-fA-F]{64}$') { throw 'Invalid SHA256SUMS line.' }
        $name = $line.Substring(64).Trim().TrimStart('*')
        $parts = @($name.Split('/'))
        if (-not $name -or $name.Contains('\') -or $name.Contains(':') -or $name.StartsWith('/') -or
            ($parts -contains '') -or ($parts -contains '.') -or ($parts -contains '..')) {
            throw 'Invalid SHA256SUMS member path.'
        }
        if ($name -eq 'SHA256SUMS' -or $entries.ContainsKey($name)) { throw "Invalid or duplicate SHA256SUMS member: $name" }
        $entries.Add($name, $line.Substring(0, 64).ToLowerInvariant())
    }
    return ,$entries
}
function Test-BundleChecksums($Archive) {
    $manifest = $Archive.GetEntry('SHA256SUMS')
    if (-not $manifest) { throw 'Bundle SHA256SUMS is missing; use a complete verified release.' }
    $reader = [IO.StreamReader]::new($manifest.Open())
    try { $text = $reader.ReadToEnd() } finally { $reader.Dispose() }
    $expected = Get-BundleChecksumEntries $text
    $seen = [Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
    $files = [Collections.Generic.Dictionary[string,object]]::new([StringComparer]::Ordinal)
    $total = [long]0
    foreach ($item in $Archive.Entries) {
        if (-not $seen.Add($item.FullName)) { throw "Duplicate bundle member: $($item.FullName)" }
        if ($item.FullName -eq 'SHA256SUMS') { continue }
        if ($item.FullName.EndsWith('/') -or $item.FullName.EndsWith('\')) { continue }
        $files.Add($item.FullName, $item)
        $total += $item.Length
    }
    if ($Archive.Entries.Count -gt 25000 -or $total -gt 536870912) { throw 'Bundle expansion limit exceeded.' }
    if ($files.Count -ne $expected.Count) { throw 'Bundle checksum members do not match archive.' }
    foreach ($name in $expected.Keys) {
        if (-not $files.ContainsKey($name)) { throw "Bundle checksum member missing: $name" }
        $sha = [Security.Cryptography.SHA256]::Create()
        $stream = $files[$name].Open()
        try { $actual = ([BitConverter]::ToString($sha.ComputeHash($stream)) -replace '-', '').ToLowerInvariant() }
        finally { $stream.Dispose(); $sha.Dispose() }
        if ($actual -ne $expected[$name]) { throw "Bundle checksum mismatch: $name" }
    }
}
try {
    Write-Host '[1/6] Checking installation source'
    if (-not $From -and -not $Url) {
        $bundles = @(Get-Item -Path (Join-Path $PSScriptRoot 'UtilityClient-*.zip') -ErrorAction SilentlyContinue)
        if ($bundles.Count -eq 1) { $From = $bundles[0].FullName }
        elseif ((Test-Path -LiteralPath (Join-Path $PSScriptRoot 'cheatclient.jar')) -and (Test-Path -LiteralPath (Join-Path $PSScriptRoot 'injector.jar'))) {
            $From = Join-Path $work 'local.zip'
            $localStage = Join-Path $work 'local'
            New-Item -ItemType Directory -Path $localStage | Out-Null
            Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'cheatclient.jar'), (Join-Path $PSScriptRoot 'injector.jar') -Destination $localStage
            $localHashes = @(foreach ($name in @('cheatclient.jar', 'injector.jar')) {
                $hash = (Get-FileHash -LiteralPath (Join-Path $localStage $name) -Algorithm SHA256).Hash.ToLowerInvariant()
                "$hash  $name"
            })
            [IO.File]::WriteAllLines((Join-Path $localStage 'SHA256SUMS'), [string[]]$localHashes, [Text.UTF8Encoding]::new($false))
            [IO.Compression.ZipFile]::CreateFromDirectory($localStage, $From)
        }
    }
    Write-Host '[2/6] Reading installation package'
    $archive = Join-Path $work 'download.zip'
    if ($From) { Copy-Item -LiteralPath $From -Destination $archive }
    elseif ($Url) {
        if ($Url -match '^(?i)http://') { throw 'Plaintext http:// sources are not allowed; use an HTTPS URL or a local file.' }
        if ($Url -match '^(?i)https://') {
            $response = Invoke-WebRequest -Uri $Url -OutFile $archive -UseBasicParsing -PassThru
            $finalUri = $null
            if ($response -and $response.BaseResponse) {
                if ($response.BaseResponse.ResponseUri) { $finalUri = $response.BaseResponse.ResponseUri.AbsoluteUri }
                elseif ($response.BaseResponse.RequestMessage -and $response.BaseResponse.RequestMessage.RequestUri) { $finalUri = $response.BaseResponse.RequestMessage.RequestUri.AbsoluteUri }
            }
            if ($finalUri -and $finalUri -notmatch '^(?i)https://') { throw 'Download redirected to a non-HTTPS URL.' }
        }
        elseif (Test-Path -LiteralPath $Url -PathType Leaf) { Copy-Item -LiteralPath $Url -Destination $archive }
        else { throw 'Pass -From <file>, -Url <HTTPS URL or local file>, or set UC_URL.' }
    }
    else { throw 'Pass -From <file>, -Url <URL>, or set UC_URL.' }
    $client = Join-Path $work 'cheatclient.jar'
    $injector = Join-Path $work 'injector.jar'
    $zip = [IO.Compression.ZipFile]::OpenRead($archive)
    try {
        if ($zip.GetEntry('fabric.mod.json')) {
            Copy-Item -LiteralPath $archive -Destination $client
        } else {
            Test-BundleChecksums $zip
            foreach ($name in @('cheatclient.jar', 'injector.jar')) {
                $matches = @($zip.Entries | Where-Object { $_.Name -eq $name })
                if ($matches.Count -ne 1) { throw "Bundle requires exactly one $name" }
                [IO.Compression.ZipFileExtensions]::ExtractToFile($matches[0], (Join-Path $work $name), $true)
            }
        }
    } finally { $zip.Dispose() }
    Write-Host '[3/6] Validating client and injector'
    if (-not (Test-Client $client)) { throw 'Artifact has the wrong client mod identity.' }
    if ((Test-Path -LiteralPath $injector) -and -not (Test-Injector $injector)) { throw 'Invalid injector JAR.' }
    if ($ModsDir -and -not (Test-Path -LiteralPath $ModsDir -PathType Container)) { throw '-ModsDir must name an existing Fabric instance mods folder.' }
    Write-Host '[4/6] Installing client and injector'
    New-Item -ItemType Directory -Force -Path $root | Out-Null
    $hasInjector = (Test-Path -LiteralPath $injector -PathType Leaf) -or (Test-Injector (Join-Path $root 'injector.jar'))
    $launcher = Join-Path $root 'run.cmd'
    if ($hasInjector) {
        $launcherSource = Join-Path $work 'run.cmd'
        @'
@echo off
chcp 65001 >nul
setlocal
set "DIR=%~dp0"
set "UCJAVA="
if exist "%DIR%java.path" set /p "UCJAVA="<"%DIR%java.path"
if defined UCJAVA (
  "%UCJAVA%" -jar "%DIR%injector.jar" %*
) else if defined JAVA_HOME (
  "%JAVA_HOME%\bin\java.exe" -jar "%DIR%injector.jar" %*
) else (
  java -jar "%DIR%injector.jar" %*
)
set "RESULT=%ERRORLEVEL%"
endlocal & exit /b %RESULT%
'@ | ForEach-Object { [IO.File]::WriteAllText($launcherSource, $_, [Text.UTF8Encoding]::new($false)) }
    }
    $installPlan = [Collections.Generic.List[object]]::new()
    $installPlan.Add([pscustomobject]@{ Source = $client; Destination = (Join-Path $root 'cheatclient.jar') })
    if (Test-Path -LiteralPath $injector) {
        $installPlan.Add([pscustomobject]@{ Source = $injector; Destination = (Join-Path $root 'injector.jar') })
    }
    if ($ModsDir -and -not [IO.Path]::GetFullPath((Join-Path $ModsDir 'cheatclient.jar')).Equals(
            [IO.Path]::GetFullPath((Join-Path $root 'cheatclient.jar')), [StringComparison]::OrdinalIgnoreCase)) {
        $installPlan.Add([pscustomobject]@{ Source = $client; Destination = (Join-Path $ModsDir 'cheatclient.jar') })
    }
    if ($hasInjector) { $installPlan.Add([pscustomobject]@{ Source = $launcherSource; Destination = $launcher }) }
    $stagedInstalls = [Collections.Generic.List[object]]::new()
    try {
        foreach ($item in $installPlan) {
            $destinationDir = [IO.Path]::GetDirectoryName([IO.Path]::GetFullPath($item.Destination))
            $suffix = [guid]::NewGuid().ToString('N')
            $stagePath = Join-Path $destinationDir ("uc-stage-" + $suffix + '.tmp')
            $backupPath = Join-Path $destinationDir ("uc-backup-" + $suffix + '.tmp')
            $existed = Test-Path -LiteralPath $item.Destination
            $stagedInstalls.Add([pscustomobject]@{ Destination = $item.Destination; Stage = $stagePath; Backup = $backupPath; Existed = $existed; Committed = $false })
            if ($existed) { Copy-Item -LiteralPath $item.Destination -Destination $backupPath }
            Copy-Item -LiteralPath $item.Source -Destination $stagePath
        }
        foreach ($item in $stagedInstalls) {
            if ($item.Existed) { [IO.File]::Replace($item.Stage, $item.Destination, $item.Backup) }
            else { [IO.File]::Move($item.Stage, $item.Destination) }
            $item.Committed = $true
        }
    } catch {
        $installFailure = $_
        $rollbackFailures = [Collections.Generic.List[string]]::new()
        for ($itemIndex = $stagedInstalls.Count - 1; $itemIndex -ge 0; $itemIndex--) {
            $item = $stagedInstalls[$itemIndex]
            if (-not $item.Committed) { continue }
            try {
                if ($item.Existed) { [IO.File]::Replace($item.Backup, $item.Destination, $item.Stage) }
                elseif (Test-Path -LiteralPath $item.Destination) { Remove-Item -LiteralPath $item.Destination -Force }
                $item.Committed = $false
            } catch { $rollbackFailures.Add($item.Backup) }
        }
        if ($rollbackFailures.Count -gt 0) {
            throw "Install failed; recovery backups retained at: $($rollbackFailures -join ', '). $installFailure"
        }
        throw $installFailure
    } finally {
        foreach ($item in $stagedInstalls) {
            if (Test-Path -LiteralPath $item.Stage) { Remove-Item -LiteralPath $item.Stage -Force }
            if (-not $item.Committed -and (Test-Path -LiteralPath $item.Backup)) { Remove-Item -LiteralPath $item.Backup -Force }
        }
    }
    foreach ($item in $stagedInstalls) {
        if (Test-Path -LiteralPath $item.Backup) { Remove-Item -LiteralPath $item.Backup -Force }
    }
    Write-Host '[5/6] Creating launcher'
    if ($hasInjector) {
        Write-Host "Installed into $root; launcher: $launcher"
    } else { Write-Host "Client installed into $root; this bare JAR contains no injector." }
    Write-Host '[6/6] Ready (Minecraft 26.2 needs Java 25, Fabric and Fabric API; menu: Right Control)'
} finally {
    $resolvedWork = [IO.Path]::GetFullPath($work)
    $resolvedTemp = [IO.Path]::GetFullPath($env:TEMP).TrimEnd([IO.Path]::DirectorySeparatorChar) + [IO.Path]::DirectorySeparatorChar
    if ($resolvedWork.StartsWith($resolvedTemp, [StringComparison]::OrdinalIgnoreCase)) {
        Remove-Item -LiteralPath $resolvedWork -Recurse -Force -ErrorAction SilentlyContinue
    }
}
