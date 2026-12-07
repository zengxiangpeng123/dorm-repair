# app/ai —— AI 定级、复核与管理问答服务

Python + FastAPI 服务，负责故障定级、后台模型复核，以及管理台只读问答。

AI 服务不连接业务数据库，也不直接修改工单状态。状态流转仍由 Java 后端的状态机控制。模型判错最多影响建议和定级结果，不会绕过人工复核推进工单。

## 启动

推荐使用项目内隔离虚拟环境：

```powershell
cd app\ai
py -3.13 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\python.exe -m uvicorn app:app --host 127.0.0.1 --port 8001
```

也可以双击 start-ai.bat。若使用其他 Python 环境，通过 AI_PYTHON 指定解释器。

## 模型配置

默认模型为 Agnes 3.0 Flash，兼容 OpenAI Chat Completions 接口：

```text
AI_MODE=llm
AI_BASE_URL=https://api.agnes-ai.cn/v1
AI_MODEL=agnes-3.0-flash
AI_API_KEY=<你的密钥>
AI_TIMEOUT_S=20
AI_CACHE_TTL_S=3600
```

本地密钥放在 app/ai/.env.local，该文件已被 Git 忽略。也可以启动后在管理端“模型设置”页面配置，密钥只显示末四位。

模型限流、超时、断线或输出非法时，服务自动退回规则结果，不阻断建单。

## 运行模式

- rules：只使用本地规则，毫秒级，断网可运行
- llm：规则闸门加 Agnes 模型增强，适合真实模型联调和验收
- 未配置有效密钥时，llm 模式会按降级策略退回规则结果

## 接口

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | /health | 服务健康、规则数量和模型状态 |
| POST | /classify | 对报修描述分类、定级并返回依据 |
| GET | /rules | 查看规则词表和分类口径 |
| POST | /assistant | 管理端只读问答，输入问题和后端聚合事实 |
| GET | /config | 读取当前模型运行配置，密钥脱敏 |
| PUT | /config | 保存模型配置并立即生效 |
| POST | /config/test | 使用草稿参数测试 Agnes 连接 |

/classify 返回示例：

```json
{
  "category": "给排水",
  "level": "紧急",
  "confidence": 0.94,
  "basis": "命中软管或滴水关键词，并按浸水风险升级为紧急",
  "fallback": false
}
```

## 规则兜底

规则层始终保留，负责安全词闸门、快速定级和模型异常降级。Agnes 负责复杂描述复核和管理问答的语言组织，模型输出仍受字段校验和只读边界约束。

规则优先级：

1. 安全类词命中时直接判定紧急，例如漏电、触电、打火、冒烟、起火、焦味、煤气味
2. 按五类关键词判断故障类型
3. 给排水出现浸水风险时升级为紧急，影响使用时判定较急
4. 置信度低于阈值时保守升档，并写入判断依据

## 测试

```powershell
cd app\ai
.\.venv\Scripts\python.exe -m pytest -q
.\.venv\Scripts\python.exe evaluate_cases.py
```

当前基线为 41 passed。覆盖规则定级、匿名评测、分类器、LLM JSON 解析、供应商故障码、断线兜底和管理问答。

端到端“杀掉 AI 后建单仍成功”场景见 ../server/tests/m3-ai.ps1。

## 文件

```text
app/ai/
├─ app.py             FastAPI 接口
├─ rules.py           规则本体与判定结构
├─ classifier.py      快速分类入口
├─ llm.py             Agnes 调用、JSON 解析与降级
├─ assistant.py       管理端只读问答
├─ settings.py        模型运行配置、密钥脱敏和连接测试
├─ evaluation/        匿名评测样本
├─ evaluate_cases.py  生成评测报告
├─ test_*.py          pytest 测试
├─ requirements.txt   固定依赖版本
└─ start-ai.bat       Windows 启动入口
```
