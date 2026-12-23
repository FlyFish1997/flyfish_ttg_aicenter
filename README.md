# flyfish_ttg_aicenter · AI 中心

flyfish 的独立 AI 中心服务。当前交付：管理台（登录、模型服务、人格与世界观只读查阅、API 鉴权令牌、调用日志）、模型连通性测试、按决策协议 v2.0 实现的 `POST /v2/decisions`（战役回合内 AI 托管 NPC 的行动决策），以及按规则问答协议 v1.0 实现的 `POST /v2/rule-qa`（规则书语义问答；规则书、切片与检索由 PRD 负责）。

> **协议真源（2026-12-19 用户拍板）**：AI 中心相关协议与接口契约以本项目为唯一真源，见 [docs/AI中心协议.md](docs/AI中心协议.md) 与 [docs/接口契约.md](docs/接口契约.md)。`flyfish_prd` 只引用真源，不得单方冻结或改写协议。旧 v1.0 稿在 prd 仓仅为历史归档，不是新开发依据。

## 技术栈

| 层 | 选型 |
|---|---|
| 后端 | Java 26 · Spring Boot 4.1.1 · Spring Web · Spring Security · Spring Data JPA · Validation · H2 文件模式 |
| 前端 | Vue 3.5 · Vue Router 5 · Element Plus 2.14 · TypeScript 5.9 · Vite 8 |
| 模型调用 | JDK `HttpClient` 直连 OpenAI 兼容 `/chat/completions`，未引入 Spring AI / LangChain 依赖 |
| 测试 | JUnit 5 + 真实 HTTP（随机端口）；Playwright Core + 本机 Chrome 无头冒烟 |

**选型口径**：Java 单体起步，H2 与后端同进程。模型调用收敛在 `OpenAiCompatibleClient`，后续可以换实现或在接口后接 Python 侧车；账户、配置、人格、日志与审计始终由 Java 管理。

## 当前能力

- **登录与会话**：管理员账号首次启动自动创建；密码 BCrypt；登录令牌为 32 字节随机数，库中只存 SHA-256 摘要；注销即失效。
- **仪表盘**：累计 / 今日调用、成功率、启用的模型服务与人格数量、最近 8 条调用、运行环境版本。
- **模型服务**：增删改查、搜索、启停、连通性测试、标记「决策默认模型」与「规则问答默认模型」。两个默认标记相互独立、互不清除；同一时刻各至多一条已启用的服务可被标记；标记新服务会清除同类旧标记，停用原默认服务会清除对应标记，停用状态显式设 `true` 返回 `40000`。API 密钥 AES-256-GCM 加密后存入 H2；接口与页面只返回“已配置 / 未设置”，不回显明文、末四位或任何片段。输入框始终为密码类型，没有显示明文的切换按钮；保存成功或关闭弹窗即清空内存中的密钥输入。编辑时密钥留空表示保留原值。
- **连通性测试**：向 `{baseUrl}/chat/completions` 发送最小非流式对话；成功或失败都写调用日志；上游失败不会让测试接口返回 500。
- **人格库**：仅由 PRD 推送，AI 中心只读查阅。字段为名称、身份、标签、人格介绍、启停状态；人格介绍是同步以及后续送 AI 模型时使用的人格文本内容，不再有独立系统提示词。
- **调用日志**：分页、按成功 / 失败筛选、按场景（连通性测试 / 决策调用 / 规则问答调用）筛选；记录服务名与模型名快照、归属用户、Token 用量，删除模型服务后日志仍保留。连通性测试记回复摘要；决策调用只记元数据（请求 ID、战役 ID、人格 ID、工具名）、耗时、结果与错误摘要；规则问答调用只记请求 ID、服务/模型快照、归属用户、耗时、上游 HTTP 状态、结果、Token 用量与错误摘要，不落问题原文、切片、完整提示词、模型原文或回答。所有日志不含 API 密钥、令牌或请求头。
- **决策接口（协议 v2.0）**：`POST /v2/decisions`，Bearer 鉴权（管理员登录令牌或 `aic_` API 令牌）。按 `npc.personaId` 读取人格与所属世界观，按冻结模板渲染提示词，把 PRD 给出的 `tools` 原样交给决策默认模型并解析第一个工具调用。超时由独立配置 `app.decision.timeout-ms` 控制，默认 50 秒；模型失败返回 `50200`，超时返回 `50400`。协议真源见 [docs/AI中心协议.md](docs/AI中心协议.md)。
- **规则问答接口（协议 v1.0）**：`POST /v2/rule-qa`，Bearer 鉴权（管理员登录令牌或 `aic_` API 令牌）。只使用 `ruleQaDefault=1` 且已启用的 OpenAI 兼容服务；按协议把规则书、候选片段与问题渲染进提示词，发送纯文本对话（不发送 `tools`），要求仅依据片段输出单个 JSON 对象并校验引用/候选章节。输出解析允许一层 Markdown 代码围栏，`answerable=false` 时固定空回答/空引用并按请求章节首次出现顺序补齐候选。专用超时 `app.rule-qa.timeout-ms` 默认 30 秒；无默认模型或密钥无法解密返回 `50300`，输出/上游/模型失败返回 `50200`，超时返回 `50400`，额度用尽返回 `42900`。日志 `scene=RULE_QA` 只记元数据与结果。协议真源见 [docs/规则问答协议.md](docs/规则问答协议.md)。
- **世界观库（v0.2）**：世界观与人格全部由 PRD 推送，AI 中心只读，不提供新增 / 编辑 / 删除 / 启停（对应写接口统一 40300 拒绝）。世界观下可挂多个人格；人格必须挂靠一个世界观。PRD 通过 `POST /api/integration/worldviews/sync` 用个人鉴权令牌推送，按 `管理员用户id/店家id` 维度归档；普通用户只能查阅归属自己的世界观及名下人格。
- **用户与鉴权令牌（v0.2）**：超级管理员新增用户（登录名与初始密码均为用户ID，角色 USER）；用户可自行修改密码（改密后登录会话失效）并生成多条 API 鉴权令牌（`aic_` 前缀，库中只存 SHA-256 摘要，明文只显示一次，可吊销）。普通用户不能访问模型服务、人格管理、调用日志、仪表盘、用户管理。

