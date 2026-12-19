<#
  一键启动 AI 中心（后端 + 管理台）。

  用法：
    .\start.ps1                     # 启动后端 8002 + 管理台预览 4174（后台运行）
    .\start.ps1 -Build              # 先重建后端 jar 与前端 dist，再启动
    .\start.ps1 -Dev                # 管理台改用 Vite 开发服务器（默认 5174，热更新）
    .\start.ps1 -BackendOnly        # 只启动后端
    .\start.ps1 -FrontendOnly       # 只启动管理台（后端需另行运行）
    .\start.ps1 -Open               # 就绪后用默认浏览器打开管理台地址
    .\start.ps1 -BackendPort 18002 -FrontendPort 15174
    .\start.ps1 -Build -Dev -Open

  行为：
    - 后端：java -jar backend\target\flyfish-aicenter-backend-0.1.0-SNAPSHOT.jar，后台隐藏运行。
    - 管理台：默认 node vite preview（产物在 frontend\dist）；-Dev 时改为 Vite 开发服务器。
    - 代理：管理台进程带 VITE_PROXY_TARGET=http://127.0.0.1:<BackendPort>。
    - 日志与 PID：.probe\run\ 下（已被 .gitignore 忽略）。
    - 已在运行的服务不重复启动；未加 -Build 时产物缺失会自动构建。
    - -Build 需要先执行 .\stop.ps1；运行中的 jar 被 Windows 锁定，无法重建。
    - 本脚本不删除 H2 数据（backend\data）。停止只执行 .\stop.ps1，不删库。
    - 字段密钥：优先用环境变量 AICENTER_FIELD_KEY；未设置时使用独立密钥文件
      %LOCALAPPDATA%\flyfish-aicenter\field.key（-KeyDir 或 AICENTER_KEY_DIR 可改目录）。
      密钥只在「密钥文件不存在且数据库不存在」时生成一次并持久复用；已有数据库但缺密钥文件时拒绝启动。
    - 密钥只通过子进程环境传递，不写入日志、PID、state.json 或仓库。

  退出码：0 = 所选服务均已就绪；1 = 启动失败或参数不合法。
#>
[CmdletBinding()]
param(
    [switch]$Build,
    [switch]$Dev,
    [switch]$BackendOnly,
    [switch]$FrontendOnly,
    [switch]$Open,
    [int]$BackendPort = 8002,
    [int]$FrontendPort = 0,
    [string]$KeyDir = ''
)

$ErrorActionPreference = 'Stop'
if ($BackendOnly -and $FrontendOnly) {
    throw '-BackendOnly 与 -FrontendOnly 不能同时使用。'
}
if (-not $PSBoundParameters.ContainsKey('FrontendPort') -or $FrontendPort -eq 0) {
    $FrontendPort = if ($Dev) { 5174 } else { 4174 }
}
if ($BackendPort -lt 1 -or $BackendPort -gt 65535 -or $FrontendPort -lt 1 -or $FrontendPort -gt 65535) {
    throw '端口必须在 1..65535 范围内。'
}
if ($BackendPort -eq $FrontendPort) {
    throw '后端端口与管理台端口不能相同。'
}

