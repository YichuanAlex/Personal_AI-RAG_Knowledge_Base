# AgentRT 项目启动脚本（Windows PowerShell）
# 使用方法：右键选择"使用 PowerShell 运行"

$ErrorActionPreference = "Stop"

Write-Host "========================================" -ForegroundColor Cyan
Write-Host " AgentRT 项目启动脚本" -ForegroundColor Cyan
Write-Host "========================================" -ForegroundColor Cyan
Write-Host ""

# 配置 Maven 环境变量
$env:MAVEN_HOME = "c:\Users\User\Desktop\ihs_agtjava\tools\apache-maven-3.9.9"
$env:Path = "$env:MAVEN_HOME\bin;$env:Path"

# 检查端口是否被占用
function Test-PortAvailable {
    param([int]$Port)
    $connection = Test-NetConnection -ComputerName localhost -Port $Port -WarningAction SilentlyContinue
    return -not $connection.TcpTestSucceeded
}

# 启动后端
Write-Host "[1/2] 启动后端服务 (端口 5800)..." -ForegroundColor Green
if (Test-PortAvailable -Port 5800) {
    Start-Process powershell -ArgumentList "-NoExit", "-Command", "cd c:\Users\User\Desktop\ihs_agtjava; `$env:MAVEN_HOME='c:\Users\User\Desktop\ihs_agtjava\tools\apache-maven-3.9.9'; `$env:Path=`"`$env:MAVEN_HOME\bin;`$env:Path`"; mvn -pl backend spring-boot:run '-Dspring-boot.run.profiles=dev,local'" -WindowStyle Normal
    Write-Host "  ✓ 后端启动中，请稍候..." -ForegroundColor Yellow
} else {
    Write-Host "  ⚠ 端口 5800 已被占用，跳过启动" -ForegroundColor Yellow
}

# 等待后端启动
Write-Host "  等待后端服务就绪..." -ForegroundColor Yellow
$waited = 0
while ($waited -lt 60) {
    Start-Sleep -Seconds 2
    $waited += 2
    $conn = Test-NetConnection -ComputerName localhost -Port 5800 -WarningAction SilentlyContinue
    if ($conn.TcpTestSucceeded) {
        Write-Host "  ✓ 后端服务已启动" -ForegroundColor Green
        break
    }
    if ($waited -ge 60) {
        Write-Host "  ✗ 后端启动超时" -ForegroundColor Red
        exit 1
    }
}

# 启动前端
Write-Host "[2/2] 启动前端服务 (端口 5174)..." -ForegroundColor Green
if (Test-PortAvailable -Port 5174) {
    Start-Process powershell -ArgumentList "-NoExit", "-Command", "cd c:\Users\User\Desktop\ihs_agtjava\frontend; npm run dev" -WindowStyle Normal
    Write-Host "  ✓ 前端启动中..." -ForegroundColor Yellow
} else {
    Write-Host "  ⚠ 端口 5174 已被占用，跳过启动" -ForegroundColor Yellow
}

# 等待前端启动
Start-Sleep -Seconds 3

Write-Host ""
Write-Host "========================================" -ForegroundColor Cyan
Write-Host " 启动完成！" -ForegroundColor Green
Write-Host "========================================" -ForegroundColor Cyan
Write-Host ""
Write-Host "访问地址：" -ForegroundColor White
Write-Host "  前端界面: http://localhost:5174" -ForegroundColor Cyan
Write-Host "  后端 API: http://localhost:5800" -ForegroundColor Cyan
Write-Host ""
Write-Host "提示：关闭此窗口不会停止服务" -ForegroundColor Yellow
Write-Host "      停止服务请关闭对应的 PowerShell 窗口" -ForegroundColor Yellow
Write-Host ""