**本批不做**：记忆存储、世界观手工管理（仅 PRD 推送只读）、规则书存储/切片/检索/同步（由 PRD 负责；AI 中心不保存规则书、问题或回答）、规则问答的 Embedding/向量库/重排/流式/多轮/历史/点赞反馈、多管理员与角色权限、登录限流、模型流式输出、多模型路由与提示词模板版本管理。旧稿的 `/v1/decisions` 与相关口径已作废；决策调用只使用 `/v2/decisions`。

## 目录

```
flyfish_ttg_aicenter/
├─ backend/                         Spring Boot 后端
│  ├─ pom.xml
│  ├─ .sandbox/settings.xml         本机复用 prd 的 .m2repo（已在 .gitignore，不入库）
│  └─ src/
│     ├─ main/java/com/flyfish/aicenter/
│     │  ├─ auth/                   管理员、令牌、登录控制器与过滤器
│     │  ├─ config/                 SecurityConfig、AdminProperties、DecisionProperties、RuleQaProperties
│     │  ├─ provider/               模型服务、OpenAI 兼容客户端、连通性测试
│     │  ├─ persona/                人格库
│     │  ├─ calllog/                调用日志
│     │  ├─ decision/               /v2/decisions：请求校验、提示词渲染、决策编排
│     │  ├─ ruleqa/                 /v2/rule-qa：请求校验、提示词渲染、输出解析、规则问答编排
│     │  ├─ dashboard/              仪表盘聚合
│     │  ├─ common/                 统一响应、错误码、异常、字段加密
│     │  └─ web/                    健康检查
│     ├─ main/resources/application.yml
│     ├─ main/resources/schema.sql  由 ctdutil 生成的 H2 表结构（请勿手改）
│     └─ test/.../                  AiCenterApiTest、AiDecisionApiTest、AiRuleQaApiTest、DecisionPromptRendererTest、RuleQaPromptRendererTest、SecretCipherTest
├─ frontend/                        Vue 3 管理界面
│  ├─ src/api/                      fetch 封装与接口类型
│  ├─ src/components/               AdminLayout、SideNav、AppIcon
│  ├─ src/views/                    Login / Dashboard / Providers / Personas / CallLogs / NotFound
│  ├─ src/styles/main.css           设计令牌与全局样式
│  ├─ e2e/smoke.mjs                 真浏览器冒烟（自带模型上游桩）
│  └─ vite.config.ts                5174 开发 / 4174 预览，/api 代理到 8002
├─ tools/schema/                    H2 表结构设计源与生成器
│  ├─ designs/*.json                7 张表的设计源（字段、中文说明、长度、主键、索引、唯一索引）
│  ├─ ctdutil.lock.json             锚定 ctdutil 2.2.0 入口（可用 CTDUTIL_HOME 覆盖）
│  ├─ generate.mjs                  生成 schema.sql 与表设计总览自动段；--check 检查漂移
│  └─ README.md                     新增 / 修改表的步骤与约束
├─ docs/
│  ├─ AI中心协议.md                 协议治理与版本状态（唯一真源）
│  ├─ 规则问答协议.md               规则问答协议 v1.0（唯一真源）
│  ├─ 接口契约.md                   管理端 v0.1 接口契约
│  ├─ HTTPS部署.md                  回环边界、TLS 反向代理形态与 Caddy / Nginx 示例
│  └─ 表设计总览.md                 H2 表结构正本：ER、表清单、字段明细、人工设计决策
├─ start.ps1                        一键启动：-Build / -Dev / -BackendOnly / -FrontendOnly / -Open / 自定义端口
├─ stop.ps1                         一键停止：只停本仓库进程；-DryRun / -BackendOnly / -FrontendOnly
└─ .probe/                          冒烟截图、运行日志与 PID（.probe\run\，已在 .gitignore）
```

