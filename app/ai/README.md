# app/ai —— AI 定级、复核与管理问答服务（Python + FastAPI）

负责故障定级、后台模型复核，以及管理台只读问答。

**它不认识工单，不连数据库，不改状态。** 状态怎么流转由 Java 那边的状态机管。AI 判错了顶多定级不准，不会让单走错。

## 跑起来

```powershell
# 用已经建好的 venv（别用系统那个 3.14）
D:\develop\python-envs\dorm-ai\Scripts\python.exe -m uvicorn app:app --host 127.0.0.1 --port 8001
```

或双击 `start-ai.bat`。

真模型配置放在 `app/ai/.env.local`（已被 Git 忽略）：

```text
AI_MODE=llm
AI_BASE_URL=https://api.agnes-ai.cn/v1
AI_MODEL=agnes-3.0-flash
AI_API_KEY=sk-...
AI_TIMEOUT_S=20
AI_CACHE_TTL_S=3600
```

模型限流、超时或非法 JSON 时，服务自动退回规则结果，不阻断建单。

装依赖（只在换机器时需要）：

```powershell
$env:UV_DEFAULT_INDEX = 'https://mirrors.aliyun.com/pypi/simple'
D:\develop\uv\uv.exe pip install --python 'D:\develop\python-envs\dorm-ai\Scripts\python.exe' -r requirements.txt
```

> 本机 pip 只能走阿里云源：清华源在这台机器上 TLS 握手直接 EOF。

## 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/health` | `{"status":"UP","rules":5,...}`，Java 的 `/api/v1/ai/health` 就是打它 |
| POST | `/classify` | 入参 `{"desc":"..."}`，出 `category / level / confidence / basis / fallback` |
| GET | `/rules` | 词表预览，写文档时引用它，别抄源码 |
| POST | `/assistant` | 管理端只读问答，入参包含问题和实时聚合事实 |
| GET | `/config` | 读取当前模型运行配置，密钥只返回末四位 |
| PUT | `/config` | 保存模型配置到本机忽略文件并立即生效 |
| POST | `/config/test` | 使用草稿参数测试 Agnes 连接 |

`/classify` 返回示例：

```json
{"category":"给排水","level":"紧急","confidence":0.94,
 "basis":"命中「软管/滴水」，归给排水；描述提到「快接满了」，按浸水风险算安全类，直接定紧急",
 "fallback":false}
```

## 规则兜底与模型增强

规则层始终保留，负责安全词闸门、快速定级和模型异常降级。Agnes 负责复杂描述复核与管理问答的语言组织，所有模型输出仍受字段校验和只读边界约束。

规则优先级：

1. **安全类词**（漏电/触电/打火/冒烟/起火/焦味/煤气味）命中 → 直接「紧急」，不再往下判
2. **定类型**：五类关键词表，命中词越多置信度越高（最多 0.99）
3. **定紧急**：给排水里出现浸水风险词（快接满/接满了/淹没/积水/全是水）→ 直接「紧急」；出现影响使用词（没法用/洗不了澡/影响上课）→ 「较急」；否则「普通」
4. **置信度 < 0.70** → 保守升一档，并把这步写进依据

## 怎么证明它对

```powershell
D:\develop\python-envs\dorm-ai\Scripts\python.exe -m pytest -q
D:\develop\python-envs\dorm-ai\Scripts\python.exe evaluate_cases.py --output ..\..\Codex工作区\ai-evaluation-report.json
```

期望 `41 passed`。覆盖规则定级、匿名评测样本、分类器、LLM JSON 解析、供应商故障码与断线兜底。

端到端（含"杀掉 AI 后建单仍成功"）在 `../server/tests/m3-ai.ps1`，20 项。

## 文件

```
app/ai/
├── app.py             FastAPI 接口
├── rules.py           规则本体 + Verdict
├── classifier.py      快速分类入口
├── llm.py              Agnes 模型调用与 JSON 解析
├── assistant.py        管理台只读问答规则与模型增强
├── settings.py         模型运行配置、密钥脱敏和连接测试
├── evaluation/        匿名规则评测样本
├── evaluate_cases.py  生成类别、等级、依据和人工复核报告
├── test_*.py          41 条 pytest
├── requirements.txt   钉版本
└── start-ai.bat       双击起服务
```
