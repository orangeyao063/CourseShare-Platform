@echo off
REM ============================================================
REM Start local Ollama for ragent Agent mode (8GB VRAM profile)
REM   - 8K context  : Ragent needs persona + tool schema + RAG chunks
REM   - 2 loaded    : keep chat model and bge-m3 resident together
REM   - 30m keep    : avoid 80s cold reload between questions
REM ============================================================
chcp 65001 >nul

set OLLAMA_CONTEXT_LENGTH=8192
set OLLAMA_MAX_LOADED_MODELS=2
set OLLAMA_KEEP_ALIVE=30m

echo [1/2] Starting ollama serve with 8K context ...
echo       (first load of qwen3:8b takes about 80s on RTX 4060 8GB)
echo.

start "" /b ollama serve

echo [2/2] Warming up qwen3:8b ...
timeout /t 3 /nobreak >nul
curl -s -X POST http://127.0.0.1:11434/api/generate ^
  -d "{\"model\":\"qwen3:8b\",\"prompt\":\"hi\",\"stream\":false,\"options\":{\"num_predict\":8}}" >nul

echo.
echo Done. Verify with:  ollama ps
echo Expected: CONTEXT 8192 / 100%% GPU / about 6.2 GB
echo.
echo NOTE: this window must stay open, it is hosting the service.
pause
