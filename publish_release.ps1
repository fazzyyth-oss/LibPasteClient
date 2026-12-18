[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$Repo,
    [string]$Version = "",
    [string]$Notes = "",
    [string]$NotesFile = "",
    [string]$Token = "",
    [switch]$NoPublish
)

$ErrorActionPreference = "Stop"
$LoaderDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$RootDir = Split-Path -Parent $LoaderDir
$ApkPath = Join-Path $RootDir "LibPasteLoader.apk"
$ManifestPath = Join-Path $LoaderDir "AndroidManifest.xml"
$ConfigPath = Join-Path $LoaderDir "update_config.properties"
$AssetName = "LibPasteLoader.apk"

function Fail([string]$Message) {
    Write-Host "ERROR: $Message" -ForegroundColor Red
    exit 1
}

if ($Repo -notmatch '^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$') { Fail "Repo must be owner/repo, got: $Repo" }
if (-not (Test-Path -LiteralPath $ManifestPath)) { Fail "AndroidManifest.xml not found" }
if (-not (Test-Path -LiteralPath $ConfigPath)) { Fail "update_config.properties not found" }

if (-not $NoPublish -and -not $Token) { $Token = $env:GITHUB_TOKEN }
if (-not $NoPublish -and -not $Token) {
    Fail "Set GITHUB_TOKEN env var or pass -Token (needs permission to create releases and upload assets)."
}

if ($NotesFile) {
    if (-not (Test-Path -LiteralPath $NotesFile)) { Fail "Notes file not found: $NotesFile" }
    $Notes = [IO.File]::ReadAllText((Resolve-Path -LiteralPath $NotesFile).Path, [Text.Encoding]::UTF8)
}

