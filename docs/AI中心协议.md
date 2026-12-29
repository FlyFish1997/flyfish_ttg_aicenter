# AI 中心协议（唯一真源）

> **真源归属**：AI 中心协议以本仓库为唯一真源，其他项目只引用，不得单方改写。
> **当前冻结版本**：AI 中心决策协议 v2.0，冻结日期 2026-12-20，自冻结日起生效；完整正文见下文。规则问答采用独立的 [规则问答协议 v1.0](规则问答协议.md)（2026-12-23 冻结），不属于本协议。
> **实现**：`POST /v2/decisions` 已按本协议实现，接口落点与运行参数见 [接口契约.md](接口契约.md) §8。

## 1. 定位与范围

- 本协议覆盖：战役回合内，flyfish_ttg_platform 替一名由 AI 托管的 NPC 向 AICenter 请求一步行动决策。
- flyfish_ttg_platform 是客户端，AICenter 是服务端。一次请求 = 一次同步非流式 HTTP 往返 = 一个动作决策；AICenter 不回调、不推送、不批量。
- flyfish_ttg_platform 是战役事实与规则裁判；AICenter 不持有战役状态、不写 flyfish_ttg_platform 数据，负责人格与世界观存储、提示词组装、模型调用与工具调用解析。
- 工具定义与合法取值由 flyfish_ttg_platform 每次请求附带；AICenter 原样转交，不判断动作是否合法。
- 决策使用管理员标记的「决策默认模型」，仅已启用的 OpenAI 兼容服务可被标记，所用模型须支持工具调用。

## 2. 术语

| 词 | 含义 |
|---|---|
| AI 托管 | 战役级开启托管并逐个指定 NPC，且当前回合轮到该 NPC、人格有效，才发起决策。 |
| 一步 | 该 NPC 本回合内的一个行动位置；每成功执行一个动作，步数加一。 |
| 同一尝试 | 同一步内模型给出不合法动作后，flyfish_ttg_platform 携带拒绝原因重发的请求；同一步最多尝试 3 次。 |
| 反馈 `feedback` | 仅非法动作重试请求携带，说明上一次动作为何无法执行。 |
| 合法动作域 | flyfish_ttg_platform 按当前状态算出的本次可用工具集合与参数取值范围。 |

## 3. 传输、鉴权与时间参数

| 项 | 约定 |
|---|---|
| 方法与路径 | `POST {baseUrl}/v2/decisions` |
| 请求头 | `Content-Type: application/json`、`Authorization: Bearer <AI 中心鉴权令牌>` |
| 鉴权 | AICenter 签发的管理员登录令牌与 `aic_` 前缀 API 鉴权令牌均可；不引入共享密钥 |
| 请求体编码 | UTF-8 JSON |
| flyfish_ttg_platform 侧超时 | 默认 **60 秒**（可配）；超时即本次请求失败，按 §9 降级 |
| AICenter 侧模型超时 | `app.decision.timeout-ms`（`AICENTER_DECISION_TIMEOUT_MS`），默认 **50 秒**，必须小于 flyfish_ttg_platform 请求超时 |
| 幂等 | 每个 HTTP 请求由 flyfish_ttg_platform 生成唯一 `requestId`；同一步的非法重试是新请求、新 `requestId`，用 `feedback` 关联上一次拒绝 |
| 响应形式 | 单个 JSON 对象；成功与失败的包装见 §8 |

## 4. 一次决策的时序

1. flyfish_ttg_platform 回合引擎判定行动者、托管状态、人格有效性与战役可行动状态均满足后，计算合法动作域并组装请求。
2. AICenter 先校验请求格式并执行归属用户的调用额度检查（用尽 `429/42900`），再按 `npc.personaId` 读取人格与所属世界观；人格不存在、已停用或世界观缺失直接返回 `404/40400`。
3. AICenter 按 §7 渲染单条 `user` 提示词，把请求 `tools` 原样交给决策默认模型，取第一个工具调用；无可用默认模型或模型调用失败按 §8 返回错误。
4. AICenter 返回工具名与 JSON 对象参数；不校验工具是否在本次清单内、参数是否符合规则，该判定由 flyfish_ttg_platform 完成。
5. flyfish_ttg_platform 校验合法后交行动引擎执行；不合法或被规则拒绝则状态不变，以新 `requestId` 和 `feedback` 重试，同一步最多 3 次（含首次）。
6. 动作执行成功且非 `end_turn` 时，`stepNo + 1` 并以刷新后的状态再次请求；收到并执行合法 `end_turn` 则结束该 NPC 回合。
7. 同一 NPC 同一回合连续成功执行 20 个非 `end_turn` 动作后仍未结束则降级；非法重试用尽、请求失败或响应非法时同样按 §9 降级。