## 快速开始

前置：Java 26、Maven 3.9+、Node 24、pnpm。本机 Maven 离线构建可加 `-o -s .sandbox/settings.xml`；其他机器去掉这两个参数即可联网下载依赖。

### 一键启停（推荐）

在仓库根目录执行：

```powershell
.\start.ps1                 # 启动后端 8002 + 管理台预览 4174（后台运行）
.\start.ps1 -Build          # 先重建后端 jar 与前端 dist，再启动（需先 stop）
.\start.ps1 -Dev            # 管理台改用 Vite 开发服务器（5174，热更新）
.\start.ps1 -Open           # 就绪后用默认浏览器打开管理台
.\start.ps1 -BackendOnly    # 只启动后端；-FrontendOnly 只启动管理台
.\start.ps1 -BackendPort 18002 -FrontendPort 15174
.\stop.ps1                  # 停止本仓库的后端与管理台
.\stop.ps1 -DryRun          # 只列出将停止的进程
.\stop.ps1 -BackendOnly     # 只停后端；-FrontendOnly 只停管理台
```

- 日志与 PID 在 `.probe\run\`：`backend.out.log`、`backend.err.log`、`frontend.out.log`、`frontend.err.log`、`*.pid`、`state.json`。
- 已在运行的服务不会重复启动；未加 `-Build` 且产物缺失时自动构建。`-Build` 前必须先 `stop.ps1`，否则 Windows 会锁住 jar。
- 自定义后端端口时脚本会把 `SERVER_PORT` 与 `VITE_PROXY_TARGET` 一起传给子进程，管理台代理自动跟随。
- `stop.ps1` 只停止命令行属于本仓库的 Java / Node 进程，不按端口盲杀；不删除 H2 数据、构建产物与日志。
- 若 8002 / 4174 被其他程序占用，脚本会报出占用者；换端口或先释放。
- **字段密钥**：未设置 `AICENTER_FIELD_KEY` 时，`start.ps1` 在首次启动（密钥文件与数据库都不存在）生成 32 字节随机密钥，保存到 `%LOCALAPPDATA%\flyfish-aicenter\field.key`，收紧为仅当前 Windows 账号可读，之后每次启动复用同一文件。`-KeyDir <目录>` 或环境变量 `AICENTER_KEY_DIR` 可改目录。
- **缺失即拒绝**：已有 `backend\data` 数据库但密钥文件缺失、为空、少于 32 字符或仍为已作废的公开开发默认值时，`start.ps1` 与后端都拒绝启动，不会静默生成新密钥。
- 密钥文件必须单独备份，不得与 H2 备份放在一起；丢失后旧密文无法恢复，只能重新录入 API 密钥（或在确认旧数据不需要后删库重建）。

### 手动启动后端（端口 8002）

后端没有开发默认字段密钥。手动启动前必须提供高熵的 `AICENTER_FIELD_KEY`（至少 32 字符），或复用 `start.ps1` 已生成的密钥文件：

```powershell
cd backend
$env:AICENTER_FIELD_KEY = (Get-Content "$env:LOCALAPPDATA\flyfish-aicenter\field.key" -Raw -Encoding UTF8).Trim()
mvn -o -s .sandbox/settings.xml spring-boot:run
```

或者先打包再运行（同样需要先设置 `AICENTER_FIELD_KEY`）：

```powershell
cd backend
mvn -o -s .sandbox/settings.xml -DskipTests package
java -jar target\flyfish-aicenter-backend-0.1.0-SNAPSHOT.jar
```

首次启动会在 `backend/data/aicenter.mv.db` 创建 H2 文件库、7 张表和 1 个管理员账号。

### 手动启动管理台

```powershell
cd frontend
pnpm install
pnpm dev
```

打开 `http://127.0.0.1:5174`。`/api` 由 Vite 代理到 `http://127.0.0.1:8002`，浏览器同源无 CORS。可用 `VITE_PROXY_TARGET=http://127.0.0.1:18002` 指向隔离后端。

