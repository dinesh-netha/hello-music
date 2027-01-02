param(
    [string]$PackageName = "com.music.hellomusic",
    [string]$ActivityName = "com.music.hellomusic.MainActivity",
    [int]$Trials = 5
)

$ErrorActionPreference = "Stop"

if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
    Write-Error "adb not found in PATH. Install Android Platform Tools and connect a physical device."
}

$devices = adb devices | Select-String "\tdevice$"
if (-not $devices) {
    Write-Error "No connected physical Android device detected via adb devices."
}

$coldTimes = @()
$warmTimes = @()

for ($i = 1; $i -le $Trials; $i++) {
    adb shell am force-stop $PackageName | Out-Null
    Start-Sleep -Seconds 2
    $coldOut = adb shell am start -W -n "$PackageName/$ActivityName"
    $total = ($coldOut | Select-String "TotalTime:\s*(\d+)").Matches.Groups[1].Value
    if ($total) { $coldTimes += [int]$total }

    Start-Sleep -Seconds 2
    adb shell input keyevent KEYCODE_HOME | Out-Null
    Start-Sleep -Seconds 1
    $warmOut = adb shell am start -W -n "$PackageName/$ActivityName"
    $warmTotal = ($warmOut | Select-String "TotalTime:\s*(\d+)").Matches.Groups[1].Value
    if ($warmTotal) { $warmTimes += [int]$warmTotal }
}

$memInfo = adb shell dumpsys meminfo $PackageName | Select-String "TOTAL PSS:"
$gfxInfo = adb shell dumpsys gfxinfo $PackageName | Select-String "Janky frames:|Total frames rendered:"

[ordered]@{
    packageName = $PackageName
    trials = $Trials
    coldStartTotalTimeMs = $coldTimes
    warmStartTotalTimeMs = $warmTimes
    memorySummary = ($memInfo | ForEach-Object { $_.ToString().Trim() })
    gfxSummary = ($gfxInfo | ForEach-Object { $_.ToString().Trim() })
} | ConvertTo-Json -Depth 4
