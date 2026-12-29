# set-freegg.ps1
# Points Codex CLI at the FreeGG gateway (https://freegg.app) only.
# Validates the key, lists models, picks one, writes it into
# ~/.codex/config.toml and live-tests /v1/responses.
#
#   .\set-freegg.ps1 -Key sk-xxxx
#   .\set-freegg.ps1 -Key sk-xxxx -Model gpt-5.5
#   .\set-freegg.ps1                 # re-test with the key already in env

param(
    [string]$Key = $env:FREEGG_API_KEY,
    [string]$Model,
    [string]$BaseUrl = "https://freegg.app/v1"
)

if (-not $Key) {
    throw "No key. Pass -Key sk-... from https://freegg.app/dashboard/overview (API Keys page)."
}

$headers = @{ Authorization = "Bearer $Key" }

# ---- 1. validate + enumerate models -----------------------------------------
$models = @()
try {
    $r = Invoke-RestMethod -Uri "$BaseUrl/models" -Headers $headers -TimeoutSec 30
    $models = @($r.data | ForEach-Object { $_.id }) | Sort-Object -Unique
    Write-Host "auth      -> OK, $($models.Count) models visible"
}
catch {
    $code = $null
    try { $code = $_.Exception.Response.StatusCode.value__ } catch {}
    Write-Host "auth      -> FAILED ($code) $($_.Exception.Message)"
    if ($code -eq 401) {
        Write-Host "401 = key rejected. Regenerate at https://freegg.app/dashboard/overview and rerun."
    }
    return
}

if ($models.Count -eq 0) {
    Write-Host "no models returned by the gateway; aborting before touching config."
    return
}

# ---- 2. pick a model ---------------------------------------------------------
$preference = @(
    'gpt-5.5', 'gpt-5.5-codex', 'gpt-5.4', 'gpt-5', 'gpt-5-codex',
    'claude-opus-4-8', 'claude-opus-4-7', 'claude-sonnet-4-5',
    'deepseek-v4-flash', 'glm-5.3'
)
if (-not $Model) {
    foreach ($p in $preference) {
        if ($models -contains $p) { $Model = $p; break }
    }
}
if (-not $Model) {
    Write-Host "models available:"
    $models | ForEach-Object { Write-Host "  $_" }
    throw "No preferred model matched. Rerun with -Model <one from the list above>."
}
if ($models -notcontains $Model) {
    Write-Host "WARN      -> '$Model' is not in the gateway model list; it may 503."
}
Write-Host "model     -> $Model"

# ---- 3. persist the key ------------------------------------------------------
[Environment]::SetEnvironmentVariable("FREEGG_API_KEY", $Key, "User")
$env:FREEGG_API_KEY = $Key

# ---- 4. rewrite config.toml (surgical: only model + provider block) ----------
$cfg = Join-Path $env:USERPROFILE ".codex\config.toml"
if (-not (Test-Path $cfg)) { throw "No $cfg found. Run codex once so it creates its config, then rerun." }
Copy-Item $cfg "$cfg.bak-freegg" -Force

$raw = Get-Content $cfg -Raw

if ($raw -match '(?m)^model\s*=\s*".*?"') {
    $raw = $raw -replace '(?m)^model\s*=\s*".*?"', ('model = "' + $Model + '"')
} else {
    $raw = 'model = "' + $Model + '"' + "`n" + $raw
}

if ($raw -match '(?m)^model_provider\s*=\s*".*?"') {
    $raw = $raw -replace '(?m)^model_provider\s*=\s*".*?"', 'model_provider = "freegg"'
} else {
    $raw = 'model_provider = "freegg"' + "`n" + $raw
}

$providerBlock = @"
[model_providers.freegg]
name = "FreeGG"
base_url = "$BaseUrl"
env_key = "FREEGG_API_KEY"
wire_api = "responses"
"@

if ($raw -match '(?ms)^\[model_providers\.freegg\].*?(?=^\[|\z)') {
    $raw = $raw -replace '(?ms)^\[model_providers\.freegg\].*?(?=^\[|\z)', ($providerBlock.TrimEnd() + "`n`n")
} else {
    $raw = $raw.TrimEnd() + "`n`n" + $providerBlock
}

Set-Content -Path $cfg -Value $raw -Encoding UTF8
Write-Host "config    -> $cfg"

# ---- 5. live test (responses API; /v1/chat/completions is 410 Gone) ----------
$body = @{
    model             = $Model
    input             = "reply OK"
    max_output_tokens = 16
} | ConvertTo-Json -Depth 6

try {
    $t = Invoke-WebRequest -Uri "$BaseUrl/responses" -Method POST -Headers $headers `
        -ContentType "application/json" -Body $body -TimeoutSec 60 -UseBasicParsing
    Write-Host "responses -> OK ($($t.StatusCode))"
    $parsed = $t.Content | ConvertFrom-Json
    $text = ""
    foreach ($item in @($parsed.output)) {
        foreach ($c in @($item.content)) {
            if ($c.text) { $text += $c.text }
        }
    }
    if (-not $text) { $text = $parsed.output_text }
    Write-Host "reply     -> $text"
    Write-Host ""
    Write-Host "done. run: codex"
}
catch {
    $code = $null; $txt = ""
    try { $code = $_.Exception.Response.StatusCode.value__ } catch {}
    try { $sr = New-Object IO.StreamReader($_.Exception.Response.GetResponseStream()); $txt = $sr.ReadToEnd() } catch {}
    Write-Host "responses -> FAILED ($code) $($_.Exception.Message)"
    if ($txt) { Write-Host $txt }
    if ($code -eq 401) { Write-Host "401 = key rejected. Regenerate at https://freegg.app/dashboard/overview and rerun." }
    if ($code -eq 503) { Write-Host "503 = model '$Model' has no live channel. Try -Model with another id from the list." }
}
