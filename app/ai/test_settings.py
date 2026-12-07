import json

import pytest

import settings


def test_public_config_never_returns_plain_key(monkeypatch):
    monkeypatch.setenv("AI_MODE", "llm")
    monkeypatch.setenv("AI_API_KEY", "sk-test-secret-1234")
    monkeypatch.setenv("AI_MODEL", "agnes-3.0-flash")
    result = settings.public_config()
    assert result["apiKeyConfigured"] is True
    assert result["apiKeyHint"] == "••••1234"
    assert "sk-test-secret-1234" not in json.dumps(result, ensure_ascii=False)


def test_apply_config_persists_to_local_ignored_file(monkeypatch, tmp_path):
    target = tmp_path / ".env.local"
    monkeypatch.setattr(settings, "ENV_PATH", target)
    result = settings.apply_config({
        "mode": "llm",
        "baseUrl": "https://api.agnes-ai.cn/v1",
        "model": "agnes-3.0-flash",
        "apiKey": "sk-local-test-key",
        "timeoutSeconds": 20,
        "cacheTtlSeconds": 3600,
        "maxRetries": 1,
    })
    assert result["llmEnabled"] is True
    content = target.read_text(encoding="utf-8")
    assert "AI_MODEL=agnes-3.0-flash" in content
    assert "AI_API_KEY=sk-local-test-key" in content
    assert "sk-local-test-key" not in json.dumps(result, ensure_ascii=False)


def test_apply_config_rejects_invalid_url(monkeypatch, tmp_path):
    monkeypatch.setattr(settings, "ENV_PATH", tmp_path / ".env.local")
    with pytest.raises(ValueError):
        settings.apply_config({
            "mode": "llm",
            "baseUrl": "api.agnes-ai.cn",
            "model": "agnes-3.0-flash",
            "apiKey": "sk-local-test-key",
        })