$root = $PSScriptRoot
$script:RepoRootNorm = ($root -replace '/', '\').ToLowerInvariant()
$backend = Join-Path $root 'backend'
$frontend = Join-Path $root 'frontend'
$runDir = Join-Path $root '.probe\run'
New-Item -ItemType Directory -Force -Path $runDir | Out-Null
$stateFile = Join-Path $runDir 'state.json'
$jar = Join-Path $backend 'target\flyfish-aicenter-backend-0.1.0-SNAPSHOT.jar'
$viteJs = Join-Path $frontend 'node_modules\vite\bin\vite.js'
$distIndex = Join-Path $frontend 'dist\index.html'
$settings = Join-Path $backend '.sandbox\settings.xml'

$needBackend = -not $FrontendOnly
$needFrontend = -not $BackendOnly

function Write-Step([string]$Text) { Write-Host "→ $Text" -ForegroundColor Cyan }
function Write-OK([string]$Text) { Write-Host "  [OK] $Text" -ForegroundColor Green }
function Write-Info([string]$Text) { Write-Host "       $Text" -ForegroundColor DarkGray }

function Test-RepoCommandLine {
    param([string]$Kind, [string]$CommandLine)
    if ([string]::IsNullOrWhiteSpace($CommandLine)) { return $false }
    $cmd = $CommandLine.ToLowerInvariant()
    if ($Kind -eq 'backend') {
        if ($cmd.Contains('flyfish-aicenter-backend')) { return $true }
        if ($cmd.Contains('com.flyfish.aicenter.aicenterapplication')) { return $true }
        if ($cmd.Contains('spring-boot:run') -and $cmd.Contains($script:RepoRootNorm)) { return $true }
        return $false
    }
    if ($Kind -eq 'frontend') {
        return ($cmd.Contains("$($script:RepoRootNorm)\frontend\node_modules") -and $cmd.Contains('vite'))
    }
    return $false
}

function Get-RepoProcesses {
    param([string]$Kind)
    $found = @{}
    $pidFile = Join-Path $runDir "$Kind.pid"
    if (Test-Path $pidFile) {
        foreach ($line in @(Get-Content $pidFile -Encoding UTF8 -ErrorAction SilentlyContinue)) {
            $n = 0
            if (-not [int]::TryParse($line.Trim(), [ref]$n)) { continue }
            $info = Get-CimInstance Win32_Process -Filter "ProcessId=$n" -ErrorAction SilentlyContinue
            if ($info -and (Test-RepoCommandLine $Kind ([string]$info.CommandLine))) {
                $found[[int]$n] = [pscustomobject]@{ Kind = $Kind; Id = [int]$n; Name = [string]$info.Name }
            }
        }
    }
    try {
        $all = Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='node.exe'" -ErrorAction SilentlyContinue
        foreach ($proc in @($all)) {
            $procId = [int]$proc.ProcessId
            if ($found.ContainsKey($procId)) { continue }
            if (Test-RepoCommandLine $Kind ([string]$proc.CommandLine)) {
                $found[$procId] = [pscustomobject]@{ Kind = $Kind; Id = $procId; Name = [string]$proc.Name }
            }
        }
    } catch {
        Write-Info "进程枚举失败：$($_.Exception.Message)"
    }
    return @($found.Values | Sort-Object Id)
}

function Test-PortInUse {
    param([int]$Port)
    try {
        $listener = Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($listener) { return $true }
        return $false
    } catch {
        $client = [System.Net.Sockets.TcpClient]::new()
        try {
            $task = $client.ConnectAsync('127.0.0.1', $Port)
            if (-not $task.Wait(250)) { return $false }
            return $client.Connected
        } catch {
            return $false
        } finally {
            $client.Dispose()
        }
    }
}

function Invoke-BackendBuild {
    Write-Step '构建后端（mvn package -DskipTests）...'
    Push-Location $backend
    try {
        $mvnArgs = @('-B', '-ntp')
        if (Test-Path $settings) { $mvnArgs += @('-o', '-s', $settings) }
        $mvnArgs += @('-DskipTests', 'package')
        & mvn @mvnArgs
        if ($LASTEXITCODE -ne 0) { throw "后端构建失败（mvn 退出码 $LASTEXITCODE）。" }
    } finally {
        Pop-Location
    }
}

function Invoke-FrontendBuild {
    Write-Step '构建管理台（pnpm build）...'
    Push-Location $frontend
    try {
        if (-not (Test-Path $viteJs)) {
            Write-Info '未找到前端依赖，执行 pnpm install ...'
            & pnpm install --frozen-lockfile
            if ($LASTEXITCODE -ne 0) { throw "前端依赖安装失败（pnpm 退出码 $LASTEXITCODE）。" }
        }
        & pnpm run build
        if ($LASTEXITCODE -ne 0) { throw "前端构建失败（pnpm 退出码 $LASTEXITCODE）。" }
    } finally {
        Pop-Location
    }
}

function Show-LogTail([string]$Path) {
    if (Test-Path $Path) {
        Write-Host "--- $Path（末尾）" -ForegroundColor DarkGray
        Get-Content $Path -Tail 12 -Encoding UTF8 -ErrorAction SilentlyContinue | ForEach-Object { Write-Host "    $_" -ForegroundColor DarkGray }
    }
}

function Get-FieldKeyProblem {
    param([string]$Key)
    if ([string]::IsNullOrWhiteSpace($Key)) { return '为空' }
    $trim = $Key.Trim()
    if ($trim.Length -lt 32) { return "长度不足 32（当前 $($trim.Length)）" }
    if ($trim -eq 'flyfish-aicenter-dev-field-key-change-me') { return '仍为公开的开发默认值' }
    return $null
}

function Protect-KeyFile {
    param([string]$Path)
    try {
        $sid = [System.Security.Principal.WindowsIdentity]::GetCurrent().User.Value
        $out = & icacls.exe $Path /inheritance:r /grant:r "*${sid}:(F)" 2>&1
        if ($LASTEXITCODE -ne 0) {
            Write-Info "警告：未能收紧密钥文件 ACL（icacls 退出码 $LASTEXITCODE）。请手工确认只有当前 Windows 账号可读。"
        }
    } catch {
        Write-Info "警告：未能收紧密钥文件 ACL：$($_.Exception.Message)"
    }
}

function Get-FieldKeyForStart {
    param([string]$BackendDir, [string]$RequestedKeyDir)

    $incoming = [Environment]::GetEnvironmentVariable('AICENTER_FIELD_KEY')
    if (-not [string]::IsNullOrWhiteSpace($incoming)) {
        $problem = Get-FieldKeyProblem $incoming
        if ($problem) { throw "AICENTER_FIELD_KEY 不可用：$problem。" }
        Write-OK '使用环境变量 AICENTER_FIELD_KEY 作为字段密钥（不写入磁盘）。'
        return $incoming.Trim()
    }

    $keyDirResolved = if ($RequestedKeyDir) {
        $RequestedKeyDir
    } elseif ($env:AICENTER_KEY_DIR) {
        $env:AICENTER_KEY_DIR
    } elseif ($env:LOCALAPPDATA) {
        Join-Path $env:LOCALAPPDATA 'flyfish-aicenter'
    } else {
        Join-Path $HOME '.flyfish-aicenter'
    }
    $keyFile = Join-Path $keyDirResolved 'field.key'
    $dataDir = Join-Path $BackendDir 'data'

    if (Test-Path -LiteralPath $keyFile) {
        $existing = [System.IO.File]::ReadAllText($keyFile, [System.Text.Encoding]::UTF8)
        $problem = Get-FieldKeyProblem $existing
        if ($problem) {
            throw "字段密钥文件 $keyFile 不可用：$problem。请恢复正确密钥；或在确认旧数据不需要后停止服务、删除该文件与 backend\data 再启动。"
        }
        Write-Info "复用字段密钥文件：$keyFile"
        return $existing.Trim()
    }

    $dbExists = (Test-Path -LiteralPath (Join-Path $dataDir 'aicenter.mv.db'))
    if (-not $dbExists -and (Test-Path -LiteralPath $dataDir)) {
        $dbExists = (@(Get-ChildItem -LiteralPath $dataDir -Filter '*.mv.db' -ErrorAction SilentlyContinue).Count -gt 0)
    }
    if ($dbExists) {
        throw "检测到已有 H2 数据库但缺少字段密钥文件：$keyFile。旧密文无法解密；请恢复该密钥文件，或执行 .\stop.ps1 后删除 backend\data 再启动。"
    }
    if (-not [string]::IsNullOrWhiteSpace($env:AICENTER_DB_URL)) {
        throw "使用自定义 AICENTER_DB_URL 时无法判断数据库是否已存在；请显式设置 AICENTER_FIELD_KEY，或先把密钥写入 $keyFile。"
    }

    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $bytes = New-Object byte[] 32
        $rng.GetBytes($bytes)
        $newKey = [Convert]::ToBase64String($bytes)
    } finally {
        $rng.Dispose()
    }
    New-Item -ItemType Directory -Force -Path $keyDirResolved | Out-Null
    $utf8 = [System.Text.UTF8Encoding]::new($false)
    try {
        [System.IO.File]::WriteAllText($keyFile, $newKey, $utf8)
    } catch {
        throw "无法写入字段密钥文件 $keyFile：$($_.Exception.Message)"
    }
    Protect-KeyFile $keyFile
    Write-OK "已生成独立字段密钥文件：$keyFile"
    Write-Info '只在首次启动生成一次，后续启动复用；请单独备份，不得与 H2 备份放在同一处。'
    return $newKey
}