[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$apiBase = "https://api.github.com/repos/$Repo"
$headers = @{
    "Authorization"         = "Bearer $Token"
    "Accept"                = "application/vnd.github+json"
    "User-Agent"            = "LibPasteReleaseScript"
    "X-GitHub-Api-Version"  = "2022-11-28"
}

function Invoke-GitHub([string]$Method, [string]$Uri, $Body = $null) {
    $req = @{
        Method          = $Method
        Uri             = $Uri
        Headers         = $headers
        UseBasicParsing = $true
        TimeoutSec      = 120
    }
    if ($null -ne $Body) {
        $req["Body"] = $Body
        $req["ContentType"] = "application/json; charset=utf-8"
    }
    try {
        return Invoke-RestMethod @req
    } catch {
        $code = 0
        try { if ($_.Exception.Response) { $code = [int]$_.Exception.Response.StatusCode } } catch { }
        Fail ("GitHub API error on {0} {1}: HTTP {2} {3}" -f $Method, $Uri, $code, $_.Exception.Message)
    }
}

function Get-ReleaseByTag([string]$Tag) {
    try {
        return Invoke-RestMethod -Method Get -Uri "$apiBase/releases/tags/$Tag" -Headers $headers -UseBasicParsing -TimeoutSec 60
    } catch {
        $code = 0
        try { if ($_.Exception.Response) { $code = [int]$_.Exception.Response.StatusCode } } catch { }
        if ($code -eq 404) { return $null }
        Fail ("GitHub API error on GET release by tag: HTTP {0} {1}" -f $code, $_.Exception.Message)
    }
}

if (-not $NoPublish) {
    Invoke-GitHub "GET" $apiBase | Out-Null
    Write-Host "GitHub repo OK: $Repo"
}

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$manifest = [IO.File]::ReadAllText($ManifestPath, [Text.Encoding]::UTF8)
$mVer = [regex]::Match($manifest, 'android:versionName="([^"]+)"')
$mCode = [regex]::Match($manifest, 'android:versionCode="(\d+)"')
if (-not $mVer.Success -or -not $mCode.Success) { Fail "versionName/versionCode not found in AndroidManifest.xml" }
$manifestVersion = $mVer.Groups[1].Value
$versionCode = [int]$mCode.Groups[1].Value

if (-not $Version) { $Version = $manifestVersion }
$Version = $Version.Trim()
$Version = $Version -replace '^[vV]', ''
if ($Version -notmatch '^\d+(\.\d+){0,3}$') { Fail "Version must look like 1.2 or 1.2.3, got: $Version" }

if ($Version -ne $manifestVersion) {
    $oldCode = $versionCode
    $versionCode = $versionCode + 1
    $manifest = [regex]::Replace($manifest, 'android:versionName="[^"]+"', ('android:versionName="' + $Version + '"'))
    $manifest = [regex]::Replace($manifest, 'android:versionCode="\d+"', ('android:versionCode="' + $versionCode + '"'))
    [IO.File]::WriteAllText($ManifestPath, $manifest, $utf8NoBom)
    Write-Host "Manifest bumped: versionName $manifestVersion -> $Version, versionCode $oldCode -> $versionCode"
} else {
    Write-Host "Manifest already at version $Version (versionCode $versionCode)"
}

$config = [IO.File]::ReadAllText($ConfigPath, [Text.Encoding]::UTF8)
if ($config -notmatch '(?m)^\s*repo\s*=') { Fail "No 'repo=' line in update_config.properties" }
$config = [regex]::Replace($config, '(?m)^\s*repo\s*=.*$', ('repo=' + $Repo))
if ($config -match '(?m)^\s*asset\s*=') {
    $config = [regex]::Replace($config, '(?m)^\s*asset\s*=.*$', ('asset=' + $AssetName))
} else {
    $config = $config.TrimEnd() + "`nasset=" + $AssetName + "`n"
}
[IO.File]::WriteAllText($ConfigPath, $config, $utf8NoBom)
Write-Host "Config repo set to $Repo"

Write-Host "Building LibPasteLoader.apk..."
$stamp = [Guid]::NewGuid().ToString("N")
$outLog = Join-Path $env:TEMP ("libpaste_build_" + $stamp + ".out.log")
$errLog = Join-Path $env:TEMP ("libpaste_build_" + $stamp + ".err.log")
$bat = Join-Path $LoaderDir "build_loader.bat"
$proc = Start-Process -FilePath "cmd.exe" -ArgumentList ("/c `"" + $bat + "`"") -Wait -PassThru -NoNewWindow -RedirectStandardOutput $outLog -RedirectStandardError $errLog
$stdout = ""
$stderr = ""
if (Test-Path -LiteralPath $outLog) { $stdout = [IO.File]::ReadAllText($outLog, [Text.Encoding]::UTF8); Remove-Item -LiteralPath $outLog -Force }
if (Test-Path -LiteralPath $errLog) { $stderr = [IO.File]::ReadAllText($errLog, [Text.Encoding]::UTF8); Remove-Item -LiteralPath $errLog -Force }
if ($proc.ExitCode -ne 0 -or $stdout -notmatch 'BUILD_OK' -or -not (Test-Path -LiteralPath $ApkPath)) {
    if ($stdout) { Write-Host $stdout.TrimEnd() }
    if ($stderr) { Write-Host $stderr.TrimEnd() }
    Fail "Build failed (rc=$($proc.ExitCode))"
}
Write-Host "APK built: $ApkPath"
if ($NoPublish) {
    Write-Host "NoPublish set: release was not created."
    exit 0
}

$tag = "v$Version"
$releaseName = "LibPaste $Version"
$release = Get-ReleaseByTag $tag
if ($null -eq $release) {
    $createJson = @{ tag_name = $tag; name = $releaseName; body = $Notes; draft = $false; prerelease = $false } | ConvertTo-Json -Depth 3
    $release = Invoke-GitHub "POST" "$apiBase/releases" ([Text.Encoding]::UTF8.GetBytes($createJson))
    Write-Host "Created release $tag"
} else {
    $updateJson = @{ name = $releaseName; body = $Notes } | ConvertTo-Json -Depth 3
    $release = Invoke-GitHub "PATCH" "$apiBase/releases/$($release.id)" ([Text.Encoding]::UTF8.GetBytes($updateJson))
    Write-Host "Updated existing release $tag"
    $assets = Invoke-GitHub "GET" "$apiBase/releases/$($release.id)/assets"
    foreach ($a in @($assets)) {
        if ($null -ne $a -and $a.name -eq $AssetName) {
            Invoke-GitHub "DELETE" "$apiBase/releases/assets/$($a.id)" | Out-Null
            Write-Host "Deleted old asset $($a.name)"
        }
    }
}

$uploadUri = "https://uploads.github.com/repos/$Repo/releases/$($release.id)/assets?name=$([Uri]::EscapeDataString($AssetName))"
try {
    $uploaded = Invoke-RestMethod -Method Post -Uri $uploadUri -Headers $headers -InFile $ApkPath -ContentType "application/vnd.android.package-archive" -TimeoutSec 900 -UseBasicParsing
} catch {
    $code = 0
    try { if ($_.Exception.Response) { $code = [int]$_.Exception.Response.StatusCode } } catch { }
    Fail ("Asset upload failed: HTTP {0} {1}" -f $code, $_.Exception.Message)
}
if ($null -eq $uploaded -or -not $uploaded.browser_download_url) { Fail "Asset upload returned no download URL" }

Write-Host "Release published: $tag"
Write-Host "Asset: $($uploaded.browser_download_url lignes)"
Write-Host "Page:  $($release.html_url)"
