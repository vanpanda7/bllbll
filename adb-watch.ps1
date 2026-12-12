param(
    [string]$TvIp = "192.168.30.30",
    [int]$Port = 5555,
    [string]$Apk = "",
    [int]$IntervalSec = 5
)

# 小米电视的「ADB 调试」在待机后可能被固件关掉，电视端重新打开后这个脚本会自动连上，
# 不用再手动敲 adb connect。
#
# 用法：
#   .\adb-watch.ps1                     # 只连接，一直等
#   .\adb-watch.ps1 -Apk D:\x.apk       # 连上后顺手装这个包
#   .\adb-watch.ps1 -TvIp 192.168.30.30

$adb = "S:\tools\platform-tools\adb.exe"
if (-not (Test-Path $adb)) {
    $adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
}
if (-not $adb) {
    Write-Host "找不到 adb，请检查 platform-tools 路径" -ForegroundColor Red
    exit 1
}

$target = "${TvIp}:${Port}"
Write-Host "监视 $target（每 ${IntervalSec}s 探测一次，Ctrl+C 退出）" -ForegroundColor Cyan
if ($Apk) {
    if (-not (Test-Path $Apk)) {
        Write-Host "APK 不存在: $Apk" -ForegroundColor Red
        exit 1
    }
    Write-Host "连上后将安装: $Apk" -ForegroundColor Cyan
}

$done = $false
while ($true) {
    $line = (& $adb devices 2>&1 | Select-String ([regex]::Escape($target))).Line
    if ($line -match "\sdevice$") {
        if (-not $done) {
            Write-Host "[$(Get-Date -Format 'HH:mm:ss')] 已连接 $target" -ForegroundColor Green
            if ($Apk) {
                Write-Host "安装中…" -ForegroundColor Yellow
                & $adb -s $target install -r $Apk 2>&1 | ForEach-Object { "  $_" }
            }
            $done = $true
        }
    }
    elseif ($line -match "unauthorized") {
        Write-Host "[$(Get-Date -Format 'HH:mm:ss')] 等待电视上点『允许』…" -ForegroundColor Yellow
    }
    else {
        $r = (& $adb connect $target 2>&1) -join ""
        if ($r -match "connected to") {
            Write-Host "[$(Get-Date -Format 'HH:mm:ss')] $r" -ForegroundColor Green
            $done = $false
        }
        else {
            Write-Host "[$(Get-Date -Format 'HH:mm:ss')] 未就绪（请在电视上开启 ADB 调试）" -ForegroundColor DarkGray
        }
    }
    Start-Sleep -Seconds $IntervalSec
}
