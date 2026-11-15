@echo off
set JAVA_OPTS=-Xms64m -Xmx1G
call gradlew.bat --no-daemon build
