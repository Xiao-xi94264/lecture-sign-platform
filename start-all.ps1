<#
    校园讲座签到与反馈平台（G12）一键启动
    ------------------------------------------------------------
    启动顺序：MySQL 服务 -> 后端 8080 -> 前端 5173
    已在运行的环节自动跳过，不重复启动。

    用法（在本文件所在目录）：
        .\start-all.ps1              启动全部
        .\start-all.ps1 -Stop        停止由本脚本启动的进程
        .\start-all.ps1 -Restart     先停再起
        .\start-all.ps1 -NoBrowser   不自动打开浏览器
#>
param(
    [switch]$Stop,
    [switch]$Restart,
    [switch]$NoBrowser
)

$ErrorActionPreference = 'Continue'
$root   = Split-Path -Parent $MyInvocation.MyCommand.Path
$logDir = Join-Path $root '.runlogs'
if (-not (Test-Path $logDir)) { New-Item -ItemType Directory -Path $logDir | Out-Null }
$pidFile = Join-Path $logDir 'pids.json'

function Write-Step($msg) { Write-Host ("[{0}] {1}" -f (Get-Date -Format 'HH:mm:ss'), $msg) }
function Write-Ok($msg)   { Write-Host ("  OK   {0}" -f $msg) -ForegroundColor Green }
function Write-Warn2($msg){ Write-Host ("  !!   {0}" -f $msg) -ForegroundColor Yellow }
function Write-Bad($msg)  { Write-Host ("  XX   {0}" -f $msg) -ForegroundColor Red }

function Test-Port($port) {
    # 用 TCP 直连测试，毫秒级返回；Get-NetTCPConnection 在本机会卡十几秒
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $async = $client.BeginConnect('127.0.0.1', $port, $null, $null)
        if ($async.AsyncWaitHandle.WaitOne(400)) {
            $client.EndConnect($async)
            return $true
        }
        return $false
    } catch {
        return $false
    } finally {
        $client.Close()
    }
}

function Wait-Port($port, $seconds) {
    for ($i = 0; $i -lt $seconds; $i++) {
        if (Test-Port $port) { return $true }
        Start-Sleep -Seconds 1
    }
    return $false
}

function Stop-ByPidFile {
    if (-not (Test-Path $pidFile)) {
        Write-Step '没有记录到脚本启动的进程（可能服务是 IDEA / 手动启动的）'
        return
    }
    try {
        $rec = Get-Content $pidFile -Raw -Encoding UTF8 | ConvertFrom-Json
    } catch {
        Write-Warn2 '进程记录文件损坏，已删除'
        Remove-Item $pidFile -Force
        return
    }
    foreach ($name in @('backend', 'frontend')) {
        $procId = $rec.$name
        if ($procId) {
            $p = Get-Process -Id $procId -ErrorAction SilentlyContinue
            if ($p) {
                Write-Step ("停止 {0}（PID {1}）" -f $name, $procId)
                try { Stop-Process -Id $procId -Force -ErrorAction Stop; Write-Ok '已停止' }
                catch { Write-Warn2 ("停止失败：" + $_.Exception.Message) }
            } else {
                Write-Step ("{0}（PID {1}）已不在运行" -f $name, $procId)
            }
        }
    }
    Remove-Item $pidFile -Force -ErrorAction SilentlyContinue
}

# ============ 停止模式 ============
if ($Stop -and -not $Restart) {
    Write-Host ''
    Write-Host '  === 停止服务 ===' -ForegroundColor Cyan
    Stop-ByPidFile
    Write-Host ''
    exit 0
}
if ($Restart) {
    Write-Host ''
    Write-Host '  === 重启：先停止 ===' -ForegroundColor Cyan
    Stop-ByPidFile
    Start-Sleep -Seconds 2
}

Write-Host ''
Write-Host '  ============================================' -ForegroundColor Cyan
Write-Host '   校园讲座签到与反馈平台  G12   一键启动' -ForegroundColor Cyan
Write-Host '  ============================================' -ForegroundColor Cyan
Write-Host ''

$report = [ordered]@{}
$startedPids = [ordered]@{}