构建与预览生产产物：

```powershell
pnpm build          # vue-tsc --noEmit && vite build，产物在 frontend/dist
pnpm preview        # http://127.0.0.1:4174，同样代理 /api
```

### 默认管理员与配置

| 环境变量 | 缺省值 | 说明 |
|---|---|---|
| `SERVER_PORT` | `8002` | 后端端口 |
| `SERVER_ADDRESS` | `127.0.0.1` | 后端监听地址。默认只监听本机回环，明文 HTTP 不出本机；跨机器必须按 [docs/HTTPS部署.md](docs/HTTPS部署.md) 用 TLS 反向代理，不得直接改成 `0.0.0.0` 裸奔 |
| `AICENTER_DB_URL` | `jdbc:h2:file:./data/aicenter;AUTO_SERVER=TRUE` | H2 连接串，相对后端工作目录 |
| `AICENTER_ADMIN_USERNAME` | `admin` | 首次启动创建的管理员用户名；已有管理员后不覆盖 |
| `AICENTER_ADMIN_PASSWORD` | `admin123` | 初始密码；**部署时必须覆盖** |
| `AICENTER_TOKEN_TTL_HOURS` | `12` | 登录令牌有效期 |
| `AICENTER_DECISION_TIMEOUT_MS` | `50000` | 决策接口调用模型的专用超时（毫秒），默认 50 秒，必须小于 PRD 请求超时（默认 60 秒）。与各模型服务自身用于连通性测试的 `timeoutMs` 相互独立 |
| `AICENTER_RULE_QA_TIMEOUT_MS` | `30000` | 规则问答接口调用模型的专用超时（毫秒），默认 30 秒，必须小于 PRD 规则问答请求超时（默认 35 秒）。与决策超时及各模型服务自身用于连通性测试的 `timeoutMs` 相互独立 |
| `AICENTER_FIELD_KEY` | 无缺省值 | API 密钥落库加密口令。未设置时 `start.ps1` 使用独立密钥文件；也可显式提供至少 32 字符的高熵值覆盖。不得使用旧开发默认值；长度不足或仍为旧默认值时后端拒绝启动 |
| `AICENTER_KEY_DIR` | `%LOCALAPPDATA%\flyfish-aicenter` | `start.ps1` 保管 `field.key` 的目录；也可用 `-KeyDir` 参数。密钥文件不入仓库，不随 H2 备份 |

默认账号 `admin / admin123` 只用于本机首次启动。启动日志在检测到默认密码时会告警。跨机器部署前必须阅读 [docs/HTTPS部署.md](docs/HTTPS部署.md)；回环 HTTP 只适用于本机开发。

## 接口

