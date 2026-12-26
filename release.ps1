param([switch]$Publish)
$ErrorActionPreference = "Stop"
Set-Location -LiteralPath $PSScriptRoot
$repo = 'EricZhouziRui/RPG-Engine-Android'
$build = Get-Content -Raw app/build.gradle.kts
$version = [regex]::Match($build, 'versionName = "([0-9]+\.[0-9]+\.[0-9]+)"').Groups[1].Value
$code = [regex]::Match($build, 'versionCode = (\d+)').Groups[1].Value
if (!$version -or !$code) { throw 'Missing version' }
$tools = Join-Path $env:ANDROID_HOME 'build-tools/35.0.0'
$release = 'app/build/outputs/apk/release/app-release.apk'
$cert = & "$tools/apksigner.bat" verify --print-certs $release
if ($LASTEXITCODE -or !($cert -match 'SHA-256 digest: 6b5cd2f7e8dd9a010df7aa383508bffa56f845a9d29a82c320fc28dffcdcef93')) {
    throw 'Unexpected signing certificate. Do not publish.'
}
$package = (& "$tools/aapt.exe" dump badging $release | Select-Object -First 1)
if (!$package.Contains("name='com.rpgengine.app' versionCode='$code' versionName='$version'")) { throw 'Version mismatch' }
$null = New-Item -ItemType Directory -Path dist -Force
$name = "RPG-Engine-$version-beta.apk"
Copy-Item -LiteralPath $release -Destination "dist/$name"
$hash = (Get-FileHash "dist/$name" -Algorithm SHA256).Hash.ToLowerInvariant()
"$hash  $name" | Set-Content -Encoding ascii "dist/$name.sha256"
Write-Output "$name  $hash"
if ($Publish) {
    if (git status --porcelain --untracked-files=no) { throw 'Commit and push changes first.' }
    $head = git rev-parse HEAD
    if (!$head -or (gh api "repos/$repo/commits/main" --jq .sha) -ne $head) { throw 'Remote revision mismatch' }
    gh release create "v$version" "dist/$name" "dist/$name.sha256" --repo $repo --target $head --latest --title "RPG Engine v$version" --generate-notes
    if ($LASTEXITCODE) { throw 'Publish failed' }
}