# ============ 1. MySQL ============
Write-Step '检查 MySQL 数据库（3306）'
if (Test-Port 3306) {
    Write-Ok 'MySQL 已在运行'
    $report['数据库'] = '已就绪 (3306)'
} else {
    $svc = Get-Service -Name 'MySQL80' -ErrorAction SilentlyContinue
    if ($svc) {
        Write-Step 'MySQL80 服务未监听，尝试启动服务'
        try {
            Start-Service -Name 'MySQL80' -ErrorAction Stop
            if (Wait-Port 3306 40) {
                Write-Ok 'MySQL 已启动'
                $report['数据库'] = '已启动 (3306)'
            } else {
                Write-Bad '服务已启动但端口仍不通，请检查 my.ini'
                $report['数据库'] = '启动失败'
            }
        } catch {
            Write-Bad ('无法启动 MySQL80 服务：' + $_.Exception.Message)
            Write-Warn2 '请以管理员身份运行，或手动打开「服务」启动 MySQL80'
            $report['数据库'] = '需手动启动'
        }
    } else {
        Write-Bad '未找到 MySQL80 服务'
        $report['数据库'] = '未找到服务'
    }
}

# ============ 2. 读取 .env ============
$envFile = Join-Path $root '.env'
if (Test-Path $envFile) {
    Get-Content $envFile -Encoding UTF8 | ForEach-Object {
        if ($_ -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$') {
            $k = $Matches[1]
            $v = $Matches[2].Trim()
            if ($v -match '^"(.*)"$') { $v = $Matches[1] }
            elseif ($v -match "^'(.*)'$") { $v = $Matches[1] }
            Set-Item -Path ("Env:" + $k) -Value $v
        }
    }
    Write-Step '.env 已载入'
} else {
    Write-Warn2 '未找到 .env，数据库密码与 JWT 密钥可能缺失'
}
# 库名统一为小写，避免 .env 里的大写写法连错库
$env:DB_NAME = 'lecturesignplatform'
if (-not $env:DB_USERNAME) { $env:DB_USERNAME = 'lsp' }

