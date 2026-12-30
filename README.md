# flyfish_ttg_aicenter · AI 中心

[![License: MITNC-1.1](https://img.shields.io/badge/License-MITNC--1.1-red.svg)](https://github.com/the-shop/mitnc/blob/v1.1/LICENSE)

flyfish 的独立 AI 中心服务。提供管理台、模型服务配置、用户与鉴权令牌、世界观/人格只读查阅、调用日志与额度，以及 `POST /v2/decisions`、`POST /v2/rule-qa` 两个模型调用接口。

AI 中心协议与接口契约以本仓库为唯一真源，`flyfish_ttg_platform` 只引用。

## 已实现能力

- **登录与账户**：首次空库按环境变量创建超级管理员；密码 BCrypt；登录令牌为 32 字节随机数，库中只存 SHA-256 摘要，有效期默认 12 小时，注销即失效。超级管理员可查用户、创建普通用户（登录名与初始密码均为用户 ID，角色 `USER`）并设置用户调用额度。用户可修改本人密码（改密撤销该用户的登录令牌，已签发 API 令牌不受影响）。
- **API 鉴权令牌**：用户可生成多条 `aic_` 前缀令牌，明文只在创建响应出现一次，库中只存 SHA-256 摘要，可吊销并记录最近使用时间。
- **模型服务**：增删改查、搜索、启停、连通性测试；可分别标记唯一的「决策默认模型」与「规则问答默认模型」，两个标记相互独立。只有已启用的 `OPENAI_COMPATIBLE` 服务可标记；标记新服务清除同类旧标记，停用或删除默认服务后清除对应标记。API 密钥 AES-256-GCM 加密落库，接口与页面只返回是否已配置，不回显明文或片段；编辑时留空保留原密钥，提交成功或关闭弹窗清空输入。
- **对话与工具调用**：统一经 JDK `HttpClient` 调用 `{baseUrl}/chat/completions`，非流式。连通性测试发送最小纯文本；决策把 flyfish_ttg_platform 的 `tools` 原样发送并解析第一个工具调用；规则问答发送纯文本且不发送 `tools`。
- **决策接口（协议 v2.0）**：`POST /v2/decisions`，Bearer 鉴权。按 `npc.personaId` 读取启用人格与所属世界观，按固定模板渲染提示词，使用决策默认模型。专用超时默认 50 秒；无可用默认模型/密钥无法解密、上游失败或输出非法返回 `50200`，超时返回 `50400`。
- **规则问答接口（协议 v1.0）**：`POST /v2/rule-qa`，Bearer 鉴权。只使用 `ruleQaDefault=1` 且启用的服务，检索与切片由 flyfish_ttg_platform 本地负责；按协议渲染规则书、候选片段与问题，要求模型输出单个 JSON 对象并校验引用/候选章节。允许一层 Markdown 代码围栏；`answerable=false` 时固定空回答/空引用，候选缺失/为空时按请求章节首次顺序补齐，候选越界返回 `50200`。专用超时默认 30 秒；无默认模型或密钥无法解密返回 `50300`，上游/模型/输出失败返回 `50200`，超时返回 `50400`。
- **用户额度与调用统计**：超级管理员可按用户设置累计调用次数上限与累计 Token 上限（空=不限，0=不允许调用）。连通性测试、决策、规则问答在每次调用模型前检查额度；用尽返回 `42900`，不访问上游、不写日志。调用次数按归属用户的日志条数（含失败与连通性测试），Token 按上游 `usage` 上报的 `total_tokens` 合计（未上报不估算）；当前调用可能越过 Token 上限，下一次调用拒绝。
- **调用日志与仪表盘**：仪表盘展示调用统计、已启用模型服务与人格数量、最近调用和环境版本。调用日志按页、结果、场景、用户筛选，记录服务/模型快照、归属用户、Token 用量、耗时、结果与错误摘要；删除模型服务后日志保留。连通性测试留存回复摘要；决策只记请求/战役/人格/工具元数据；规则问答只记请求 ID 等元数据，不落问题、切片、提示词、模型原文或回答；所有场景不记 API 密钥、鉴权令牌或工具参数。
- **世界观与人格库**：数据只由 flyfish_ttg_platform 通过同步接口推送，AI 中心只读查阅；人格必须挂靠一个世界观，普通用户只能查阅归属自己的数据。人格字段为名称、身份、人格介绍、标签、启停状态，无独立系统提示词。

## 技术栈与目录

| 层 | 选型 |
|---|---|
| 后端 | Java 26 · Spring Boot 4.1.1 · Spring Web · Spring Security · Spring Data JPA · Validation · H2 文件模式 |
| 前端 | Vue 3.5 · Vue Router 5 · Element Plus 2.14 · TypeScript 5.9 · Vite 8 |
| 模型调用 | JDK `HttpClient` 直连 OpenAI 兼容 `/chat/completions` |
| 测试 | JUnit 5 真实 HTTP + 随机端口；Playwright Core + 本机 Chrome 无头冒烟 |

```text
backend/            Spring Boot 后端、application.yml、生成物 schema.sql、测试
frontend/           Vue 3 管理台、e2e/smoke.mjs、dist 构建产物
tools/schema/       H2 表设计源、ctdutil 生成器与说明
docs/               接口契约、两个协议、HTTPS 部署、表设计总览
start.ps1 / stop.ps1 回环内一键启停（-Build/-Dev/-BackendOnly/-FrontendOnly/-Open/-KeyDir）
运行时 .probe/run/  启停脚本写入的后台日志与 PID（运行生成，不入库）
```

## 依赖与启动/构建/测试

前置：Java 26、Maven 3.9+、Node 24、pnpm。

```powershell
# 仓库根目录：一键启动（后端 8002 + 管理台 preview 4174）
.\start.ps1
.\start.ps1 -Build                         # 重建后端 jar 与前端 dist 后启动，需先 stop
.\start.ps1 -Dev                           # 管理台开发服务器 5174
.\start.ps1 -BackendOnly                   # 只启动后端；-FrontendOnly 只启动管理台
.\stop.ps1                                 # 只停止本仓库进程，不删 H2 数据

# 手动启动后端（必须提供高熵 AICENTER_FIELD_KEY，或复用启动脚本生成的密钥文件）
cd backend
$env:AICENTER_FIELD_KEY = (Get-Content "$env:LOCALAPPDATA\flyfish-aicenter\field.key" -Raw -Encoding UTF8).Trim()
mvn -B -ntp spring-boot:run
# 或打包后运行
mvn -B -ntp -DskipTests package
java -jar target\flyfish-aicenter-backend-0.1.0-SNAPSHOT.jar

# 管理台
cd frontend
pnpm install
pnpm dev                                   # 5174，/api 代理至 127.0.0.1:8002
pnpm build                                 # vue-tsc --noEmit && vite build，产物 dist
pnpm preview                               # 4174，/api 代理至 127.0.0.1:8002
```

验证命令（在对应目录执行）：

```powershell
# backend/
mvn -B -ntp clean test
# 仓库根目录
node tools/schema/generate.mjs --check
# frontend/
pnpm run build
pnpm run smoke                             # 需后端与 preview 已启动
```

- 默认仅监听本机回环：后端 `127.0.0.1:8002`、管理台 preview `127.0.0.1:4174`、dev `127.0.0.1:5174`。跨机器访问必须按 [HTTPS 部署](docs/HTTPS部署.md) 由 TLS 反向代理接入。
- 字段密钥：未设置 `AICENTER_FIELD_KEY` 时，`start.ps1` 首次空库启动生成 32 字节随机密钥并写入 `%LOCALAPPDATA%\flyfish-aicenter\field.key`（`-KeyDir` 或 `AICENTER_KEY_DIR` 可改目录），用 `icacls` 收紧为仅当前账号可读并复用；收紧失败会告警，部署须复核 ACL。已有数据库但密钥缺失、为空、不足 32 字符或为已公开旧开发默认值时拒绝启动；自定义 `AICENTER_DB_URL` 须显式提供密钥。密钥文件单独备份，丢失后旧密文只能重新录入 API 密钥。
- 数据库：H2 本机文件库，默认相对后端工作目录 `./data/aicenter`。`schema.sql` 由表设计源生成，`create table if not exists` 不会给旧表加列或改列；AICenter 当前默认做法是停止服务后删除 `backend\data` 重建开发库。

## 环境变量

| 环境变量 | 缺省值 | 说明 |
|---|---|---|
| `SERVER_PORT` | `8002` | 后端端口 |
| `SERVER_ADDRESS` | `127.0.0.1` | 后端监听地址；只允许回环或由 TLS 反向代理接入 |
| `AICENTER_DB_URL` | `jdbc:h2:file:./data/aicenter;AUTO_SERVER=TRUE` | H2 连接串，相对后端工作目录 |
| `AICENTER_ADMIN_USERNAME` | `admin` | 首次空库创建的超级管理员用户名；已有账号后不覆盖 |
| `AICENTER_ADMIN_PASSWORD` | `admin123` | 初始超级管理员密码；部署首次启动前必须覆盖 |
| `AICENTER_TOKEN_TTL_HOURS` | `12` | 登录令牌有效期 |
| `AICENTER_DECISION_TIMEOUT_MS` | `50000` | 决策调用模型专用超时，须小于 flyfish_ttg_platform 请求超时（默认 60 秒） |
| `AICENTER_RULE_QA_TIMEOUT_MS` | `30000` | 规则问答调用模型专用超时，须小于 flyfish_ttg_platform 规则问答超时（默认 35 秒） |
| `AICENTER_FIELD_KEY` | 无缺省值 | API 密钥落库加密口令；至少 32 字符高熵值，旧公开开发默认值被拒绝 |
| `AICENTER_KEY_DIR` | `%LOCALAPPDATA%\flyfish-aicenter` | `start.ps1` 保管 `field.key` 的目录，也可用 `-KeyDir` |

## 接口摘要

统一响应 `{code, message, data}`，成功 `code=0`；除健康检查与登录外均需 `Authorization: Bearer <token>`。完整字段与业务码见 [接口契约](docs/接口契约.md)。

| 范围 | 接口 |
|---|---|
| 认证 | `POST /api/auth/login`、`GET /api/auth/me`、`POST /api/auth/change-password`、`POST /api/auth/logout` |
| API 令牌 | `GET/POST /api/auth/tokens`、`DELETE /api/auth/tokens/{tokenId}` |
| 用户与额度（超级管理员） | `GET/POST /api/admin/users`、`PUT /api/admin/users/{userId}/quota` |
| 仪表盘/模型服务（超级管理员） | `GET /api/dashboard/overview`；`/api/providers` CRUD 与 `POST /api/providers/{id}/test` |
| 世界观与人格 | `GET /api/worldviews`、`GET /api/worldviews/{id}`、`GET /api/personas`、`GET /api/personas/{id}`；写入口返回 `40300`；flyfish_ttg_platform 推送用 `POST /api/integration/worldviews/sync`、`POST /api/integration/personas/sync` |
| 调用日志（超级管理员） | `GET /api/call-logs?page=&size=&success=&scene=&userId=` |
| 模型接口 | `POST /v2/decisions`（[协议 v2.0](docs/AI中心协议.md)）、`POST /v2/rule-qa`（[协议 v1.0](docs/规则问答协议.md)） |
| 健康检查 | `GET /api/health`（匿名） |

## 验证摘要

2026-12-28 清理与文档整理后复跑读数：

| 检查 | 结果 | 证据 |
|---|---|---|
| 后端测试（隔离 H2、真实 HTTP/安全过滤器链、本机模型上游桩） | `Tests run: 38, Failures: 0, Errors: 0, Skipped: 0`、`BUILD SUCCESS`（`AiCenterApiTest` 5、`AiDecisionApiTest` 12、`AiRuleQaApiTest` 13、提示词/加密 8） | 本次整理后复跑 |
| 表结构漂移检查 | 退出码 0，ctdutil 2.2.0 生成 7 张表 / 70 个字段 | `node tools/schema/generate.mjs --check` |
| 前端类型检查与构建 | 退出码 0，产物 `frontend/dist`，仅单块 JS 超过 500 kB 的体积提示 | 本次整理后复跑 |

历史交付的三端 HTTP 联调与 flyfish_ttg_platform 规则书真浏览器冒烟分别为 17/17、9/9；本次整理未重跑浏览器与真实模型联调。模型自动化使用本机 OpenAI 兼容上游桩，部署环境须验收真实模型服务与 HTTPS 反向代理。

## 文档索引

- [接口契约](docs/接口契约.md)：管理端接口、`/v2` 接口落点、业务码、日志与额度口径
- [AI 中心决策协议 v2.0](docs/AI中心协议.md)：决策请求/响应、八个工具、固定提示词模板
- [规则问答协议 v1.0](docs/规则问答协议.md)：规则问答请求/响应、提示词、降级与 flyfish_ttg_platform 检索约定
- [HTTPS 与网络暴露边界](docs/HTTPS部署.md)：回环边界、Caddy/Nginx 反向代理示例
- [表设计总览](docs/表设计总览.md)：表、字段明细与设计口径
- [表结构生成说明](tools/schema/README.md)：设计源、生成器与校验命令

## 许可协议

本项目采用 [MIT + No Capture License (MITNC-1.1)](LICENSE)，SPDX 标识符为 `LicenseRef-MITNC-1.1`。

MITNC-1.1 是源码可用（source-available）许可证，不是 OSI 开源许可证。非排除方的商业使用、修改与再分发按许可证条款允许；排除方及排除用途受第 2 条限制。完整条款以根目录 [LICENSE](LICENSE) 为准。
