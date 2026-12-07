# Production acceptance tools

These scripts exercise a running environment. They are not a substitute for a real pilot
with real users and signed business acceptance.

## Required environment

- API base: `ACCEPTANCE_BASE_URL` (default `http://127.0.0.1:8082/api/v1`)
- Root health/metrics base: `ACCEPTANCE_ROOT_URL` (default derived from API base)
- Student/worker/admin test accounts and passwords
- A valid PNG at `app/screens/vue/student-home.png` for upload checks

## Commands

```powershell
node app/tests/acceptance/run.mjs
node app/tests/acceptance/security.mjs
node app/tests/acceptance/resilience.mjs
node app/tests/acceptance/people.mjs
$env:LOAD_REQUESTS='100'; $env:LOAD_CONCURRENCY='10'; node app/tests/acceptance/load.mjs
node app/tests/acceptance/preflight.mjs
node app/tests/shoot-three-apps.mjs
node app/tests/acceptance/run-all.mjs
```

截图验收需要三端开发服务器（5173/5174/5175）和 Playwright。通过 `PLAYWRIGHT_MODULE` 指向已安装的 Playwright，或在本机安装后直接运行。默认输出到被忽略的 `app/tests/acceptance/screenshots/`；只有显式设置 `SCREENSHOT_DIR=app/screens/three-apps` 才更新正式归档。隔离测试库可用 `ACCEPTANCE_RESET_RATE_LIMIT=1` 在预检阶段清理登录失败计数。

The scripts write `report.json`, `security-report.json`, `resilience-report.json`,
`people-report.json`, and `load-report.json`. Load checks fail above 1% errors or P95 2000 ms. The AI outage drill
must be performed separately: stop the AI process, submit a real order, verify
`levelSource=FALLBACK`, then restart AI and verify `/health`.

Opt-in backend integration checks:

```powershell
# A local MySQL test database is required.
$env:RUN_MYSQL_LOCK_TEST='true'; cd app/server; mvn -Dtest=ScheduledTaskLockMySqlTest test

# A local S3-compatible service is required; the test creates the configured test bucket when missing. Defaults target MinIO on port 19000.
$env:RUN_S3_STORAGE_TEST='true'; cd app/server; mvn -Dtest=S3FileStorageIntegrationTest test
```

These checks are skipped in the normal build because they depend on external services.

## 改版浏览器验收

在独立演示库启动后端与三个前端，开启 APP_DEMO 供测试时钟调用。设置 ACCEPTANCE_BASE_URL；如果使用替代端口，再设置 ACCEPTANCE_STUDENT_URL、ACCEPTANCE_WORKER_URL、ACCEPTANCE_ADMIN_URL 为各端的 origin。提供 Playwright 模块和可运行的 Chromium。执行 node app/tests/acceptance/redesign-e2e.mjs。可设置 REDESIGN_REPORT 输出证据文件；设置 REDESIGN_SCREENSHOT_DIR 可同时保存首页和核心表单视口截图。

- ACCEPTANCE_ISOLATED_B8=1 只用于预置 B8 和 W0512 的隔离演示库。测试临时停用该师傅，并在 finally 中恢复。
- ACCEPTANCE_USE_AI_FIXTURE=1 用于 E03。先运行 node app/tests/acceptance/ai-fixture.mjs 并将后端 AI_SERVICE_URL 指向该服务。夹具只监听本机并返回可控结果，实际模型联调应另行记录。
- 恢复验证 E06 使用已构建的 JAR。设置 DB_NAME 为匹配 dorm_repair_redesign_ 前缀的专用库并配置凭据，再执行 pwsh -File app/tests/acceptance/redesign-recovery.ps1 -EvidenceDirectory <目录>。该库应专用于此脚本，脚本会启动、停止并重启自己的后端和 AI 夹具。执行期间等待真实租约到期。
- MySQL 摘要查询计数使用 RUN_MYSQL_SUMMARY_TEST=true 和相同类型的专用库。执行 mvn -q -Dtest=OrderSummaryMySqlTest test，测试数据随事务回滚。

MySQL 风险队列容量验证使用 `RUN_MYSQL_RISK_QUEUE_TEST=true` 和同一前缀的专用库，执行 `mvn -q -Dtest=AiRiskReviewQueueMySqlTest test`。测试会明确断言 200 条失效事项转为 `SUPERSEDED`，且有效事项仍可见。