完整契约见 [docs/接口契约.md](docs/接口契约.md)。统一响应 `{code, message, data}`；成功 `code=0`。除健康检查与登录外都要求 `Authorization: Bearer <token>`。

| 分组 | 接口 |
|---|---|
| 鉴权 | `POST /api/auth/login`、`GET /api/auth/me`、`POST /api/auth/logout` |
| 仪表盘 | `GET /api/dashboard/overview` |
| 模型服务 | `GET/POST /api/providers`、`GET/PUT/DELETE /api/providers/{id}`、`POST /api/providers/{id}/test` |
| 人格库 | `GET/POST /api/personas`、`GET/PUT/DELETE /api/personas/{id}` |
| 调用日志 | `GET /api/call-logs?page=&size=&success=&scene=` |
| 决策接口 | `POST /v2/decisions`（协议 v2.0，Bearer；请求与响应见 [AI中心协议.md](docs/AI中心协议.md) §5、§8） |
| 规则问答接口 | `POST /v2/rule-qa`（协议 v1.0，Bearer；请求与响应见 [规则问答协议.md](docs/规则问答协议.md) §3–§5） |
| 健康检查 | `GET /api/health`（匿名） |

## 验证

最终版本实测读数（2026-12-23，规则问答接口 v1.0 后端与管理端前端适配完成后；后端测试、schema 检查与前端构建已重跑，真浏览器冒烟保留 2026-12-20 历史基线）：

| 检查 | 命令 | 结果 |
|---|---|---|
| 表结构生成与漂移检查 | `node tools/schema/generate.mjs`；`node tools/schema/generate.mjs --check`（在仓库根目录） | ctdutil 2.2.0 生成 7 张表、70 个字段；`--check` 退出码 0（2026-12-23 重跑） |
| 后端测试 | `mvn -B -ntp -o -s .sandbox/settings.xml clean test`（在 `backend/`；本仓库实际设置文件位于 `backend/.sandbox/settings.xml`） | `Tests run: 38, Failures: 0, Errors: 0, Skipped: 0`（`AiCenterApiTest` 5 + `AiDecisionApiTest` 12 + `AiRuleQaApiTest` 13 + `DecisionPromptRendererTest` 4 + `RuleQaPromptRendererTest` 1 + `SecretCipherTest` 3），`BUILD SUCCESS`（2026-12-23 重跑） |
| 前端类型检查与构建 | `pnpm run build`（在 `frontend/`） | 2026-12-23 Lead 重跑：`vue-tsc --noEmit && vite build` 退出码 0（日志 `.probe/d187-aic-fe-build.log`）；产物 `dist/assets/index-CPiHs2CR.js` 1087.93 kB / gzip 347.99 kB，仅有单块 JS 超过 500 kB 的体积提示，不阻断构建。本批前端新增 `ruleQaDefault` 列/开关与调用日志 `RULE_QA` 场景筛选 |
| 真浏览器冒烟 | `pnpm run smoke`（在 `frontend/`，需后端与 `pnpm preview` 已启动） | 2026-12-20 历史基线，本批未重跑：`SMOKE_PASS 13 条，失败 0 条`（隔离临时 H2 库、后端 8002、preview 4174）；覆盖决策默认模型开关、调用日志场景筛选、模型服务与日志主流程。该基线不包含规则问答新增界面 |
| 启停脚本 | `.\start.ps1` 与 `.\stop.ps1` 默认、`-Build`、`-Dev` 自定义端口、`-BackendOnly` / `-FrontendOnly`；默认组合连续 3 轮启停 | 启动与停止退出码均为 0；每轮停止约 1.6 秒；端口全部释放；H2 数据保留 |
| 字段密钥生命周期 | 首次启动、重启复用、缺密钥启动、弱环境变量启动 | 首次生成 44 字符随机密钥，文件 ACL 仅当前用户；重启后文件哈希不变；已有库缺密钥时退出码 1、不生成新密钥、不监听端口；9 字符环境变量被拒绝 |
| 网络暴露边界 | 默认启动后检查监听地址 | 后端 8002 与管理台 4174 均只监听 `127.0.0.1` |