## 5. 请求体

顶层字段：

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `protocolVersion` | string | 是 | 固定 `"2.0"` |
| `requestId` | string | 是 | 单次 HTTP 请求唯一标识，flyfish_ttg_platform 生成，最长 64 |
| `campaignId` | string | 是 | flyfish_ttg_platform 战役 ID |
| `roundNo` | int | 是 | 当前战役回合数，从 1 起 |
| `stepNo` | int | 是 | 本回合该 NPC 第几步，从 1 起；等于本回合已成功执行行动数 + 1，非法重试沿用 |
| `npc` | object | 是 | 见 §5.1 |
| `state` | object | 是 | 角色当前状态，见 §5.2 |
| `history` | object | 是 | 近 5 个回合的记录，见 §5.3 |
| `tools` | array | 是 | 本次可用工具的完整定义，至少含 `end_turn`，格式见 §6 |
| `feedback` | object \| null | 否 | 仅非法动作重试时携带，见 §5.4 |

### 5.1 `npc`

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `campaignCharacterId` | string | 是 | flyfish_ttg_platform 战役角色 ID，执行动作时的行动者 |
| `characterId` | string | 是 | flyfish_ttg_platform 角色卡 ID |
| `characterName` | string | 是 | 角色名称 |
| `personaId` | string | 是 | AICenter 人格 ID（flyfish_ttg_platform `T_PERSONA.ai_center_persona_id`），用于读取人格与所属世界观 |

### 5.2 `state`

数值字段空值按 flyfish_ttg_platform 既有口径一律按 `0` 发送。

| 字段 | 类型 | 说明 |
|---|---|---|
| `name` | string | 角色名称 |
| `level` | int | 等级 |
| `profession` / `professionLevel` | string \| null / int \| null | 职业名称 / 职业等级 |
| `healthPoint` / `maxHealthPoint` | int | 当前生命值 / 生命值上限 |
| `spiritPoint` / `maxSpiritPoint` | int | 当前精神值 / 精神值上限 |
| `staminaPoint` / `professionPoint` / `mindPoint` | int | 体力点 / 职业点 / 心灵点 |
| `attributes` | object | `strength` 力量、`constitution` 体质、`spirit` 精神属性（区别于 `spiritPoint`）、`agility` 敏捷、`charm` 魅力，均为 int |
| `attacked` / `dialogued` / `explored` | boolean | 本回合是否已执行武器攻击 / 对话 / 探索 |
| `equipment` | array | 已装备物品，见下 |
| `items` | array | 背包持有物品（不含已装备），每项 `characterItemId` string、`name` string、`quantity` int、`description` string\|null |
| `skills` | array | 技能，每项 `skillId` string、`name` string、`type`（`ACTIVE`/`PASSIVE`）、`typeName` 中文类型名、`description` string\|null |
| `talents` | array | 天赋，每项 `name` string、`description` string\|null；不发送天赋类型 |
| `buffs` | array | 增减益，每项 `name` string、`category`（`BUFF`/`DEBUFF`）、`categoryName` 中文类型名、`remainingRounds` int、`description` string\|null |
| `visionCells` | array | 角色当前地图当前时刻可见格：`row` int、`col` int、`terrainCode` string\|null、`passable` boolean；按行、列升序，复用 flyfish_ttg_platform 棋盘当前视野 |
| `visibleCharacters` | array | 当前可见且属于本战役的其他角色：`campaignCharacterId` string、`name` string、`kind`（如 `PLAYER`/`NPC`）、`row` int、`col` int |

`equipment[]` 每项：`characterItemId`（角色持有行 ID，武器攻击选用时使用）、`equipSlot`（`LEFT_HAND`/`RIGHT_HAND`/`HEAD`/`BODY`/`LEG`/`BACKPACK`）、`equipSlotName`（槽位中文名）、`itemType`（如 `WEAPON`/`ARMOR`/`BACKPACK`）、`itemTypeName`、`name`、`description`（string|null）。

### 5.3 `history`

