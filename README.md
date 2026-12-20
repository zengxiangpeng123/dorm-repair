# 宿舍维修系统

面向学生、维修师傅和后勤管理员的宿舍报修闭环系统。系统覆盖报修提交、AI 理解与定级、派工、维修、配件、验收、返修、异常处理和归档，并保留每一步的业务事件与 AI 审计记录。

当前版本把学生端和师傅端做成移动优先界面，把管理端做成桌面工作台。正常工单尽量自动流转，需要人工判断的 AI 风险、返修申请和业务例外集中进入管理端复核。

## 当前状态

- 更新时间：2026-12-07
- 当前分支基线：`main`
- 最近验证：后端 `150` 项测试通过，其中 `4` 项外部集成测试跳过；AI `41` 项测试通过；学生端 `2` 项单测通过；三端生产构建通过
- 线上课程验收入口：[https://zengxiangpeng.xyz/](https://zengxiangpeng.xyz/)
- 线上路由：学生端 `/repair/student/`，师傅端 `/repair/worker/`，管理端 `/repair/admin/`

## 在线演示与验收

| 角色 | 入口 | 演示账号 |
|---|---|---|
| 学生 | [学生端](https://zengxiangpeng.xyz/repair/student/) | `S001` |
| 维修师傅 | [师傅端](https://zengxiangpeng.xyz/repair/worker/) | `W0428` |
| 管理员 | [管理端](https://zengxiangpeng.xyz/repair/admin/) | `A001` |

课程验收账号、统一演示口令和操作步骤集中在 [网站使用指南](new-docs/网站使用指南.md)。首页目前也公开展示演示账号和口令。正式公开运营前必须移除公开凭据并轮换账号密码。

## 核心功能

### 学生端

- 手机端提交报修，填写位置、故障描述和照片
- 查看 AI 定级依据、处理进度和维修记录
- 维修完成后验收，或在允许的阶段申请撤销
- 对结果不满意时发起返修申请

### 师傅端

- 手机端查看本楼任务、接单、到楼和维修进度
- 记录维修结果、缺件和配件到货
- 接收返修任务并提交重新处理结果
- 支持单手操作、底部导航和移动端安全区域

### 管理端

- 监测台查看在办工单、例外、返修和 AI 审计
- 人员管理支持角色筛选、启停和账号维护
- AI 风险复核采用“模型建议、人工决定、全程留痕”
- 模型设置页可配置 Agnes 地址、模型、密钥和降级开关
- 工作台助手提供只读问答，可汇总待办、风险、人员、统计口径和单号概况
- 业务处置、返修审查、批量派工、配件到货和撤销审批集中处理

## AI 设计

系统采用规则闸门与 Agnes 模型增强组合，模型不可用时继续走规则兜底，不阻断学生报修。

- 默认模型：`agnes-3.0-flash`
- 默认 OpenAI 兼容地址：`https://api.agnes-ai.cn/v1`
- 管理端“模型设置”可在线修改运行参数，密钥只显示末四位
- 本地密钥保存在被 Git 忽略的 `app/ai/.env.local`
- 生产密钥通过部署环境变量或密钥管理系统注入
- AI 只给出定级、风险复核和管理问答建议，不直接推进工单状态
- 超时、限流、断线或非法输出会退回规则结果并写入审计状态

详细设计见 [AI 功能设计](new-docs/02_AI功能设计) 和 [AI 服务说明](app/ai/README.md)。

## 技术架构

| 模块 | 技术 | 目录 | 默认地址 |
|---|---|---|---|
| 统一入口页 | HTML/CSS | `portal/` | 由线上站点根路径提供 |
| 学生端 | Vue 3 + Vite | `app/student-web/` | `http://localhost:5173/student/` |
| 师傅端 | Vue 3 + Vite | `app/worker-web/` | `http://localhost:5174/worker/` |
| 管理端 | Vue 3 + Vite | `app/admin-web/` | `http://localhost:5175/admin/` |
| 后端 | Java 17 + Spring Boot 4 + MyBatis-Plus | `app/server/` | `http://127.0.0.1:8082` |
| AI 服务 | Python + FastAPI | `app/ai/` | `http://127.0.0.1:8001` |
| 数据库 | MySQL 8 | `app/server/src/main/resources/db/` | 由环境变量配置 |
| 部署 | Docker Compose + Nginx | `deploy/` | 见部署说明 |

## 本地启动

### 1. 准备依赖

- Java 17、Maven 3.9+
- Node.js 20+ 和 npm
- Python 3.13 或项目支持的兼容版本
- MySQL 8
- 可选的 S3 兼容对象存储，普通本地演示可使用默认文件配置

### 2. 初始化数据库

创建独立开发库并导入结构和演示数据。不要把开发数据导入生产库。

```powershell
$env:DB_NAME = 'dorm_repair_dev'
$env:DB_USER = 'root'
$env:DB_PASSWORD = '<你的数据库密码>'
```

结构文件：`app/server/src/main/resources/db/schema.sql`

演示数据：`app/server/src/main/resources/db/data.sql`

已有数据库升级请使用 [迁移脚本说明](deploy/scripts/README.md)，不要同时执行全量建库和增量迁移。

### 3. 准备 AI 环境

```powershell
cd app\ai
py -3.13 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
```

如需真实模型，在本机创建 `app/ai/.env.local`：

```text
AI_MODE=llm
AI_BASE_URL=https://api.agnes-ai.cn/v1
AI_MODEL=agnes-3.0-flash
AI_API_KEY=<你的密钥>
AI_TIMEOUT_S=20
AI_CACHE_TTL_S=3600
```

该文件已被 Git 忽略。也可以启动后在管理端“模型设置”中配置，避免把密钥写进命令历史。

### 4. 启动 AI 与后端

在项目根目录运行：

```powershell
$env:AI_PYTHON = (Resolve-Path 'app\ai\.venv\Scripts\python.exe').Path
$env:AI_SERVICE_URL = 'http://127.0.0.1:8001'
.\start.bat
```

`start.bat` 会启动 AI 服务和后端。也可以分别运行：

```powershell
cd app\ai
.\.venv\Scripts\python.exe -m uvicorn app:app --host 127.0.0.1 --port 8001
```

```powershell
cd app\server
mvn spring-boot:run
```

后端就绪检查：`http://127.0.0.1:8082/actuator/health/readiness`

### 5. 启动三个前端

首次进入各目录执行 `npm ci`，随后分别启动：

```powershell
cd app\student-web
npm run dev
```

```powershell
cd app\worker-web
npm run dev
```

```powershell
cd app\admin-web
npm run dev
```

三端都会把 `/api` 代理到 `http://127.0.0.1:8082`。如后端端口不同，设置 `DORM_API_PROXY`。

## 常用环境变量

| 变量 | 作用 | 默认值 |
|---|---|---|
| `SERVER_PORT` | 后端端口 | `8082` |
| `AI_PORT` | AI 服务端口 | `8001` |
| `STUDENT_WEB_PORT` | 学生端端口 | `5173` |
| `WORKER_WEB_PORT` | 师傅端端口 | `5174` |
| `ADMIN_WEB_PORT` | 管理端端口 | `5175` |
| `DORM_API_PROXY` | 前端 API 代理目标 | `http://127.0.0.1:8082` |
| `DB_HOST` / `DB_PORT` | MySQL 地址 | `127.0.0.1:3306` |
| `DB_NAME` / `DB_USER` / `DB_PASSWORD` | 数据库连接 | 按本地环境设置 |
| `AI_MODE` | `rules` 或 `llm` | `rules` |
| `AI_BASE_URL` | OpenAI 兼容接口 | `https://api.agnes-ai.cn/v1` |
| `AI_MODEL` | 模型名称 | `agnes-3.0-flash` |
| `AI_TIMEOUT_S` | AI 服务调用超时 | `20` |
| `AI_REVIEW_ENABLED` | 是否启用后台 AI 复核 | `true` |
| `AI_RISK_REVIEW_WRITE_ENABLED` | 是否写入 AI 风险复核队列 | `true` |
| `APP_DEMO` | 演示时钟与演示接口 | `false` |

## 验证与测试

### 后端

```powershell
cd app\server
mvn -q test
```

当前基线：`150` 项测试，`4` 项依赖外部 MySQL/S3 的测试按开关跳过。

### AI 服务

```powershell
cd app\ai
.\.venv\Scripts\python.exe -m pytest -q
.\.venv\Scripts\python.exe evaluate_cases.py
```

当前基线：`41 passed`。

### 前端

```powershell
cd app\student-web
npm run test:unit
npm run build
```

```powershell
cd app\worker-web
npm run test:unit
npm run build
```

```powershell
cd app\admin-web
npm run test:unit
npm run build
```

当前基线：学生端 `2` 项单测通过；三端生产构建通过。师傅端和管理端当前没有单元测试文件，仍会执行构建验证。

浏览器全链和截图验收见 [验收工具说明](app/tests/acceptance/README.md)。

## 文档入口

当前有效设计文档统一放在 [new-docs](new-docs/README.md)：

- [现状与改版目标](new-docs/00_现状与改版目标)
- [业务与总体架构](new-docs/01_业务与总体架构)
- [AI 功能设计](new-docs/02_AI功能设计)
- [界面与交互设计](new-docs/03_界面与交互设计)
- [三端 UI 改写方案](new-docs/03_界面与交互设计/三端UI改写方案/README.md)
- [接口、数据与工程设计](new-docs/04_接口、数据与工程设计)
- [实施与验证](new-docs/05_实施与验证)
- [网站使用指南](new-docs/网站使用指南.md)

`docs/` 目录保留连续的课程受控设计、历史交付和归档资料，阅读规则见 [docs/README.md](docs/README.md)。其中 `01_需求`、`02_流程与状态`、`05_交付文档` 和 `99_存档` 主要用于课程交付与历史追溯，当前实现依据以 `new-docs/` 和代码为准。

## 目录结构

```text
dorm-repair/
├─ portal/                 统一三端入口页
├─ app/
│  ├─ student-web/         学生移动端
│  ├─ worker-web/          师傅移动端
│  ├─ admin-web/           管理桌面端
│  ├─ server/              Java 后端
│  ├─ ai/                  FastAPI AI 服务
│  └─ tests/               验收、浏览器和集成测试
├─ new-docs/               当前设计、实施与使用文档
├─ docs/                   课程受控文档、历史交付与归档
├─ deploy/                 Docker、Nginx、迁移、备份与监控
├─ prototype/              历史离线原型，仅作视觉与流程参照
├─ start.bat               Windows 本地启动入口
└─ README.md
```

## 部署

生产部署必须完成 TLS、密钥管理、MySQL 迁移、私有 S3、备份恢复、监控告警和回滚演练。不要直接把本地 `.env.local`、演示账号或公开首页凭据用于生产。

部署步骤与生产限制见 [deploy/README.md](deploy/README.md)，运行配置和容器说明见 [本地启动与部署配置](new-docs/04_接口、数据与工程设计/本地启动与部署配置.md)。

## 安全边界

- 公开仓库不得包含真实 AI 密钥、数据库密码、TLS 私钥或生产环境变量
- 本地 `Codex工作区/` 已被 Git 忽略，用于截图、验收证据和临时运行文件
- 管理端 AI 助手只读，不直接修改工单状态
- AI 风险必须由管理员确认，返修必须经过人工审查
- 首页公开的课程验收凭据只适用于演示环境
