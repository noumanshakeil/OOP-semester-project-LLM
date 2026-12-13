@echo off
REM QuizSecureX — Windows launcher. Requires JDK 17+ and Maven on PATH.
cd /d "%~dp0"
mvn -q -DskipTests package
if errorlevel 1 exit /b 1
java -jar target\quizsecurex.jar %*