# ============ 3. 后端 ============
Write-Step '检查后端（8080）'
if (Test-Port 8080) {
    Write-Ok '后端已在本机运行（可能是 IDEA 里启动的），跳过启动'
    $report['后端'] = '已在运行 (8080)'
} else {
    # 找 JDK 21
    $java = $null
    $cands = @('C:\Users\蓝华贵\.workbuddy\binaries\java\jdk-21.0.5+11\bin\java.exe')
    $cands += (Get-ChildItem 'C:\Users\蓝华贵\.workbuddy\binaries\java' -Directory -Filter 'jdk-21*' -ErrorAction SilentlyContinue |
               ForEach-Object { Join-Path $_.FullName 'bin\java.exe' })
    $java = $cands | Where-Object { Test-Path $_ } | Select-Object -First 1
    if (-not $java) {
        $cmd = Get-Command java -ErrorAction SilentlyContinue
        if ($cmd) { $java = $cmd.Source }
    }

    $jar = Join-Path $root 'backend\target\lecture-sign-platform-backend.jar'
    if (-not $java) {
        Write-Bad '找不到 JDK 21，无法启动后端'
        $report['后端'] = '缺 JDK 21'
    } elseif (-not (Test-Path $jar)) {
        Write-Bad ('找不到 jar：' + $jar)
        Write-Warn2 '请先在 IDEA 里 Maven 打包，或执行 backend\mvnw.cmd clean package -DskipTests'
        $report['后端'] = '缺 jar'
    } else {
        $ts  = Get-Date -Format 'yyyyMMdd-HHmmss'
        $out = Join-Path $logDir ("backend-$ts.log")
        $err = Join-Path $logDir ("backend-$ts.err.log")
        Write-Step '启动后端 jar（日志写入 .runlogs）'
        $t0 = Get-Date
        $bp = Start-Process -FilePath $java `
                            -ArgumentList @('-jar', $jar) `
                            -WorkingDirectory $root `
                            -RedirectStandardOutput $out `
                            -RedirectStandardError $err `
                            -WindowStyle Hidden -PassThru
        $startedPids['backend'] = $bp.Id
        if (Wait-Port 8080 90) {
            $sec = [int]((Get-Date) - $t0).TotalSeconds
            Write-Ok ("后端已启动（PID {0}，用时 {1} 秒）" -f $bp.Id, $sec)
            $report['后端'] = '已启动 (8080)'
        } else {
            Write-Bad '后端 90 秒内未监听 8080，请看日志：'
            Write-Host ('       ' + $out) -ForegroundColor DarkGray
            if (Test-Path $err) {
                Get-Content $err -Tail 8 -Encoding UTF8 | ForEach-Object { Write-Host ('       ' + $_) -ForegroundColor DarkGray }
            }
            $report['后端'] = '启动失败'
        }
    }
}

# ============ 4. 前端 ============
Write-Step '检查前端（5173）'
if (Test-Port 5173) {
    Write-Ok '前端已在运行，跳过启动'
    $report['前端'] = '已在运行 (5173)'
} else {
    $node = 'C:\Program Files\nodejs\node.exe'
    if (-not (Test-Path $node)) {
        $cmd = Get-Command node -ErrorAction SilentlyContinue
        if ($cmd) { $node = $cmd.Source }
    }
    $feDir = Join-Path $root 'frontend'
    $vite  = Join-Path $feDir 'node_modules\vite\bin\vite.js'

    if (-not $node) {
        Write-Bad '找不到 Node.js，无法启动前端'
        $report['前端'] = '缺 Node.js'
    } elseif (-not (Test-Path $vite)) {
        Write-Bad '找不到 vite，先安装依赖：'
        Write-Host ('       cd "{0}" ; npm install' -f $feDir) -ForegroundColor DarkGray
        $report['前端'] = '缺依赖'
    } else {
        $ts  = Get-Date -Format 'yyyyMMdd-HHmmss'
        $out = Join-Path $logDir ("frontend-$ts.log")
        $err = Join-Path $logDir ("frontend-$ts.err.log")
        Write-Step '启动前端 Vite（日志写入 .runlogs）'
        $fp = Start-Process -FilePath $node `
                            -ArgumentList @($vite, '--port', '5173', '--host', '127.0.0.1') `
                            -WorkingDirectory $feDir `
                            -RedirectStandardOutput $out `
                            -RedirectStandardError $err `
                            -WindowStyle Hidden -PassThru
        $startedPids['frontend'] = $fp.Id
        if (Wait-Port 5173 60) {
            Write-Ok ("前端已启动（PID {0}）" -f $fp.Id)
            $report['前端'] = '已启动 (5173)'
        } else {
            Write-Bad '前端 60 秒内未监听 5173，请看日志：'
            Write-Host ('       ' + $out) -ForegroundColor DarkGray
            $report['前端'] = '启动失败'
        }
    }
}

# ============ 5. 记录 PID（与历史记录合并，避免覆盖另一端）============
if ($startedPids.Count -gt 0) {
    $merged = @{}
    if (Test-Path $pidFile) {
        try {
            $old = Get-Content $pidFile -Raw -Encoding UTF8 | ConvertFrom-Json
            foreach ($prop in $old.PSObject.Properties) { $merged[$prop.Name] = $prop.Value }
        } catch { }
    }
    foreach ($k in $startedPids.Keys) { $merged[$k] = $startedPids[$k] }
    $merged | ConvertTo-Json | Set-Content -Path $pidFile -Encoding UTF8
}

# ============ 6. 汇总 ============
Write-Host ''
Write-Host '  ---------------- 启动结果 ----------------' -ForegroundColor Cyan
foreach ($k in $report.Keys) {
    Write-Host ("   {0,-6} {1}" -f $k, $report[$k])
}
Write-Host '  ------------------------------------------' -ForegroundColor Cyan
Write-Host ''
Write-Host '   前端地址：http://localhost:5173/login' -ForegroundColor White
Write-Host '   接口文档：http://localhost:8080/api/doc.html' -ForegroundColor White
Write-Host '   演示账号：admin / LSP@2026' -ForegroundColor White
Write-Host '   停止服务：.\start-all.ps1 -Stop' -ForegroundColor DarkGray
Write-Host ''

if (-not $NoBrowser) {
    Start-Sleep -Seconds 1
    Start-Process 'http://localhost:5173/login'
}