| 字段 | 类型 | 说明 |
|---|---|---|
| `actions` | object[] | 近 5 回合该角色参与的行动：`roundNo` int、`text` string；按回合升序、同回合按发生顺序 |
| `dialogues` | object[] | 近 5 回合该角色参与的对话：`roundNo` int、`text` string；排序同上 |

- 范围为包含当前回合的最近 5 个回合；当前回合数不足 5 时取全部已有回合。
- 行动含该角色自己发起及被波及的行动（`AFFECTED`）；不含既未发起也未受波及的行动。对话含该角色说的、对其说的及旁听到的。
- `text` 由 flyfish_ttg_platform 渲染为一行中文：行动须含发起者、动作、对象与结果；对话须含说话者、对象与内容。规则语义只在 flyfish_ttg_platform，AICenter 只按顺序拼入模板。

### 5.4 `feedback`

非法动作重试时携带；首次请求为 `null` 或不传。字段：`rejectedTool` string 必填（上一次被拒工具名）、`reason` string 必填（flyfish_ttg_platform 生成的中文原因，最长 500 字，可含规则错误信息）。

## 6. 工具 `tools`

### 6.1 格式与职责

- `tools` 为 OpenAI Chat Completions 的 `tools` 数组：每项 `{ "type": "function", "function": { "name", "description", "parameters" } }`，`parameters` 为 JSON Schema 对象。
- flyfish_ttg_platform 每次按当前状态重新生成，仅包含本次可用工具；合法取值写进参数的 `enum`、范围或 `description`。
- AICenter 把 `tools` 交给模型，不增删工具、不改写参数定义；需要适配模型服务时在内部转换，返回 flyfish_ttg_platform 的仍是原始工具名与参数对象。
- AICenter 只检查模型返回了工具调用：工具名非空字符串，参数可解析为 JSON 对象。工具名是否在清单内、参数是否合法由 flyfish_ttg_platform 判定。
- 模型没有返回工具调用（纯文本、空响应、参数不是 JSON 对象）时按模型调用失败返回 `502/50200`（§8）。

### 6.2 八个工具

带 `?` 的字段可省略。

| 工具名 | 含义 | 参数基线 | flyfish_ttg_platform 动作映射 |
|---|---|---|---|
| `move` | 移动 | `toRowNo` int 必填、`toColNo` int 必填 | `MOVE`；不传 `pathCells`，引擎按最短路径计算 |
| `attack` | 武器攻击（空手也算） | `targetCampaignCharacterId` string 必填、`characterItemId?` string（已装备武器，省略=空手） | `WEAPON_DAMAGE` |
| `use_item` | 使用物品 | `characterItemId` string 必填、`targetCampaignCharacterId?` string（省略=自己）、`releaseRowNo?` int、`releaseColNo?` int（与行号成对） | `ITEM_USE` |
| `use_skill` | 使用技能 | `skillId` string 必填、`targetCampaignCharacterId?` string（按技能规则可省略）、`releaseRowNo?`/`releaseColNo?` int 成对（范围技能释放点）、`costItems?` 数组（每项 `{skillCostId, characterItemId}`） | `SKILL_CAST` 或 `SKILL_DAMAGE`，由 flyfish_ttg_platform 按技能定义选择；`costItems` 仅在技能有物品消耗且候选多于一件时由 flyfish_ttg_platform 在 schema 中要求 |
| `dialogue` | 对话 | `sayText` string 必填（trim 后 1..100 字）、`targetCampaignCharacterId?` string（不给=自言自语） | `SAY` |
| `explore` | 探索 | 无参数 `{}` | `EXPLORE` |
| `give_item` | 赠予物品 | `characterItemId` string 必填、`targetCampaignCharacterId` string 必填、`quantity` int 必填（1 ≤ quantity ≤ 源行数量；不可堆叠恒为 1） | `GIVE_ITEM` |
| `end_turn` | 结束回合 | 无参数 `{}` | `END_TURN` |

### 6.3 工具可用性

- flyfish_ttg_platform 按规则算出本次可用集合；不满足规则的工具不得出现在 `tools`。
- `attacked=true` 不提供 `attack`；`dialogued=true` 不提供 `dialogue`；`explored=true` 不提供 `explore`；`give_item` 每回合一次，用过不再提供。
- 其余按规则裁剪，例如生命值为 0 只能 `end_turn`，无可用目标/物品/技能/赠予对象时不提供对应工具；`end_turn` 始终提供。
- flyfish_ttg_platform 执行前仍完整校验；工具清单只是给模型的约束，不是免校验凭证。

