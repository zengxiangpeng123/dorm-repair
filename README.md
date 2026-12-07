# 宿舍维修系统（V5.0）

一个能自己跑完的宿舍报修闭环：学生拍照提交 → 系统定级派工 → 师傅进楼维修 → 学生验收 → 归档。
目标不是"做得像大厂系统"，而是**证明正常维修链不需要人催、返修必须人工审查、每步都留痕**。

---

## 现在到哪一步了（2026-11-19）

| 里程碑 | 内容 | 状态 |
|---|---|---|
| M1 | Spring Boot 4 骨架 + 状态机内核 + 一条链 | ✅ JUnit 145 项 + 验收套件 |
| M2 | MySQL 8 + MyBatis-Plus，三端人员分表与迁移版本管理 | ✅ 新库 21 表（含迁移记录表）、旧库迁移与重复执行验收 |
| M3 | Python AI 定级服务，规则闸门与模型兜底 | ✅ 真实模型联调 + 31 项 pytest |
| M4 | 学生、师傅、管理端三个独立 Vue 应用 | ✅ 三端构建与隔离检查通过 |
| M5 | Bearer Token、返修审查、真实文件、幂等与生产运维配置 | 🟡 本地预验收通过，目标环境待部署 |

**界面现在看哪儿**：
- 正式前端（三个独立 Vue 应用，接真接口）：学生 `http://localhost:5173/`、师傅 `http://localhost:5174/`、管理端 `http://localhost:5175/`；需要先起后端 8082。
- 旧共享前端 `app\web` 仅保留为兼容与原型参考，不再作为三端正式入口。
- 原型（零依赖假数据，双击就开）：`prototype\index.html` —— 视觉定稿的依据，留着当"改过不止一版"的证据。

`app\screens\three-apps\` 是三端拆分后的 12 张验收截图（学生 4、师傅 4、管理端 4），覆盖报修、任务、返修审查弹层与人员管理。`app\screens\vue\` 和 `app\screens\` 里的旧截图只作视觉参照。

---

## 怎么跑起来

五个进程：AI（Python 8001）、后端（Java 8082）、学生端（5173）、师傅端（5174）、管理端（5175）；三个前端均将 `/api` 代理到 8082。

**Windows 启动**。先初始化指定的数据库。用 Python 虚拟环境安装 `app/ai/requirements.txt`，然后在项目根目录启动。

```powershell
$env:DB_NAME = 'dorm_repair_dev'
$env:DB_USER = 'root'
# 在当前终端设置实际的 DB_PASSWORD。
$env:AI_PYTHON = (Get-Command python).Source
$env:AI_MODE = 'rules'
.\start.bat
```

`start.bat` 启动 Python AI 和 Java 后端。后端套件构建失败时停止脚本。AI 通过单独窗口运行，关掉对应窗口即可停止。后端就绪地址为 `/actuator/health/readiness`。演示接口需要显式设置 `APP_DEMO=true`。

| 配置 | 环境变量 |
|---|---|
| 后端与 AI 端口 | `SERVER_PORT`、`AI_PORT`，默认 8082、8001 |
| 前端开发端口 | `STUDENT_WEB_PORT`、`WORKER_WEB_PORT`、`ADMIN_WEB_PORT`，默认 5173、5174、5175 |
| 前端代理 | `DORM_API_PROXY`，默认 `http://127.0.0.1:8082` |
| 数据库 | `DB_HOST`、`DB_PORT`、`DB_NAME`、`DB_USER`、`DB_PASSWORD` |
| AI | `AI_PYTHON`、`AI_SERVICE_URL`、`AI_TIMEOUT_MS`、`AI_REVIEW_TIMEOUT_MS` |

### 初始化本地开发库

先在 MySQL 创建独立数据库并授权。下面示例将结构导入当前 `DB_NAME`。执行演示数据导入前确认目标库可覆盖样本数据，脚本中的固定 `USE` 会在输入时移除。

```powershell
if ($env:DB_NAME -ne 'dorm_repair_dev' -or -not $env:DB_PASSWORD) { throw '请先设置独立开发库和凭据' }
$OutputEncoding = [System.Text.UTF8Encoding]::new($false)
$env:MYSQL_PWD = $env:DB_PASSWORD
try {
    Get-Content app/server/src/main/resources/db/schema.sql -Raw -Encoding UTF8 |
        mysql --host=127.0.0.1 --user=$env:DB_USER --default-character-set=utf8mb4 $env:DB_NAME
    if ($LASTEXITCODE) { throw '结构导入失败' }
    (Get-Content app/server/src/main/resources/db/data.sql -Raw -Encoding UTF8) -replace '(?m)^USE dorm_repair;', '' |
        mysql --host=127.0.0.1 --user=$env:DB_USER --default-character-set=utf8mb4 $env:DB_NAME
    if ($LASTEXITCODE) { throw '演示数据导入失败' }
} finally {
    Remove-Item Env:MYSQL_PWD
}
```

