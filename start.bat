@echo off
setlocal
chcp 65001 >nul
cd /d "%~dp0"
if not defined AI_PYTHON set "AI_PYTHON=python"
if not defined AI_PORT set "AI_PORT=8001"
if not defined SERVER_PORT set "SERVER_PORT=8082"
if not defined AI_SERVICE_URL set "AI_SERVICE_URL=http://127.0.0.1:%AI_PORT%"
if not defined DB_NAME set "DB_NAME=dorm_repair"
if not defined DB_USER set "DB_USER=root"

if not defined DB_PASSWORD (
  echo 请先设置 DB_PASSWORD，并按 README 初始化指定的数据库。
  exit /b 1
)
"%AI_PYTHON%" -c "import uvicorn, fastapi"
if errorlevel 1 (
  echo 请安装 app\ai\requirements.txt 并设置 AI_PYTHON。
  exit /b 1
)
pushd app\server
call mvn -q -DskipTests package
if errorlevel 1 (
  popd
  exit /b 1
)
popd
start "宿舍维修 AI" /d "%~dp0app\ai" "%AI_PYTHON%" -m uvicorn app:app --host 127.0.0.1 --port %AI_PORT%
echo 后端 http://127.0.0.1:%SERVER_PORT%/actuator/health/readiness
echo 数据库 %DB_NAME%。三个前端请分别在各自目录运行 npm run dev。
echo 如果后端使用替代端口，三个前端终端均需设置 DORM_API_PROXY。
pushd app\server
java -jar target\dorm-repair-server-1.0.0.jar --server.address=127.0.0.1 --server.port=%SERVER_PORT%
set "BACKEND_EXIT=%ERRORLEVEL%"
popd
exit /b %BACKEND_EXIT%