- 后端测试为真实 HTTP + 真实安全过滤器链 + 内存 H2。管理端覆盖：匿名 401、错误密码 401、令牌只存摘要、注销失效、模型服务 CRUD、密钥加密落库与脱敏、上游 200 成功与 401 失败日志、人格/世界观同步与 API 令牌。决策接口 `AiDecisionApiTest` 12 条（覆盖决策默认模型唯一性与停用清除、API 令牌调用成功、提示词与工具原样透传、未知工具名透传、日志只记元数据、纯文本/非法 JSON/非法参数/上游非 2xx/超时、人格停用或缺失、无效令牌/版本/tools 校验及用户额度统计归属等）与 `DecisionPromptRendererTest` 4 条黄金文本；模型上游用 JDK `HttpServer` 本机桩，超时用测试专用 500ms。2026-12-23 全量重跑均通过。
- 规则问答新增 `AiRuleQaApiTest` 13 条真实 HTTP 测试（`ruleQaDefault` 唯一/独立/停用清除与显式停用设 true 返回 40000；`aic_` API 令牌调用成功并校验上游提示词含规则书、问题与片段且不发送 `tools`；无依据回答返回空 `answer`/`citations` 并按请求顺序补齐候选；单层代码围栏解析；非法 JSON、`answerable=true` 引用为空/越界、候选越界返回 50200；上游非 2xx 返回 50200；真实超时返回 50400；无默认模型或密钥无法解密返回 50300 且不使用决策默认顶替；额度超限返回 42900 且不访问上游、不写日志；请求校验 40000（版本、空 chunks、非法 chunk、重复 chunkId、超长等）；无效或缺失令牌返回 40100；日志 `scene=RULE_QA` 不落问题、片段、完整提示词、模型原文、回答或密钥；`UsageService` 统计计入 RULE_QA 日志）与 `RuleQaPromptRendererTest` 1 条黄金文本。规则问答超时测试通过 `app.rule-qa.timeout-ms=500` 真实验证专用超时。
- 浏览器冒烟用本机 Chrome 无头、1440×900，连接当前构建的 jar（8002）与 `vite preview`（4174），自带模型上游桩，覆盖：未登录跳转、登录、新建模型服务、标记决策默认模型、真实连通性测试、编辑留空密钥后再次测试、调用日志及场景筛选、确认删除、世界观库与人格库只读页、仪表盘、退出登录、全程无控制台错误。截图保存在 `.probe/shots/`（不入库）。该行为 2026-12-20 历史基线，本批未重跑。
- 启停脚本、字段密钥生命周期、网络暴露边界三行是骨架基线实测读数，本轮未重跑；真浏览器冒烟为 2026-12-20 历史基线，本批未重跑。前端类型检查与构建已由 Lead 在最终版本重跑通过。
- **未验证**：真实第三方或本地大模型在规则问答与决策场景下的生成质量与延迟；aicenter 管理端新增「规则问答默认模型」开关与 `RULE_QA` 日志场景筛选的真浏览器点击路径（仅构建通过，接口由后端测试覆盖）；移动端真机触控布局、并发与长时间稳定性。H2 为单机文件库，暂无集群部署方案。

## 开发约定

- 表结构只改设计源：`tools/schema/designs/*.json` → `node tools/schema/generate.mjs` 生成 `schema.sql` 与 [表设计总览.md](docs/表设计总览.md) 自动段。不得手改生成的 `schema.sql`；改表步骤见 [tools/schema/README.md](tools/schema/README.md)。改结构后先 `.\stop.ps1`，删除 `backend\data` 再启动；`create table if not exists` 不会迁移旧表。
- `ctdtutil` 的 H2 类型不含 boolean。`enabled`、`decision_default`、`rule_qa_default`、`success` 列用 `整型` `1` / `0`，实体字段为 `int`，对外 JSON 仍为布尔值；实体列必须与 `Hibernate ddl-auto=validate` 对齐。
- 新模型调用统一走 `provider` 包的客户端与服务层，不在控制器里直接发 HTTP；密钥只允许在调用瞬间解密，不得写日志。
- 接口或协议语义变化先改 `docs/`，再改代码与前端类型。AI 中心对外协议由本项目发布，`flyfish_prd` 只引用。
- 不在本机服务运行时执行 `mvn clean`，Windows 会锁住 `target` 下的 jar。