已有分表库的升级入口见 [迁移说明](deploy/scripts/README.md)。

### 前端（三个独立 Vue 应用）怎么起

分别开三个终端，首次各自执行 `npm ci`：

```powershell
cd app\student-web; npm run dev   # http://localhost:5173/student/
cd app\worker-web;  npm run dev   # http://localhost:5174/worker/
cd app\admin-web;   npm run dev   # http://localhost:5175/admin/
```

三端使用不同 session key，可同时登录；共享的只有 `app\web\packages\contract` 中的状态/事件展示契约。构建前把 `$env:TEMP` 指到各应用 `.tmp`，再执行 `npm run build`。三端均设置 `strictPort`，端口被占用会直接失败，不会静默换端口。


## 怎么证明它是对的

| 要证明的事 | 一条命令 | 期望 |
|---|---|---|
| 9 状态 14 转移，状态机与业务闭环回归 | `cd app\server; mvn -q test` | `Tests run: 145, Failures: 0, Errors: 0（4 skipped）` |
| 一条链真跑通（打真服务，不是 mock） | `pwsh -NoProfile -File app\server\tests\m1-chain.ps1` | `13 通过 / 0 失败` |
| 重启之后数据还在（真 MySQL） | `pwsh -NoProfile -File app\server\tests\m2-mysql.ps1` | `16 通过 / 0 失败` |
| AI 接上了；**杀掉 AI 之后建单仍成功**走兜底 | `pwsh -NoProfile -File app\server\tests\m3-ai.ps1` | `20 通过 / 0 失败` |
| 新审查链 R1/R2、反复返修例外、最终关闭整条链 | `pwsh -NoProfile -File app\server\tests\m4-rework.ps1` | `26 通过 / 0 失败` |
| 真 Bearer Token、三角色权限、system 令牌与越权 | `pwsh -NoProfile -File app\server\tests\m5-auth.ps1` | `36 通过 / 0 失败` |
| AI 规则、匿名评测、分类器与 LLM 兜底 | `cd app\ai; <venv>\python.exe -m pytest -q` | `41 passed` |
| 前端状态词、五步进度与倒计时 | `cd app\web; npm run test:unit` | `8 passed` |
| 原型状态机与后端一致（离线也算得对） | `node prototype/tests/selftest.js prototype` | `34 通过 / 0 失败` |

看接口而不是跑脚本：

- `GET /api/v1/state/matrix` —— 140 种组合哪些合法
- `GET /api/v1/ai/health` —— AI 服务、LLM 模式与模型匹配状态
- `POST /api/v1/orders` + `POST /api/v1/orders/{no}/finish` —— 故意用错状态，看是不是 409 且 `allowed` 列出来

---

## 目录

```
宿舍维修系统\
├─ README.md                     本文件
├─ start.bat                     双击起 AI + 后端
├─ docs\                         文档（只放文档）
│  ├─ README.md                  文档索引：每份各管什么、冲突信谁
│  ├─ 01_需求\                   需求报告 / 闭环大纲 xmind / 口径统一说明
│  ├─ 02_流程与状态\             流程图、状态机图（html 看细节，png 贴 PPT）
│  ├─ 03_系统设计\               SYS-003 接口契约（语言中立，Java 照它实现）
│  ├─ 04_项目管理\               流程计划 / 原型评审 / 代码实施计划 / 答辩脚本
│  └─ 99_存档\                   上一版原件 + 旧 Node 实现 zip（只读）
├─ prototype\                    ★ 原型（离线可跑，假数据，只当视觉与交互标准）
│  ├─ index.html                 三端入口（桌面页）
│  ├─ lab.html                   状态机自检台：140 种组合自己点
│  ├─ student\ worker\ admin\    11 页
│  └─ reference\stitch-12屏\     原始 AI 生成稿（只读，别改）
├─ app\                          ★ 正式项目
│  ├─ server\                    Spring Boot 4 + MyBatis-Plus + MySQL
│  ├─ ai\                        Python + FastAPI 定级服务
│  ├─ student-web\               学生独立应用 :5173
│  ├─ worker-web\                师傅独立应用 :5174
│  ├─ admin-web\                 管理端独立应用 :5175
│  ├─ web\packages\contract\     只读共享契约
│  └─ screens\                   截图证据；three-apps\ 为当前三端验收图，vue\ 为旧版共享界面
└─ ..\rules\                     AI 开发规则 7 篇（技术栈 / 目录 / 口径 / 代码 / 测试 / 协作）
```