# ---- 读取已有状态，避免重复启动与误报端口 ------------------------------------
$state = @{}
if (Test-Path $stateFile) {
    try { $state = Get-Content $stateFile -Raw -Encoding UTF8 | ConvertFrom-Json -AsHashtable } catch { $state = @{} }
}
$existingBackend = @(Get-RepoProcesses 'backend')
$existingFrontend = @(Get-RepoProcesses 'frontend')

if ($Build) {
    if ($existingBackend.Count -gt 0 -or $existingFrontend.Count -gt 0) {
        throw '-Build 需要先停止运行中的服务。请先执行 .\stop.ps1。'
    }
}

$effectiveBackendPort = if ($existingBackend.Count -gt 0 -and $state.backendPort) { [int]$state.backendPort } else { $BackendPort }
$effectiveFrontendPort = if ($existingFrontend.Count -gt 0 -and $state.frontendPort) { [int]$state.frontendPort } else { $FrontendPort }

$backendPid = $null
$backendPortOut = $null
$frontendPid = $null
$frontendPortOut = $null
$startedBackend = $false
$startedFrontend = $false
$fieldKeyToPass = $null

try {
    # ============================================================ 后端
    if ($needBackend) {
        if ($existingBackend.Count -gt 0) {
            $backendPid = $existingBackend[0].Id
            $backendPortOut = $effectiveBackendPort
            Write-OK "后端已在运行（PID $backendPid），跳过启动。"
        } else {
            if (Test-PortInUse $BackendPort) {
                throw "后端端口 $BackendPort 已被其他进程占用。请换 -BackendPort，或先释放该端口。"
            }
            # 字段密钥必须先就绪：首次生成并持久化；已有库缺密钥时在这里拒绝启动
            $fieldKeyToPass = Get-FieldKeyForStart -BackendDir $backend -RequestedKeyDir $KeyDir
            if ($Build -or -not (Test-Path $jar)) { Invoke-BackendBuild }
            if (-not (Test-Path $jar)) { throw "找不到后端产物：$jar" }

            Write-Step "启动后端（端口 $BackendPort）..."
            $outLog = Join-Path $runDir 'backend.out.log'
            $errLog = Join-Path $runDir 'backend.err.log'
            Remove-Item $outLog, $errLog -Force -ErrorAction SilentlyContinue
            $proc = Start-Process -FilePath 'java' `
                -ArgumentList @('-Dfile.encoding=UTF-8', '-jar', $jar) `
                -WorkingDirectory $backend `
                -RedirectStandardOutput $outLog -RedirectStandardError $errLog `
                -WindowStyle Hidden -PassThru `
                -Environment @{ SERVER_PORT = "$BackendPort"; AICENTER_FIELD_KEY = $fieldKeyToPass }
            Set-Content -Path (Join-Path $runDir 'backend.pid') -Value "$($proc.Id)" -Encoding ASCII

            $ready = $false
            $deadline = (Get-Date).AddSeconds(45)
            while ((Get-Date) -lt $deadline) {
                if (-not (Get-Process -Id $proc.Id -ErrorAction SilentlyContinue)) { break }
                try {
                    $health = Invoke-RestMethod -Uri "http://127.0.0.1:$BackendPort/api/health" -TimeoutSec 2
                    if ($health.code -eq 0 -and $health.data.status -eq 'UP') { $ready = $true; break }
                } catch { }
                Start-Sleep -Milliseconds 500
            }
            if (-not $ready) {
                Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
                Remove-Item (Join-Path $runDir 'backend.pid') -Force -ErrorAction SilentlyContinue
                Show-LogTail $outLog
                Show-LogTail $errLog
                throw "后端在 45 秒内未就绪（端口 $BackendPort）。"
            }
            $startedBackend = $true
            $backendPid = $proc.Id
            $backendPortOut = $BackendPort
            Write-OK "后端已启动：PID $backendPid，http://127.0.0.1:$BackendPort"
        }
    }

    # ============================================================ 管理台
    if ($needFrontend) {
        if ($existingFrontend.Count -gt 0) {
            $frontendPid = $existingFrontend[0].Id
            $frontendPortOut = $effectiveFrontendPort
            Write-OK "管理台已在运行（PID $frontendPid），跳过启动。"
        } else {
            if (Test-PortInUse $FrontendPort) {
                throw "管理台端口 $FrontendPort 已被其他进程占用。请换 -FrontendPort，或先释放该端口。"
            }
            if ($Build -or -not (Test-Path $viteJs) -or (-not $Dev -and -not (Test-Path $distIndex))) {
                Invoke-FrontendBuild
            }
            if (-not (Test-Path $viteJs)) { throw "找不到 Vite：$viteJs" }
            if (-not $Dev -and -not (Test-Path $distIndex)) { throw "找不到管理台产物：$distIndex" }

            $modeLabel = if ($Dev) { 'Vite 开发服务器' } else { '管理台预览' }
            Write-Step "启动管理台（$modeLabel，端口 $FrontendPort，接口代理 → $effectiveBackendPort）..."
            $outLog = Join-Path $runDir 'frontend.out.log'
            $errLog = Join-Path $runDir 'frontend.err.log'
            Remove-Item $outLog, $errLog -Force -ErrorAction SilentlyContinue
            $viteArgs = if ($Dev) {
                @($viteJs, '--port', "$FrontendPort", '--strictPort')
            } else {
                @($viteJs, 'preview', '--port', "$FrontendPort", '--strictPort')
            }
            $proc = Start-Process -FilePath 'node' `
                -ArgumentList $viteArgs `
                -WorkingDirectory $frontend `
                -RedirectStandardOutput $outLog -RedirectStandardError $errLog `
                -WindowStyle Hidden -PassThru `
                -Environment @{ VITE_PROXY_TARGET = "http://127.0.0.1:$effectiveBackendPort" }
            Set-Content -Path (Join-Path $runDir 'frontend.pid') -Value "$($proc.Id)" -Encoding ASCII

            $ready = $false
            $deadline = (Get-Date).AddSeconds(45)
            while ((Get-Date) -lt $deadline) {
                if (-not (Get-Process -Id $proc.Id -ErrorAction SilentlyContinue)) { break }
                try {
                    $resp = Invoke-WebRequest -Uri "http://127.0.0.1:$FrontendPort/login" -TimeoutSec 2 -UseBasicParsing
                    if ($resp.StatusCode -eq 200) { $ready = $true; break }
                } catch { }
                Start-Sleep -Milliseconds 500
            }
            if (-not $ready) {
                Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
                Remove-Item (Join-Path $runDir 'frontend.pid') -Force -ErrorAction SilentlyContinue
                Show-LogTail $outLog
                Show-LogTail $errLog
                throw "管理台在 45 秒内未就绪（端口 $FrontendPort）。"
            }
            $startedFrontend = $true
            $frontendPid = $proc.Id
            $frontendPortOut = $FrontendPort
            Write-OK "管理台已启动：PID $frontendPid，http://127.0.0.1:$FrontendPort"
        }
    }

    # 保留未由本次操作管理但仍在运行的另一个组件状态
    if (-not $needBackend -and $existingBackend.Count -gt 0 -and $null -eq $backendPid) {
        $backendPid = $existingBackend[0].Id
        $backendPortOut = $effectiveBackendPort
    }
    if (-not $needFrontend -and $existingFrontend.Count -gt 0 -and $null -eq $frontendPid) {
        $frontendPid = $existingFrontend[0].Id
        $frontendPortOut = $effectiveFrontendPort
    }

    $stateOut = [ordered]@{}
    if ($backendPid) { $stateOut.backendPid = $backendPid; $stateOut.backendPort = $backendPortOut }
    if ($frontendPid) { $stateOut.frontendPid = $frontendPid; $stateOut.frontendPort = $frontendPortOut }
    if ($frontendPid) { $stateOut.mode = if ($Dev) { 'dev' } else { 'preview' } }
    if ($stateOut.Count -gt 0) {
        $stateOut.startedAt = (Get-Date).ToString('yyyy-MM-dd HH:mm:ss')
        $stateOut | ConvertTo-Json | Set-Content -Path $stateFile -Encoding UTF8
    }

    Write-Host ''
    if ($frontendPid) { Write-Host "  管理台：http://127.0.0.1:$frontendPortOut" -ForegroundColor Green }
    if ($backendPid) { Write-Host "  后端健康检查：http://127.0.0.1:$backendPortOut/api/health" -ForegroundColor Green }
    Write-Host "  日志目录：$runDir" -ForegroundColor DarkGray
    Write-Host '  停止服务：.\stop.ps1' -ForegroundColor DarkGray

    if ($Open) {
        if ($frontendPid) {
            Start-Process "http://127.0.0.1:$frontendPortOut"
        } else {
            Write-Host '  [提示] 未启动管理台，-Open 已跳过。' -ForegroundColor Yellow
        }
    }
    exit 0
} catch {
    Write-Host ''
    Write-Host "启动失败：$($_.Exception.Message)" -ForegroundColor Red
    # 只回收本次已经启动的另一半，不碰启动前就在运行的实例
    if ($startedFrontend -and $frontendPid) {
        Stop-Process -Id $frontendPid -Force -ErrorAction SilentlyContinue
        Remove-Item (Join-Path $runDir 'frontend.pid') -Force -ErrorAction SilentlyContinue
    }
    if ($startedBackend -and $backendPid) {
        Stop-Process -Id $backendPid -Force -ErrorAction SilentlyContinue
        Remove-Item (Join-Path $runDir 'backend.pid') -Force -ErrorAction SilentlyContinue
    }
    exit 1
}
