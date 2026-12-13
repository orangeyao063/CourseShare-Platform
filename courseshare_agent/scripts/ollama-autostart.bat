@echo off
rem ============================================================
rem Ollama autostart guard for ragent Agent mode
rem
rem Why this exists: the official Ollama.lnk in the Startup folder
rem starts the tray app, but it does NOT set the 8K context window
rem that ragent needs (persona + tool schemas + RAG chunks exceed
rem the default 4096 and get silently truncated).
rem
rem This script:
rem   1) exits immediately if 11434 is already listening, so it never
rem      competes with the tray app for the port;
rem   2) otherwise starts `ollama serve` with the 8K profile.
rem
rem To disable: delete this file from
rem   %APPDATA%\Microsoft\Windows\Start Menu\Programs\Startup
rem ============================================================

netstat -ano | findstr ":11434" | findstr "LISTENING" >nul 2>&1
if not errorlevel 1 exit /b 0

set OLLAMA_CONTEXT_LENGTH=8192
set OLLAMA_MAX_LOADED_MODELS=2
set OLLAMA_KEEP_ALIVE=30m

start "" /min ollama serve
exit /b 0