---

## 三端各跑在哪（别搞错）

| 端点 | 设备 | 谁用 | 在哪儿用 |
|---|---|---|---|
| 学生端 | **手机**（430 宽竖屏） | 报修的学生 | 宿舍里、走廊上，扫码就进 |
| 师傅端 | **手机**（430 宽竖屏） | 跑楼的维修师傅 | 站着、走着、在门口，一只手操作 |
| 管理端 | **电脑**（桌面 1440） | 后勤维修部的督察/主任 | 办公室，看台账和例外 |

学生端和师傅端固定 430 宽、底部浮动导航、按钮大一号；管理端是左侧深色导航 + 密集表格 + 鼠标 hover，**不要做成手机壳**。

---

## 三条铁律

1. **`prototype/` 只读物证。** 原型零依赖可双击跑，是"改过不止一版"的证据；新功能只进 `app/`，不许把原型的逻辑复制过去。
2. **原型用假数据，`app/` 用真数据库，两者不混。**
3. **文档只放 `docs/`，代码只放 `prototype/` 和 `app/`。** 交作业时能单独打包。

---

## 口径标准

工单怎么流转，冲突时按这个顺序取：

1. `SYS-004 状态机设计`（外部标准；当前实现为 **9 状态 / 14 转移**，新增维修中撤销）
2. [闭环大纲 xmind](docs/01_需求/宿舍维修%20·%20项目完整闭环-V5.0.xmind)（业务闭环）
3. [状态机图](docs/02_流程与状态/工单状态机图-V5.0.html) / [流程图](docs/02_流程与状态/宿舍维修流程图-V5.0.html)（图化，可能有笔误，不是源头）

代码里对这张表的唯一实现是 `app/server/.../statemachine/TransitionTable.java`；
原型 `prototype/assets/app.js` 有一份等价实现，只用于离线演示。
`status` 只能由 `OrderStateService.transit()` 改，service 里不许出现 `setStatus(...)`。

---

## 这套东西能证明什么 / 不能证明什么

能证明（测试 + 手点都验过）：

- 一条链自己走完：提交 → 派工 → 到门打卡 → 完工 → 验收 → 归档；
- 非法转移**当场**被拒（409），且**被拒后状态一个字没变**（`updateCas` 受影响行数≠1 → 409，测试里逐条断言）；
- 版本冲突（两个人同时点）→ `409 VERSION_CONFLICT`「状态已变化，请刷新」；
- AI 挂了不影响学生报修：1500ms 超时 → 兜底档 + `levelSource=FALLBACK`，且兜底也认安全类词；
- 数据真落 MySQL：杀进程重启，单子、事件、照片都还在（`m2-mysql.ps1` 第 11-13 项）；
- 例外清单只出约定那四类；超预算那笔账**花过就留着**，配件到货后仍在清单里直到归档。

仍不能证明（诚实写在前面）：

- 本地已完成 200 请求、并发 20 的读压测（P95 270.36 ms、错误率 0）；目标环境容量、持续压测与真实试点仍未完成；
- 真模型：已接入 `agnes-3.0-flash`，模型限流/超时/非法输出时自动退回规则；
- 真实上传：上传接口、私有文件读取、S3 兼容存储和孤儿清理已实现，生产桶尚未部署；
- 多楼栋组织树：样本只有 B7/B8 两栋；
- 界面：学生、师傅、管理端已拆成三个独立 Vue 应用，各自拥有入口、路由、会话、API 与构建；旧 `app\web` 不再作为正式入口。
- 本机已完成预验收，但目标环境容器、HTTPS、真实 S3、告警接收器与真实试点尚未完成，不能据此宣称生产就绪。

---

## 三处与 SYS-004 的差异（都写在代码注释里）

- **G-01** 返修单验收通过时原单 `返修中 → 已关闭`，14 条转移里没有这条边 → 按**级联副作用**处理（事件 `ORIGIN_CLOSED`，不占名额）。返修单生成与级联关闭已实现。
- **G-02** 师傅进楼后学生可提交撤销申请，管理员通过 `POST /orders/{no}/admin-cancel` 批准后进入已取消；该入口要求存在学生申请并填写决定原因，已按正式业务接口实现。
- **G-03** 主指标为无管理员介入完成率：已完成/已关闭工单中没有 ADMIN 角色事件的占比；`strictZero` 仅作事件级诊断，不与主流程目标混用。
