# Burnout Assessment Tool (BAT) with LLM and Symbolic constraints (experimental) 

## Requirements
Clojure, Python, [uv](https://github.com/astral-sh/uv),
OPENAI_API_KEY available as an environment variable

## How to run
### Run LLM server in terminal:
```bash
uv run llm.py
```
### Run Clojure code in REPL or in terminal:
```bash
clojure -P
clojure -M src/loqui_health/bat.clj
```