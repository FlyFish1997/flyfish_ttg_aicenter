<#
  一键停止 AI 中心（与 start.ps1 对称）。

  用法：
    .\stop.ps1                  # 停止本仓库的后端与管理台
    .\stop.ps1 -BackendOnly     # 只停后端
    .\stop.ps1 -FrontendOnly    # 只停管理台
    .\stop.ps1 -DryRun          # 只列出将停止的进程，不实际终止

  只会停止「本仓库的进程」：
    - 后端：命令行含 flyfish-aicenter-backend，或主类 com.flyfish.aicenter.AiCenterApplication，
            或 spring-boot:run 且指向本仓库。
    - 管理台：命令行含 <本仓库>\frontend\node_modules 且含 vite。
  端口上若蹲着别的程序，不按端口盲杀，只提示占用 PID。
  脚本读取 .probe\run\*.pid，同时按命令行扫描孤儿进程；PID 被系统复用时不会误杀。

  不删除：
    - H2 数据（backend\data）
    - 构建产物（backend\target、frontend\dist）
    - 日志（.probe\run\*.log）

  退出码：0 = 所选组件已全部停止（-DryRun 时为预演成功）；1 = 仍有本仓库进程未停止。
#>
[CmdletBinding()]
param(
    [switch]$BackendOnly,
    [switch]$FrontendOnly,
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'
if ($BackendOnly -and $FrontendOnly) {
    throw '-BackendOnly 与 -FrontendOnly 不能同时使用。'
}

$root = $PSScriptRoot
$script:RepoRootNorm = ($root -replace '/', '\').ToLowerInvariant()
$runDir = Join-Path $root '.probe\run'
$stateFile = Join-Path $runDir 'state.json'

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

function Get-PortOwner {
    param([int]$Port)
    try {
        $listener = Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($listener) { return [int]$listener.OwningProcess }
    } catch { }
    return $null
}

$kinds = @()
if (-not $FrontendOnly) { $kinds += 'backend' }
if (-not $BackendOnly) { $kinds += 'frontend' }
$labels = @{ backend = '后端'; frontend = '管理台' }

$state = @{}
if (Test-Path $stateFile) {
    try { $state = Get-Content $stateFile -Raw -Encoding UTF8 | ConvertFrom-Json -AsHashtable } catch { $state = @{} }
}

Write-Host ''
Write-Host "== 停止 AI 中心（$(($kinds | ForEach-Object { $labels[$_] }) -join ' + ')）==" -ForegroundColor Cyan
if ($DryRun) { Write-Host '   [预演模式] 只列出，不终止进程。' -ForegroundColor Yellow }

$failed = $false
foreach ($kind in $kinds) {
    $label = $labels[$kind]
    $procs = @(Get-RepoProcesses $kind)
    if ($procs.Count -eq 0) {
        Write-Info "没有运行中的${label}进程。"
        Remove-Item (Join-Path $runDir "$kind.pid") -Force -ErrorAction SilentlyContinue
        continue
    }
    foreach ($proc in $procs) {
        if ($DryRun) {
            Write-Host "   [预演] 将停止${label} PID $($proc.Id)（$($proc.Name)）" -ForegroundColor Yellow
            continue
        }
        Write-Step "停止${label} PID $($proc.Id) ..."
        $exited = $false
        $process = Get-Process -Id $proc.Id -ErrorAction SilentlyContinue
        if ($process) {
            try {
                $process.Kill($true) | Out-Null
                $exited = $process.WaitForExit(15000)
            } catch {
                Write-Info "结束 PID $($proc.Id) 时返回：$($_.Exception.Message)"
            }
            if (-not $exited) {
                # 极少数情况下 Java 进程退出较慢：用 taskkill 连同子进程再收一次
                Write-Info "PID $($proc.Id) 尚未退出，使用 taskkill 重试 ..."
                & taskkill.exe /PID $proc.Id /T /F 2>$null | Out-Null
                try { $exited = $process.WaitForExit(8000) } catch { $exited = $false }
            }
        } else {
            $exited = $true
        }
        if (-not $exited -and (Get-Process -Id $proc.Id -ErrorAction SilentlyContinue)) {
            Write-Info "PID $($proc.Id) 仍在退出中，稍后统一复核。"
        }
    }
    if (-not $DryRun) {
        $left = @(Get-RepoProcesses $kind)
        if ($left.Count -eq 0) {
            Remove-Item (Join-Path $runDir "$kind.pid") -Force -ErrorAction SilentlyContinue
            Write-OK "${label}已停止。"
        } else {
            Write-Info "${label}仍有进程在退出中，稍后统一复核。"
        }
    }
}

if (-not $DryRun) {
    $remaining = @()
    foreach ($kind in @('backend', 'frontend')) {
        $remaining += @(Get-RepoProcesses $kind)
    }
    # 以最终扫描为准：上面某个组件等待期间退出，不再判失败
    $failed = $remaining.Count -gt 0
    if ($remaining.Count -eq 0) {
        foreach ($kind in $kinds) { Remove-Item (Join-Path $runDir "$kind.pid") -Force -ErrorAction SilentlyContinue }
        Remove-Item $stateFile -Force -ErrorAction SilentlyContinue
        Write-Host ''
        Write-Host '  AI 中心已全部停止。数据与日志保留。' -ForegroundColor Green
    } else {
        Write-Host ''
        if ($failed) {
            Write-Host '  部分进程未停止，请查看上面的 PID。' -ForegroundColor Red
        } else {
            Write-Host "  仍有组件在运行：$(($remaining | ForEach-Object { "$($labels[$_.Kind]) PID $($_.Id)" }) -join '，')" -ForegroundColor DarkGray
        }
    }
}

# 端口占用提示：只报告，不杀非本仓库进程（预演模式不提示，因为进程尚未停止）
if (-not $DryRun) {
    foreach ($kind in $kinds) {
        $port = if ($kind -eq 'backend') { $state.backendPort } else { $state.frontendPort }
        if (-not $port) { continue }
        $owner = Get-PortOwner ([int]$port)
        if ($owner) {
            $alive = Get-Process -Id $owner -ErrorAction SilentlyContinue
            $name = if ($alive) { $alive.ProcessName } else { '未知' }
            Write-Host "  [提示] 端口 $port 仍被 PID $owner（$name）占用；不是本脚本启动的进程，未处理。" -ForegroundColor Yellow
        }
    }
}

if ($failed) { exit 1 } else { exit 0 }
