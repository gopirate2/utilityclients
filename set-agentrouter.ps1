# set-agentrouter.ps1
# Re-points Claude Code at AgentRouter only and syncs the key from
# the user env var AGENT_ROUTER_API_KEY into ~/.claude/settings.json.
#
#   .\set-agentrouter.ps1                 # sync from AGENT_ROUTER_API_KEY
#   .\set-agentrouter.ps1 -Key sk-xxxx    # set a new key everywhere

param(
    [string]$Key = $env:AGENT_ROUTER_API_KEY,
    [string]$BaseUrl = "https://agentrouter.org",
    [string]$Model = "claude-opus-4-8"
)

if (-not $Key) { throw "No key. Pass -Key sk-... or set AGENT_ROUTER_API_KEY." }
if ($Key -notmatch '^sk-[A-Za-z0-9]{20,}$') { throw "Key does not look like an AgentRouter token (sk-...)." }

# user-level env, survives reboot, applies to every new terminal
[Environment]::SetEnvironmentVariable("AGENT_ROUTER_API_KEY", $Key, "User")
[Environment]::SetEnvironmentVariable("ANTHROPIC_BASE_URL", $BaseUrl, "User")
[Environment]::SetEnvironmentVariable("ANTHROPIC_AUTH_TOKEN", $Key, "User")
[Environment]::SetEnvironmentVariable("ANTHROPIC_API_KEY", $Key, "User")
[Environment]::SetEnvironmentVariable("ANTHROPIC_MODEL", $Model, "User")
[Environment]::SetEnvironmentVariable("ANTHROPIC_SMALL_FAST_MODEL", $Model, "User")
[Environment]::SetEnvironmentVariable("CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC", "1", "User")

# current process so this session is already pointed right
$env:ANTHROPIC_BASE_URL = $BaseUrl
$env:ANTHROPIC_AUTH_TOKEN = $Key
$env:ANTHROPIC_API_KEY = $Key
$env:ANTHROPIC_MODEL = $Model
$env:ANTHROPIC_SMALL_FAST_MODEL = $Model

# ~/.claude/settings.json - wins over shell env inside Claude Code
$dir = Join-Path $env:USERPROFILE ".claude"
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$settingsPath = Join-Path $dir "settings.json"

$routerSettings = [ordered]@{
    env = [ordered]@{
        ANTHROPIC_BASE_URL                         = $BaseUrl
        ANTHROPIC_AUTH_TOKEN                       = $Key
        ANTHROPIC_API_KEY                          = $Key
        ANTHROPIC_MODEL                            = $Model
        ANTHROPIC_SMALL_FAST_MODEL                 = $Model
        ANTHROPIC_DEFAULT_OPUS_MODEL               = $Model
        ANTHROPIC_DEFAULT_SONNET_MODEL             = $Model
        ANTHROPIC_DEFAULT_HAIKU_MODEL              = $Model
        CLAUDE_CODE_ENABLE_GATEWAY_MODEL_DISCOVERY = "1"
        CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC   = "1"
        DISABLE_TELEMETRY                          = "1"
        DISABLE_ERROR_REPORTING                    = "1"
        DISABLE_AUTOUPDATER                        = "1"
        DISABLE_BUG_COMMAND                        = "1"
        CLAUDE_CODE_DISABLE_UPDATE_CHECK           = "1"
    }
    model             = $Model
    includeCoAuthoredBy = $false
}
$settings = if (Test-Path -LiteralPath $settingsPath) {
    Get-Content -LiteralPath $settingsPath -Raw | ConvertFrom-Json
} else { [pscustomobject]@{} }
if (-not $settings.PSObject.Properties['env']) { $settings | Add-Member -NotePropertyName env -NotePropertyValue ([pscustomobject]@{}) }
foreach ($routerKey in $routerSettings.env.Keys) {
    $settings.env | Add-Member -NotePropertyName $routerKey -NotePropertyValue $routerSettings.env[$routerKey] -Force
}
foreach ($routerKey in @('model', 'includeCoAuthoredBy')) {
    $settings | Add-Member -NotePropertyName $routerKey -NotePropertyValue $routerSettings[$routerKey] -Force
}
$settingsJson = $settings | ConvertTo-Json -Depth 64
$null = $settingsJson | ConvertFrom-Json
$settingsStage = Join-Path $dir ("settings-" + [guid]::NewGuid().ToString('N') + '.tmp')
$settingsBackup = $settingsStage + '.backup'
$settingsCommitted = $false
try {
    [IO.File]::WriteAllText($settingsStage, $settingsJson, [Text.UTF8Encoding]::new($false))
    if (Test-Path -LiteralPath $settingsPath) { [IO.File]::Replace($settingsStage, $settingsPath, $settingsBackup) }
    else { [IO.File]::Move($settingsStage, $settingsPath) }
    $settingsCommitted = $true
} finally {
    if (Test-Path -LiteralPath $settingsStage) { Remove-Item -LiteralPath $settingsStage -Force }
    if ($settingsCommitted -and (Test-Path -LiteralPath $settingsBackup)) { Remove-Item -LiteralPath $settingsBackup -Force }
}

Write-Host "settings.json -> $settingsPath"
Write-Host "base url      -> $BaseUrl"

# live check against the Anthropic-compatible route
$body = @{
    model      = $Model
    max_tokens = 16
    messages   = @(@{ role = "user"; content = "reply OK" })
} | ConvertTo-Json -Depth 6

try {
    $r = Invoke-WebRequest -Uri "$BaseUrl/v1/messages" -Method POST `
        -Headers @{ Authorization = "Bearer $Key"; "anthropic-version" = "2023-06-01" } `
        -ContentType "application/json" -Body $body -TimeoutSec 30 -UseBasicParsing
    Write-Host "auth          -> OK ($($r.StatusCode))"
    Write-Host ($r.Content)
}
catch {
    $code = $null; $txt = ""
    try { $code = $_.Exception.Response.StatusCode.value__ } catch {}
    try { $sr = New-Object IO.StreamReader($_.Exception.Response.GetResponseStream()); $txt = $sr.ReadToEnd() } catch {}
    Write-Host "auth          -> FAILED ($code) $($_.Exception.Message)"
    if ($txt) { Write-Host $txt }
    if ($code -eq 401) { Write-Host "401 = key rejected. Regenerate at https://agentrouter.org/console/token and rerun with -Key." }
}