## 7. 提示词模板与渲染

### 7.1 固定模板

AICenter 按以下模板渲染并作为单条 `user` 消息发送；`tools` 通过模型接口的工具参数单独传递：

```text
你的名字是【角色名称】，所处的世界是：【世界观】，你是这样一个人：【人格介绍】。在最近你经历了这样一些事情：【顺序的近5个回合的行动记录】。你和这些人发生过对话：【顺序的近5个回合的对话记录】。当前所处回合是：【当前回合数】。你当前的状态是：【角色状态】。你身上的装备有：【装备】。你拥有这些物品：【持有物品】。你拥有这些技能：【技能】。你有这些天赋：【天赋】。你身上存在一些增减益：【增减益】。在你的视野里能看到：【视野地图格】、【视野内角色】。你能够做的操作有：【本次可用操作】。如你没有想做的事情，应选择结束回合。
```

### 7.2 占位符取值

| 占位符 | 取值 |
|---|---|
| 角色名称 | `state.name` |
| 世界观 | AICenter 保存的该人格所属世界观名称与正文；名称一行，正文非空时换行接正文；两者都空写「无」 |
| 人格介绍 | `persona.description`，空写「无」 |
| 顺序的近5个回合的行动记录 | `history.actions[].text` 按数组顺序换行连接，空写「无」 |
| 顺序的近5个回合的对话记录 | `history.dialogues[].text` 按数组顺序换行连接，空写「无」 |
| 当前回合数 | `roundNo` |
| 角色状态 | 按固定顺序渲染：`等级{level}，职业{profession，空写「无」}，职业等级{professionLevel，空写「无」}；生命值{healthPoint}/{maxHealthPoint}，精神值{spiritPoint}/{maxSpiritPoint}，体力点{staminaPoint}，职业点{professionPoint}，心灵点{mindPoint}；力量{attributes.strength}，体质{attributes.constitution}，精神{attributes.spirit}，敏捷{attributes.agility}，魅力{attributes.charm}；本回合已攻击：{是/否}，已对话：{是/否}，已探索：{是/否}。` |
| 装备 | `state.equipment` 每项「槽位名·物品类型名：名称（简介）」，以「；」连接；简介为空只写「槽位名·物品类型名：名称」；空写「无」 |
| 持有物品 | `state.items` 每项「名称×数量：简介」，以「；」连接；空写「无」 |
| 技能 | `state.skills` 每项「名称（类型名）：简介」，以「；」连接；空写「无」 |
| 天赋 | `state.talents` 每项「名称：简介」，以「；」连接；空写「无」 |
| 增减益 | `state.buffs` 每项「名称（类型名，剩余 N 回合）：简介」，以「；」连接；空写「无」 |
| 视野地图格 | `state.visionCells` 每项「(行,列) 地形码，可通行/不可通行」，以「；」连接；空写「无」 |
| 视野内角色 | `state.visibleCharacters` 每项「名称（类别）位于 (行,列)」，以「；」连接；空写「无」 |
| 本次可用操作 | 按固定顺序取 `tools` 中出现的工具中文名，以「、」连接：移动、攻击、使用物品、使用技能、对话、探索、赠予物品、结束回合 |

### 7.3 反馈追加段

仅当 `feedback` 非空时，在模板正文之后另起一段追加：

```text
你刚才选择的操作（【被拒工具中文名】）无法执行，原因是：【reason】。请重新选择一项你能够做的操作，并只通过工具调用回答。
```

被拒工具中文名按 §7.2 对照取；`rejectedTool` 不在八个工具名内时直接写原值。`feedback` 为空时不追加。

### 7.4 字段与模板对应

`state` 全部字段进入提示词：数值与三个布尔标志走【角色状态】，装备走【装备】，物品、技能、天赋、增减益、视野走各自占位符。`npc` 的 ID 字段、`requestId`、`campaignId`、`stepNo`、`feedback` 原始结构不直接渲染；`feedback` 只按 §7.3 追加可读文本。

## 8. 响应体与错误码

成功为 HTTP 200，统一包装：

```json
{"code":0,"message":"OK","data":{"protocolVersion":"2.0","requestId":"9f1c0a7d2b8e4c6aa3f5d1e0b7c24918","toolName":"move","arguments":{"toRowNo":5,"toColNo":7}}}
```

