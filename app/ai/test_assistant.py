from fastapi.testclient import TestClient

import app as ai_app
import assistant
import llm


FACTS = {
    "active": 4,
    "pendingArchive": 2,
    "exceptionTotal": 1,
    "avgFixMinutes": 46,
    "zeroManual": {"rate": 0.5, "zero": 1, "total": 2},
    "reworkPending": 1,
    "byBuilding": [
        {"buildingId": "B7", "buildingName": "东区7号楼", "active": 3, "exceptions": 1},
        {"buildingId": "B8", "buildingName": "东区8号楼", "active": 1, "exceptions": 0},
    ],
    "exceptions": [
        {"no": "BX20261205001", "location": "B7 4F-402", "kindLabel": "学生申请撤销", "detail": "需要管理员判断"}
    ],
    "aiReview": {"total": 1, "recent": [{"orderNo": "BX20261205001", "status": "SUCCEEDED", "latencyMs": 35}]},
    "users": {"students": 3, "workers": 2, "admins": 1, "inactive": 0},
}


def test_intent_routes_common_admin_questions():
    assert assistant.intent_of("当前总体情况如何？") == "overview"
    assert assistant.intent_of("哪些工单需要关注？") == "attention"
    assert assistant.intent_of("AI 复核有没有失败？") == "ai"
    assert assistant.intent_of("人员配置是否正常？") == "personnel"
    assert assistant.intent_of("维修效率指标怎么看？") == "metrics"
    assert assistant.intent_of("BX20261205001 现在怎样？") == "order"


def test_local_overview_uses_real_facts(monkeypatch):
    monkeypatch.setenv("AI_MODE", "rules")
    result = assistant.answer("当前总体情况如何？", FACTS)
    assert result["source"] == "local-rule"
    assert "4 张在办" in result["answer"]
    assert "BX20261205001" in result["answer"]
    assert result["suggestions"]


def test_assistant_endpoint_returns_structured_answer(monkeypatch):
    monkeypatch.setenv("AI_MODE", "rules")
    client = TestClient(ai_app.app)
    response = client.post("/assistant", json={"message": "人员配置是否正常？", "facts": FACTS})
    assert response.status_code == 200
    body = response.json()
    assert body["intent"] == "personnel"
    assert "学生 3" in body["answer"]
    assert body["source"] in {"local-rule", "llm"}
def test_llm_context_excludes_specific_room_and_ticket_details():
    context = assistant._llm_facts(FACTS)
    assert "exceptions" not in context
    assert "order" not in context
    assert "BX20261205001" not in str(context)
    assert context["active"] == 4
    assert context["users"]["workers"] == 2
def test_model_enhanced_answer_is_plain_text(monkeypatch):
    monkeypatch.setenv("AI_MODE", "llm")
    monkeypatch.setattr(llm, "enabled", lambda: True)
    monkeypatch.setattr(llm, "complete_text", lambda messages, max_tokens=650: {
        "content": "**当前概况**\n* 在办 4 张\n* 例外 1 条",
        "model": "agnes-3.0-flash",
        "latencyMs": 12,
    })
    result = assistant.answer("当前总体情况如何？", FACTS)
    assert result["source"] == "llm"
    assert "**" not in result["answer"]
    assert "* 在办" not in result["answer"]
    assert "· 在办 4 张" in result["answer"]
