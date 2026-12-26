$ErrorActionPreference = 'Stop'
$keystore = Join-Path (Get-Location) 'maxworld-release.jks'
$encoded = Join-Path (Get-Location) 'ANDROID_KEYSTORE_BASE64.txt'

Write-Host 'Creating the permanent MAXWORLD release-signing key.' -ForegroundColor Cyan
Write-Host 'Keep the .jks file and passwords in a safe backup. Do not commit them to GitHub.' -ForegroundColor Yellow

& keytool -genkeypair -v -keystore $keystore -alias maxworld -keyalg RSA -keysize 4096 -validity 10000
if ($LASTEXITCODE -ne 0) { throw 'keytool failed. Install a JDK and run this script again.' }

$bytes = [System.IO.File]::ReadAllBytes($keystore)
[System.IO.File]::WriteAllText($encoded, [Convert]::ToBase64String($bytes))
Write-Host ''
Write-Host "Keystore: $keystore"
Write-Host "Base64 secret value file: $encoded"
Write-Host 'Add these repository Actions secrets:' -ForegroundColor Green
Write-Host '  ANDROID_KEYSTORE_BASE64      = contents of ANDROID_KEYSTORE_BASE64.txt'
Write-Host '  ANDROID_KEYSTORE_PASSWORD    = keystore password you entered'
Write-Host '  ANDROID_KEY_ALIAS            = maxworld'
Write-Host '  ANDROID_KEY_PASSWORD         = key password you entered'
Write-Host 'Never upload the .jks file or its passwords to the repository.' -ForegroundColor Yellow
