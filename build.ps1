<#
.SYNOPSIS
    构建 TimeTrack APK。

.PARAMETER Variant
    release（默认）：R8 压缩 + 资源压缩，约 1.2 MB，日常使用装这个。
    debug          ：不压缩、不混淆，约 9 MB；若 release 版出现异常，用它排查。

.PARAMETER Deliver
    验证正式 APK，推送已提交的 main 后交付版本化 APK，并清理旧的交付包。

.PARAMETER Offline
    使用 Gradle 本地缓存。此选项只影响构建，交付时的 Git 推送仍需联网。

.EXAMPLE
    .\build.ps1
    .\build.ps1 -Variant debug
    .\build.ps1 -Deliver
#>
param(
    [ValidateSet('debug', 'release')]
    [string]$Variant = 'release',
    [switch]$Deliver,
    [switch]$Offline
)

$ErrorActionPreference = 'Stop'

# TimeTrack 目录的上一级，同时包含 .toolchain
$root = Split-Path -Parent $PSScriptRoot
$toolchain = Join-Path $root '.toolchain'

if ($Deliver) {
    if ($Variant -ne 'release') { throw '交付功能只用于签名的正式版。' }
    $branch = git -C $PSScriptRoot branch --show-current
    if ($LASTEXITCODE -ne 0 -or $branch -ne 'main') { throw '请从本地 main 交付正式版。' }
    $changes = @(git -C $PSScriptRoot status --porcelain)
    if ($LASTEXITCODE -ne 0 -or $changes.Count -gt 0) { throw '请先提交要交付的改动。' }
    $releaseCommit = git -C $PSScriptRoot rev-parse --verify HEAD
    if ($LASTEXITCODE -ne 0) { throw '无法读取交付版本的提交。' }
}

if (-not $env:JAVA_HOME) {
    $java = Get-Command javac.exe -ErrorAction SilentlyContinue
    if ($java) { $env:JAVA_HOME = Split-Path -Parent (Split-Path -Parent $java.Source) }
}
if (-not $env:ANDROID_HOME) {
    $localSdk = Join-Path $toolchain 'android-sdk'
    $env:ANDROID_HOME = if (Test-Path -LiteralPath $localSdk) { $localSdk }
        elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT }
        else { Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
}
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
if (-not $env:GRADLE_USER_HOME -and (Test-Path -LiteralPath $toolchain)) {
    $env:GRADLE_USER_HOME = Join-Path $toolchain 'gradle-home'
}

if (-not $env:JAVA_HOME) { throw '找不到 JDK，请配置 JAVA_HOME 或将 javac 加入 PATH。' }
foreach ($p in @($env:JAVA_HOME, $env:ANDROID_HOME)) {
    if (-not (Test-Path -LiteralPath $p)) { throw "缺少必要路径：$p" }
}

# 优先用本地已装好的 Gradle；找不到才退回工程自带的 wrapper
# （wrapper 首次运行会把发行版下载到 GRADLE_USER_HOME，需要联网）。
$gradle = Join-Path $toolchain 'gradle-8.9\bin\gradle.bat'
if (-not (Test-Path $gradle)) {
    $gradle = Join-Path $PSScriptRoot 'gradlew.bat'
    if (-not (Test-Path $gradle)) { throw '既找不到本地 Gradle，也找不到 gradlew.bat' }
}

$task = if ($Variant -eq 'release') { 'assembleRelease' } else { 'assembleDebug' }
$gradleArgs = @('-p', $PSScriptRoot, '--console=plain')
if ($Offline) { $gradleArgs += '--offline' }
if ($Deliver) { $gradleArgs += @(':app:testDebugUnitTest', ':app:lintDebug') }
$gradleArgs += $task

Write-Host "==> $task" -ForegroundColor Cyan
& $gradle @gradleArgs
if ($LASTEXITCODE -ne 0) { throw "构建失败，退出码 $LASTEXITCODE" }

$apk = Join-Path $PSScriptRoot "app\build\outputs\apk\$Variant\app-$Variant.apk"
if (-not (Test-Path $apk)) { throw "构建已结束但找不到 APK：$apk" }

$sizeMb = [math]::Round((Get-Item $apk).Length / 1MB, 2)
Write-Host ''
Write-Host "==> 构建成功（$Variant）" -ForegroundColor Green
Write-Host "    APK : $apk"
Write-Host "    大小: $sizeMb MB"

if ($Deliver) {
    $releaseMetadata = Get-Content -Raw -LiteralPath (Join-Path (Split-Path -Parent $apk) 'output-metadata.json') | ConvertFrom-Json
    $releaseFile = $releaseMetadata.elements | Where-Object { $_.outputFile -eq 'app-release.apk' }
    $version = $releaseFile.versionName
    if ($releaseMetadata.applicationId -ne 'com.timetrack.app' -or $version -notmatch '^\d+\.\d+\.\d+$') {
        throw '无法识别正式 APK 的包名或版本。'
    }

    $sdkTools = Get-ChildItem -LiteralPath (Join-Path $env:ANDROID_HOME 'build-tools') -Directory |
        Where-Object { $_.Name -match '^\d+\.\d+\.\d+$' -and (Test-Path -LiteralPath (Join-Path $_.FullName 'apksigner.bat')) } |
        Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1
    if (-not $sdkTools) { throw '找不到 APK 签名校验工具。' }
    & (Join-Path $sdkTools.FullName 'apksigner.bat') verify --print-certs $apk
    if ($LASTEXITCODE -ne 0) { throw '正式 APK 未通过签名校验。' }

    $builtCommit = git -C $PSScriptRoot rev-parse --verify refs/heads/main
    if ($LASTEXITCODE -ne 0 -or $builtCommit -ne $releaseCommit) { throw '构建期间 main 发生变化，请重新交付。' }
    $changes = @(git -C $PSScriptRoot status --porcelain)
    if ($LASTEXITCODE -ne 0 -or $changes.Count -gt 0) { throw '构建期间工作区发生变化，请检查后重新交付。' }
    git -C $PSScriptRoot push origin refs/heads/main:refs/heads/main
    if ($LASTEXITCODE -ne 0) { throw '推送失败，交付包暂不替换。' }
    $remote = git -C $PSScriptRoot ls-remote --exit-code origin refs/heads/main
    if ($LASTEXITCODE -ne 0 -or ($remote -split '\s+')[0] -ne $builtCommit) {
        throw '远程 main 校验失败，交付包暂不替换。'
    }

    $deliveryApk = Join-Path $root "TimeTrack-$version.apk"
    Copy-Item -LiteralPath $apk -Destination $deliveryApk -ErrorAction Stop
    if ((Get-FileHash -LiteralPath $apk).Hash -ne (Get-FileHash -LiteralPath $deliveryApk).Hash) {
        throw '交付文件与已验签的 APK 不一致。'
    }
    $deliveryDirectories = @($root, (Join-Path $PSScriptRoot 'app\build\outputs\apk'))
    foreach ($directory in $deliveryDirectories) {
        Get-ChildItem -LiteralPath $directory -File -Filter 'TimeTrack-*.apk' | ForEach-Object {
            if ($_.Name -match '^TimeTrack-(\d+\.\d+\.\d+)\.apk$' -and [version]$Matches[1] -lt [version]$version) {
                Remove-Item -LiteralPath $_.FullName -ErrorAction Stop
                Write-Host "已清理 $($_.FullName)"
            }
        }
    }
    Write-Host "==> 已交付 $deliveryApk"
}
