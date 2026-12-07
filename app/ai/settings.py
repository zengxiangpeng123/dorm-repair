"""AI 模型的本地运行配置。

密钥只写入被 Git 忽略的 app/ai/.env.local，接口只返回是否已配置和末四位提示。
配置保存后直接更新当前进程环境变量，因此不需要重启 AI 服务。
"""

from __future__ import annotations

import os
import time
from pathlib import Path
from typing import Any

import httpx

import classifier
import llm

ENV_PATH = Path(__file__).with_name(".env.local")
DEFAULT_BASE_URL = "https://api.agnes-ai.cn/v1"
DEFAULT_MODEL = "agnes-3.0-flash"
ALLOWED_MODES = {"rules", "llm"}
ENV_KEYS = {
    "mode": "AI_MODE",
    "baseUrl": "AI_BASE_URL",
    "model": "AI_MODEL",
    "apiKey": "AI_API_KEY",
    "timeoutSeconds": "AI_TIMEOUT_S",
    "cacheTtlSeconds": "AI_CACHE_TTL_S",
    "maxRetries": "AI_MAX_RETRIES",
}


def _number(value: Any, default: float, low: float, high: float) -> float:
    try:
        number = float(value)
    except (TypeError, ValueError):
        number = default
    return max(low, min(number, high))


def _key_hint(key: str) -> str | None:
    if not key:
        return None
    return "••••" + key[-4:]


def public_config() -> dict[str, Any]:
    cfg = llm._cfg()
    key = str(cfg.get("api_key") or "")
    return {
        "mode": llm.mode(),
        "baseUrl": str(cfg.get("base_url") or DEFAULT_BASE_URL),
        "model": str(cfg.get("model") or DEFAULT_MODEL),
        "apiKeyConfigured": bool(key),
        "apiKeyHint": _key_hint(key),
        "timeoutSeconds": float(cfg.get("timeout_s") or 20),
        "cacheTtlSeconds": _number(os.getenv("AI_CACHE_TTL_S", "3600"), 3600, 60, 86400),
        "maxRetries": int(_number(os.getenv("AI_MAX_RETRIES", "1"), 1, 0, 3)),
        "llmEnabled": llm.enabled(),
    }


def _normalize(payload: dict[str, Any]) -> dict[str, Any]:
    current = public_config()
    mode = str(payload.get("mode", current["mode"]) or "rules").strip().lower()
    if mode not in ALLOWED_MODES:
        raise ValueError("mode 只能是 rules 或 llm")
    base_url = str(payload.get("baseUrl", current["baseUrl"]) or DEFAULT_BASE_URL).strip().rstrip("/")
    if not base_url.startswith(("http://", "https://")) or len(base_url) > 500 or any(ch.isspace() for ch in base_url):
        raise ValueError("baseUrl 必须是不含空白的 HTTP 或 HTTPS 地址")
    model = str(payload.get("model", current["model"]) or DEFAULT_MODEL).strip()
    if not model or len(model) > 160 or any(ch.isspace() for ch in model):
        raise ValueError("模型名称不能为空、不能包含空白且不能超过 160 个字符")
    raw_key = payload.get("apiKey")
    api_key = str(raw_key).strip() if raw_key is not None else ""
    if not api_key:
        api_key = str(os.getenv("AI_API_KEY", "")).strip()
    if len(api_key) > 512 or any(ch.isspace() for ch in api_key):
        raise ValueError("API Key 格式无效")
    if mode == "llm" and not api_key:
        raise ValueError("启用模型模式时必须配置 API Key")
    return {
        "mode": mode,
        "baseUrl": base_url,
        "model": model,
        "apiKey": api_key,
        "timeoutSeconds": _number(payload.get("timeoutSeconds", current["timeoutSeconds"]), 20, 1, 60),
        "cacheTtlSeconds": _number(payload.get("cacheTtlSeconds", current["cacheTtlSeconds"]), 3600, 60, 86400),
        "maxRetries": int(_number(payload.get("maxRetries", current["maxRetries"]), 1, 0, 3)),
    }


def _persist(config: dict[str, Any]) -> None:
    existing = ENV_PATH.read_text(encoding="utf-8").splitlines() if ENV_PATH.exists() else []
    replacements = {
        ENV_KEYS["mode"]: config["mode"],
        ENV_KEYS["baseUrl"]: config["baseUrl"],
        ENV_KEYS["model"]: config["model"],
        ENV_KEYS["apiKey"]: config["apiKey"],
        ENV_KEYS["timeoutSeconds"]: str(config["timeoutSeconds"]),
        ENV_KEYS["cacheTtlSeconds"]: str(config["cacheTtlSeconds"]),
        ENV_KEYS["maxRetries"]: str(config["maxRetries"]),
    }
    seen: set[str] = set()
    output: list[str] = []
    for raw in existing:
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in raw:
            output.append(raw)
            continue
        key = raw.split("=", 1)[0].strip()
        if key in replacements:
            output.append(f"{key}={replacements[key]}")
            seen.add(key)
        else:
            output.append(raw)
    if output and output[-1].strip():
        output.append("")
    for key, value in replacements.items():
        if key not in seen:
            output.append(f"{key}={value}")
    temp = ENV_PATH.with_suffix(".tmp")
    temp.write_text("\n".join(output).rstrip() + "\n", encoding="utf-8")
    temp.replace(ENV_PATH)


def apply_config(payload: dict[str, Any]) -> dict[str, Any]:
    config = _normalize(payload or {})
    for field, env_key in ENV_KEYS.items():
        os.environ[env_key] = str(config[field])
    _persist(config)
    classifier._CACHE.clear()
    return public_config()


def test_connection(payload: dict[str, Any]) -> dict[str, Any]:
    config = _normalize(payload or {})
    started = time.perf_counter()
    try:
        with httpx.Client(timeout=config["timeoutSeconds"], trust_env=False) as client:
            response = client.post(
                f"{config['baseUrl']}/chat/completions",
                headers={
                    "Authorization": f"Bearer {config['apiKey']}",
                    "Content-Type": "application/json",
                },
                json={
                    "model": config["model"],
                    "messages": [
                        {"role": "system", "content": "只回复 OK"},
                        {"role": "user", "content": "连接测试"},
                    ],
                    "temperature": 0,
                    "max_tokens": 8,
                },
            )
        latency_ms = int((time.perf_counter() - started) * 1000)
        response.raise_for_status()
        body = response.json()
        returned_model = body.get("model") or config["model"]
        return {
            "ok": True,
            "latencyMs": latency_ms,
            "model": returned_model,
            "message": "模型连接成功",
        }
    except httpx.HTTPStatusError as exc:
        return {
            "ok": False,
            "latencyMs": int((time.perf_counter() - started) * 1000),
            "model": config["model"],
            "message": f"模型接口返回 HTTP {exc.response.status_code}",
        }
    except Exception as exc:
        return {
            "ok": False,
            "latencyMs": int((time.perf_counter() - started) * 1000),
            "model": config["model"],
            "message": f"连接失败：{exc.__class__.__name__}",
        }