`data.protocolVersion` 固定 `"2.0"`；`data.requestId` 与请求一致；`data.toolName` 为模型返回工具名原样；`data.arguments` 为解析后的 JSON 对象。

失败为非 2xx，响应体 `{"code":<业务码>,"message":"<中文原因>","data":null}`：

| 业务码 | HTTP | 含义 |
|---|---|---|
| `40000` | 400 | 请求格式不合法：缺必填字段、版本不支持、`tools` 为空或工具结构不合法 |
| `40100` | 401 | 令牌缺失、无效或过期 |
| `40400` | 404 | 人格不存在、已停用，或所属世界观缺失 |
| `42900` | 429 | 归属用户累计调用次数或 Token 额度用尽；不访问模型、不写日志 |
| `50200` | 502 | 无可用决策默认模型、密钥无法解密、上游非 2xx/调用失败，或模型没有返回可解析的工具调用 |
| `50400` | 504 | AICenter 调用模型超时 |
| `50000` | 500 | AICenter 内部错误 |

flyfish_ttg_platform 对失败响应按 §9 统一降级。

## 9. flyfish_ttg_platform 侧处理规则

1. **发起条件**：当前行动者为 NPC；战役 AI 托管开启；该角色被指定托管；人格有效（flyfish_ttg_platform 本地人格存在、启用、已同步且有 `aiCenterPersonaId`，所属世界观已同步）；战役处于允许行动状态。
2. **人格有效性**：以 flyfish_ttg_platform 校验为准；AICenter 返回 404 也按请求失败降级。
3. **校验与执行**：flyfish_ttg_platform 校验工具名在本次 `tools` 内且参数符合 schema 与规则，通过后交 flyfish_ttg_platform 行动引擎执行；引擎拒绝视为非法动作。
4. **非法动作重试**：状态与 `stepNo` 不变，新请求携带 `feedback`；同一步最多 3 次（含首次），第 3 次仍不合法则降级。
5. **继续请求**：动作执行成功且非 `end_turn` 时 `stepNo + 1`，携刷新后的状态再次请求。
6. **动作上限**：同一 NPC 同一回合连续成功执行 20 个非 `end_turn` 动作后仍未结束则不再发起并降级；`end_turn` 正常结束回合。
7. **降级**：请求超时、通信失败、非 2xx、响应不符合 §8、模型失败、非法重试用尽或超出动作上限时：主持人接管该 NPC 本回合余下行动；**暂停该角色的 AI 托管**（清除该角色本次战役的托管指定，店家重新指定后恢复，不影响其他角色）；记录失败原因与最后一次 `requestId`；迟到响应一律丢弃、不得执行。
8. **结束回合**：合法 `end_turn` 执行后，该 NPC 回合结束；下一位行动者由 flyfish_ttg_platform 回合引擎决定，若也被托管则发起新决策。
9. **主持人手动介入**：AI 循环进行中主持人手动操作该角色时，flyfish_ttg_platform 立即取消本次循环并清除该角色本次战役的 `ai_hosted` 指定，店家重新指定后恢复。
10. **取消托管或暂停战役**：flyfish_ttg_platform 立即停止后续请求；已发出的在途请求，其迟到响应一律丢弃。

## 10. 安全与信任边界

- `history` 中的玩家对话属于不可信输入；模型只能从本次 `tools` 返回一个工具调用，合法性完全由 flyfish_ttg_platform 判定。
- flyfish_ttg_platform 只发送该 NPC 当前可感知的信息与近 5 回合参与记录，不发送其他角色隐藏数值、主持人备注与未揭示信息。
- AICenter 不向模型暴露模型服务密钥、鉴权令牌或 flyfish_ttg_platform 内部信息；任何一方不得让模型直接写库或直连 flyfish_ttg_platform 数据，所有动作经 flyfish_ttg_platform 执行。
- AICenter 调用日志不包含 API 密钥、`Authorization` 头、鉴权令牌、完整提示词、工具参数或正常模型原文。`DECISION` 日志记录 `requestId`、战役 ID、人格 ID、工具名、服务/模型快照、归属用户、Token 用量、耗时、HTTP 状态、结果与错误摘要；上游非 2xx 的错误摘要含截断至 300 字的上游响应体，最终 `errorMessage` 最长 1000 字。
