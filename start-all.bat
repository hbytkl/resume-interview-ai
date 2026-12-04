@echo off
chcp 65001 >nul
echo === 启动 简历面试通 ===
echo 后端: http://localhost:8080   前端: http://localhost:5173

start "interview-desk-server" cmd /k "cd /d %~dp0server && mvn spring-boot:run"
timeout /t 3 >nul
start "interview-desk-web" cmd /k "cd /d %~dp0web && npm run dev"

echo 两个窗口已打开，等后端出现 Started InterviewDeskApplication 后访问 http://localhost:5173
