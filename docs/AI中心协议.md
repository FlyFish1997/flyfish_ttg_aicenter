# AI 中心协议（唯一真源）

> **真源归属（2026-12-19 用户拍板）**：AI 中心协议以 `flyfish_ttg_aicenter` 为唯一真源。`flyfish_prd` 及其他项目只引用本仓库文档，不得在各自仓库单方冻结、改写或发布协议版本。旧定论「协议以 `flyfish_prd` 为准、由 prd 单方冻结」已作废。
> **当前冻结版本**：AI 中心决策协议 v2.0，冻结日期 2026-12-20，自冻结日起生效。完整正文见下文。

## 真源维护规则

- 协议在本仓库提出、讨论、冻结和发布。每个冻结版本必须写入本文件并标注版本号与日期。
- 下游项目只引用具体版本；下游的本地副本只能标为「引用副本」或「历史归档」。
- 下游发现协议与自身实现不一致时，向本仓库提出变更请求；不得自行修改协议语义。
- 本仓库的 [接口契约.md](./接口契约.md) 与本文同为真源文档：前者记录已实现接口，本文记录对外协议。

## 版本状态

| 范围 | 状态 |
|---|---|
| AI 中心决策协议 v2.0（战役回合内 AI 托管 NPC 的行动决策） | **已冻结，2026-12-20 生效**。正文见下文。 |
| 管理端骨架 v0.1（登录、模型服务、人格库、调用日志、仪表盘） | 已完成契约冻结并实现，见 [接口契约.md](./接口契约.md)。 |
| 旧 v1.0 归档稿 | 已作废。`flyfish_prd/docs/AI中心协议.md` 仅为历史归档，不是新开发依据。旧稿列出的 `MOVE`、`ATTACK`、`USE_ITEM`、`battleId`、共享密钥、默认人审等口径全部被 v2.0 取代。 |
| 业务规则书语义问答（D187） | **已冻结：规则问答协议 v1.0，2026-12-23 生效**，独立真源见 [规则问答协议.md](./规则问答协议.md)。不属于决策协议 v2.0，不改变 `/v2/decisions`。 |

> 说明：`/v1/decisions` 属旧稿路径，不实现。决策接口以 v2.0 正文规定的 `POST /v2/decisions` 为准；其实现状态由 [接口契约.md](./接口契约.md) 记录。

---

# AI 中心决策协议 v2.0（冻结版）

> **版本**：2.0（决策协议）
> **冻结日期**：2026-12-20
> **状态**：已冻结，自 2026-12-20 起生效。本文件为唯一真源，`flyfish_prd` 只引用，不得单方改写。
> **替代关系**：本版本替代 `flyfish_prd` 仓的历史归档稿 v1.0。旧稿的 `battleId`、`MOVE/ATTACK/USE_ITEM` 六类动作、人审状态机、共享密钥口径全部作废。
> **依据**：2026-12-20 双方讨论确认的口径与评审确认项（见 §12）。

## 1. 定位与范围

- 本协议只覆盖一件事：**战役回合内，prd 替一名由 AI 托管的 NPC 向 aicenter 请求一步行动决策**。
- prd 是客户端，aicenter 是服务端。一次请求 = 一次同步 HTTP 往返 = 一个动作决策。
- AI 中心不回调项目。不支持流式、推送、批量。
- prd 是唯一事实真源与规则裁判。aicenter 不持有战役状态，不直接写 prd 数据。
- aicenter 负责人格与世界观存储、提示词组装、模型调用与工具调用解析。
- 工具定义与合法取值由 prd 在每次请求里附带。aicenter 原样交给模型，不判断动作是否合法。
- aicenter 侧实现约定（不属于请求字段）：决策使用管理员在现有模型服务中标记的「决策默认模型」。只可标记已启用的 OpenAI 兼容服务，所用模型必须支持工具调用。

## 2. 术语

| 词 | 含义 |
|---|---|
| AI 托管 | 店家在战役级开启 `AI 托管` 开关，并逐个指定 NPC 由 AI 托管。三个条件同时满足才发起决策：① 回合轮到该 NPC；② 战役托管开启；③ 该角色被指定托管且人格有效。 |
| 一步 | 该 NPC 本回合内的一个行动位置。每成功执行一个动作，步数加一。 |
| 同一尝试 | 同一步内模型给出不合法动作后，prd 带着拒绝原因重发的请求。同一步最多尝试 3 次。 |
| 反馈 `feedback` | 仅非法动作重试请求携带，告诉模型上一次选择为什么无法执行。 |
| 合法动作域 | prd 按当前状态算出的本次可用工具集合与参数取值范围。 |

## 3. 传输、鉴权与时间参数

| 项 | 约定 |
|---|---|
| 方法与路径 | `POST {baseUrl}/v2/decisions` |
| 请求头 | `Content-Type: application/json`、`Authorization: Bearer <AI 中心鉴权令牌>` |
| 鉴权 | 复用 aicenter 现有的 API 鉴权令牌（`aic_` 前缀）。本协议不引入共享密钥。 |
| 请求体编码 | UTF-8 JSON |
| prd 侧超时 | 默认 **60 秒**（可配）。超时即本次请求失败，按 §9 降级。 |
| aicenter 侧模型超时 | 默认 **50 秒**（可配），必须小于 prd 请求超时。 |
| 幂等 | 每个 HTTP 请求由 prd 生成唯一的 `requestId`。同一步的重试是新请求，使用新的 `requestId`，并通过 `feedback` 关联上一次拒绝。 |
| 响应形式 | 单个 JSON 对象。成功与失败的包装见 §8。 |

## 4. 一次决策的完整时序

1. prd 回合引擎判定当前行动者是 NPC，并确认战役托管开启、该角色被指定托管、人格有效、战役处于可行动状态。
2. prd 取数并计算合法动作域，组装请求（状态、历史、工具、可选反馈）发往 aicenter。
3. aicenter 用 `npc.personaId` 读取人格与所属世界观。人格不存在、已停用或世界观缺失时直接返回错误。
4. aicenter 按 §7 的模板渲染提示词，把请求里的 `tools` 传给模型，调用 OpenAI 兼容模型。
5. 模型返回一个工具调用。aicenter 取出工具名与参数，按 §8 返回 prd。
6. prd 校验工具名、参数与规则，然后执行。
7. 不合法或被规则拒绝时，prd 保持状态不变，把原因写入 `feedback`，用同一步的新请求重发。同一步最多尝试 3 次。
8. 执行成功时，prd 生成正常的行动记录、角色事件、对话与气泡，刷新状态。
   - 动作不是结束回合且已执行动作数未达 20：`stepNo + 1`，回到第 2 步。
   - 动作是结束回合：该 NPC 回合结束。下一位行动者由 prd 回合引擎决定。
9. 请求超时、通信失败、响应非法、非法重试用尽或超过 20 个动作：转主持人接管该 NPC 本回合余下行动，并暂停该角色的 AI 托管（见 §9）。

## 5. 请求体

顶层字段：

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `protocolVersion` | string | 是 | 固定 `"2.0"`。 |
| `requestId` | string | 是 | 单次 HTTP 请求的唯一标识，由 prd 生成，最长 64。 |
| `campaignId` | string | 是 | PRD 战役 ID。 |
| `roundNo` | int | 是 | 当前战役回合数，从 1 起。 |
| `stepNo` | int | 是 | 本回合该 NPC 的第几步，从 1 起。等于「本回合该 NPC 已成功执行的行动数 + 1」。同一步的非法重试沿用同一个 `stepNo`。 |
| `npc` | object | 是 | 见 §5.1。 |
| `state` | object | 是 | 角色当前状态，见 §5.2。 |
| `history` | object | 是 | 近 5 个回合的记录，见 §5.3。 |
| `tools` | array | 是 | 本次可用工具的完整定义，至少含 `end_turn`。格式见 §6。 |
| `feedback` | object \| null | 否 | 仅非法动作重试请求携带，见 §5.4。 |

### 5.1 `npc`

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `campaignCharacterId` | string | 是 | PRD 战役角色 ID。prd 执行动作时以它作为行动者。 |
| `characterId` | string | 是 | PRD 角色卡 ID。 |
| `characterName` | string | 是 | 角色名称。 |
| `personaId` | string | 是 | aicenter 侧人格 ID，即 PRD `T_PERSONA.ai_center_persona_id`。aicenter 用它读取人格与所属世界观。 |

### 5.2 `state`

数值字段的空值按 PRD 既有口径一律按 `0` 发送。

| 字段 | 类型 | 说明 |
|---|---|---|
| `name` | string | 角色名称。 |
| `level` | int | 等级。 |
| `profession` | string \| null | 职业名称。 |
| `professionLevel` | int \| null | 职业等级。 |
| `healthPoint` / `maxHealthPoint` | int | 当前生命值 / 生命值上限。 |
| `spiritPoint` / `maxSpiritPoint` | int | 当前精神值 / 精神值上限。 |
| `staminaPoint` | int | 当前体力点。 |
| `professionPoint` | int | 职业点。 |
| `mindPoint` | int | 心灵点。 |
| `attributes.strength` | int | 力量。 |
| `attributes.constitution` | int | 体质。 |
| `attributes.spirit` | int | 精神属性。注意与 `spiritPoint`（当前精神值）区分。 |
| `attributes.agility` | int | 敏捷。 |
| `attributes.charm` | int | 魅力。 |
| `attacked` | boolean | 本回合是否已执行过武器攻击（`WEAPON_DAMAGE`）。 |
| `dialogued` | boolean | 本回合是否已执行过对话（`SAY`）。 |
| `explored` | boolean | 本回合是否已执行过探索（`EXPLORE`）。 |
| `equipment` | array | 已装备物品，见下表。 |
| `items` | array | 背包内持有的物品，不含已装备物品。 |
| `skills` | array | 角色拥有的技能。 |
| `talents` | array | 角色拥有的天赋。 |
| `buffs` | array | 角色身上生效中的增减益。 |
| `visionCells` | array | 角色在当前地图、当前时刻能看到的格。 |
| `visibleCharacters` | array | 角色当前能看到的其他角色。 |

`equipment[]`：

| 字段 | 类型 | 说明 |
|---|---|---|
| `characterItemId` | string | 该装备在角色身上的持有行 ID。攻击工具选用武器时用它。 |
| `equipSlot` | string | 装备槽码：`LEFT_HAND` / `RIGHT_HAND` / `HEAD` / `BODY` / `LEG` / `BACKPACK`。 |
| `equipSlotName` | string | 槽位中文名，如「右手」。 |
| `itemType` | string | 物品类型码，如 `WEAPON` / `ARMOR` / `BACKPACK`。 |
| `itemTypeName` | string | 物品类型中文名，如「武器」「防具」。 |
| `name` | string | 装备名称。 |
| `description` | string \| null | 装备简介。 |

`items[]`：`characterItemId`（string）、`name`（string）、`quantity`（int）、`description`（string \| null）。
`characterItemId` 是物品在角色身上的持有行 ID。使用物品与赠予物品的工具参数用它。

`skills[]`：`skillId`（string）、`name`（string）、`type`（string，`ACTIVE` / `PASSIVE`）、`typeName`（string，中文类型名）、`description`（string \| null）。

`talents[]`：`name`（string）、`description`（string \| null）。**本期不发送天赋类型**：PRD 当前没有该字段。

`buffs[]`：`name`（string）、`category`（string，`BUFF` / `DEBUFF`）、`categoryName`（string，中文类型名）、`remainingRounds`（int，剩余回合数）、`description`（string \| null）。

`visionCells[]`：`row`（int）、`col`（int）、`terrainCode`（string \| null）、`passable`（boolean）。排序按行、列升序。取数必须复用 PRD 棋盘当前可见视野，不另写半径判定。

`visibleCharacters[]`：`campaignCharacterId`（string）、`name`（string）、`kind`（string，如 `PLAYER` / `NPC`）、`row`（int）、`col`（int）。只含角色当前能看到、且属于本战役的其他角色。

### 5.3 `history`

```json
{
  "actions":   [ { "roundNo": 9, "text": "第9回合，守门人使用长剑攻击旅人：命中，造成 4 点伤害。" } ],
  "dialogues": [ { "roundNo": 9, "text": "第9回合，旅人对守门人说：“城门还开着吗？”" } ]
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `actions` | array | 近 5 个回合该角色参与的行动记录，按回合升序、同回合按发生顺序。 |
| `actions[].roundNo` | int | 该记录所属回合。 |
| `actions[].text` | string | 由 prd 渲染的一行中文。必须包含发起者、动作、对象与结果（命中、伤害、治疗、消耗、落点等）。 |
| `dialogues` | array | 近 5 个回合该角色参与的对话记录，排序同上。 |
| `dialogues[].roundNo` | int | 该记录所属回合。 |
| `dialogues[].text` | string | 由 prd 渲染的一行中文，含说话者、对象与内容。 |

统计口径（已拍板）：

- **范围**：包含当前回合在内的最近 5 个回合。当前回合数小于 5 时取已有的全部回合。
- **行动**：该角色自己发起的行动，加上该角色被波及的行动（角色事件中的 `AFFECTED`）。不包含该角色既未发起也未被波及的行动。
- **对话**：该角色说的、对该角色说的，以及该角色旁听到的（收听明细 `T_CAMPAIGN_DIALOGUE_HEARD` 中有该角色）。
- 文本由 prd 渲染。规则语义只在 prd，aicenter 只按顺序拼入模板。

### 5.4 `feedback`

非法动作重试时携带。首次请求为 `null` 或不传。

```json
{ "rejectedTool": "move", "reason": "目标格 (9,9) 超出当前可移动范围。" }
```

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `rejectedTool` | string | 是 | 上一次被拒的工具名。 |
| `reason` | string | 是 | 被拒原因，中文，最长 500 字。由 prd 生成，可以包含规则错误信息。 |

## 6. 工具 `tools`

### 6.1 格式与 aicenter 的职责

- `tools` 是 OpenAI Chat Completions 的 `tools` 数组格式：每项 `{ "type": "function", "function": { "name", "description", "parameters" } }`。
- `parameters` 是 JSON Schema 对象。prd 每次请求按当前状态重新生成：本次可用的工具才出现；合法取值写进参数的 `enum`、范围或 `description`。
- aicenter 把 `tools` 交给模型，不增删工具，不改写参数定义。模型服务需要格式适配时，aicenter 在内部转换；返回 prd 的仍是原始工具名与参数对象。
- aicenter 只检查模型确实返回了一个工具调用：工具名非空字符串，参数能解析为 JSON 对象。工具名是否在本次清单内、参数是否合法，由 prd 判定。
- 模型没有返回工具调用（纯文本、空响应、参数不是 JSON 对象）时，aicenter 按模型调用失败返回错误（§8）。

### 6.2 本期八个工具

工具名固定为下表英文名。参数名与 PRD 既有行动请求字段一致，prd 可直接映射。带 `?` 的字段可省略。

| 工具名 | 含义 | 参数基线 | PRD 动作映射 |
|---|---|---|---|
| `move` | 移动 | `toRowNo`（int，必填）、`toColNo`（int，必填） | `MOVE`，`toRowNo` / `toColNo`。不传 `pathCells`，由引擎按最短路径计算。 |
| `attack` | 攻击（武器攻击，空手也算） | `targetCampaignCharacterId`（string，必填）、`characterItemId`（string，可选，选用的已装备武器；省略 = 空手） | `WEAPON_DAMAGE`，`targetCampaignCharacterId` / `characterItemId`。 |
| `use_item` | 使用物品 | `characterItemId`（string，必填）、`targetCampaignCharacterId`（string，可选，省略 = 自己）、`releaseRowNo`（int，可选）、`releaseColNo`（int，可选，与行号成对） | `ITEM_USE`，`characterItemId` / `targetCampaignCharacterId` / `releaseRowNo` / `releaseColNo`。 |
| `use_skill` | 使用技能 | `skillId`（string，必填）、`targetCampaignCharacterId`（string，可选，按技能规则可省略）、`releaseRowNo` / `releaseColNo`（int，可选，成对，范围技能释放点）、`costItems`（数组，可选，每项 `{ "skillCostId": string, "characterItemId": string }`） | `SKILL_CAST` 或 `SKILL_DAMAGE`，由 prd 按技能定义选择。`costItems` 只在技能存在物品消耗且候选多于一件时由 prd 在 schema 中要求。 |
| `dialogue` | 对话 | `sayText`（string，必填，trim 后 1~100 字）、`targetCampaignCharacterId`（string，可选，不给 = 自言自语） | `SAY`，`sayText` / `targetCampaignCharacterId`。 |
| `explore` | 探索 | 无参数（`{}`） | `EXPLORE`。 |
| `give_item` | 赠予物品 | `characterItemId`（string，必填）、`targetCampaignCharacterId`（string，必填）、`quantity`（int，必填，1 ≤ quantity ≤ 源行数量；不可堆叠恒为 1） | `GIVE_ITEM`，`characterItemId` / `targetCampaignCharacterId` / `quantity`。 |
| `end_turn` | 结束回合 | 无参数（`{}`） | `END_TURN`。 |

### 6.3 工具的可用性

- prd 按现有规则算出可用集合。规则不满足的工具不得出现在 `tools` 里。
- 已拍板的动态裁剪：`attacked=true` 时不提供 `attack`；`dialogued=true` 时不提供 `dialogue`；`explored=true` 时不提供 `explore`。
- `give_item` 与对话、探索相同，每回合一次。用过之后不再提供。
- 其余工具按各自规则裁剪，例如：生命值为 0 的角色只能 `end_turn`；没有可移动格、没有可用物品、没有可施放技能、没有可赠予对象时不提供对应工具。
- `end_turn` 始终提供。
- prd 执行前仍完整校验一次。工具清单只是给模型的约束，不是免校验凭证。

## 7. 提示词模板与渲染

### 7.1 固定模板

aicenter 按以下模板渲染文本并发送给模型（`tools` 通过模型接口的工具参数单独传递）：

```text
你的名字是【角色名称】，所处的世界是：【世界观】，你是这样一个人：【人格介绍】。在最近你经历了这样一些事情：【顺序的近5个回合的行动记录】。你和这些人发生过对话：【顺序的近5个回合的对话记录】。当前所处回合是：【当前回合数】。你当前的状态是：【角色状态】。你身上的装备有：【装备】。你拥有这些物品：【持有物品】。你拥有这些技能：【技能】。你有这些天赋：【天赋】。你身上存在一些增减益：【增减益】。在你的视野里能看到：【视野地图格】、【视野内角色】。你能够做的操作有：【本次可用操作】。如你没有想做的事情，应选择结束回合。
```

与讨论稿的差异：

- 在「当前所处回合是」之后新增两句，把装备与数值状态写入提示词：「你当前的状态是：【角色状态】。你身上的装备有：【装备】。」
- 「你能够做的操作有」后面的清单改为由本次可用工具生成，并加入已拍板开放的「赠予物品」。

### 7.2 占位符取值

| 占位符 | 取值 |
|---|---|
| 角色名称 | `state.name`。 |
| 世界观 | aicenter 保存的该人格所属世界观的名称与正文。写法：名称一行，正文非空时换行接正文。两者都空写「无」。 |
| 人格介绍 | aicenter 保存的 `persona.description`。空写「无」。 |
| 顺序的近5个回合的行动记录 | `history.actions[].text` 按数组顺序以换行连接。空数组写「无」。 |
| 顺序的近5个回合的对话记录 | `history.dialogues[].text` 按数组顺序以换行连接。空数组写「无」。 |
| 当前回合数 | `roundNo`。 |
| 角色状态 | 按固定顺序渲染 `state` 的数值与标志为一行：`等级{level}，职业{profession，空写「无」}，职业等级{professionLevel，空写「无」}；生命值{healthPoint}/{maxHealthPoint}，精神值{spiritPoint}/{maxSpiritPoint}，体力点{staminaPoint}，职业点{professionPoint}，心灵点{mindPoint}；力量{attributes.strength}，体质{attributes.constitution}，精神{attributes.spirit}，敏捷{attributes.agility}，魅力{attributes.charm}；本回合已攻击：{是/否}，已对话：{是/否}，已探索：{是/否}。` |
| 装备 | `state.equipment` 每项渲染为「槽位名·物品类型名：名称（简介）」，以「；」连接。简介为空时只写「槽位名·物品类型名：名称」。空列表写「无」。 |
| 持有物品 | `state.items` 每项渲染为「名称×数量：简介」，以「；」连接。空写「无」。 |
| 技能 | `state.skills` 每项渲染为「名称（类型名）：简介」，以「；」连接。空写「无」。 |
| 天赋 | `state.talents` 每项渲染为「名称：简介」，以「；」连接。空写「无」。 |
| 增减益 | `state.buffs` 每项渲染为「名称（类型名，剩余 N 回合）：简介」，以「；」连接。空写「无」。 |
| 视野地图格 | `state.visionCells` 每项渲染为「(行,列) 地形码，可通行/不可通行」，以「；」连接。空写「无」。 |
| 视野内角色 | `state.visibleCharacters` 每项渲染为「名称（类别）位于 (行,列)」，以「；」连接。空写「无」。 |
| 本次可用操作 | 按固定顺序取 `tools` 里出现的工具中文名，以「、」连接：移动、攻击、使用物品、使用技能、对话、探索、赠予物品、结束回合。 |

### 7.3 反馈追加段

仅当 `feedback` 非空时，在模板正文之后另起一段追加：

```text
你刚才选择的操作（【被拒工具中文名】）无法执行，原因是：【reason】。请重新选择一项你能够做的操作，并只通过工具调用回答。
```

被拒工具中文名按 §7.2 的对照取；`rejectedTool` 不在八个工具名内时直接写原值。`feedback` 为空时不追加任何内容。

### 7.4 请求字段与模板的对应

`state` 的全部字段都进入提示词：数值与三个布尔标志走【角色状态】，装备列表走【装备】，物品、技能、天赋、增减益、视野走各自占位符。`npc` 里的 ID 字段、`requestId`、`campaignId`、`stepNo`、`feedback` 的原始结构不直接渲染；`feedback` 只按 §7.3 追加一段可读文本。

## 8. 响应体

成功为 HTTP 200，沿用 aicenter 统一包装：

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "protocolVersion": "2.0",
    "requestId": "9f1c0a7d2b8e4c6aa3f5d1e0b7c24918",
    "toolName": "move",
    "arguments": { "toRowNo": 5, "toColNo": 7 }
  }
}
```

| 字段 | 说明 |
|---|---|
| `data.protocolVersion` | `"2.0"`。 |
| `data.requestId` | 与请求一致。 |
| `data.toolName` | 模型返回的工具名，原样。 |
| `data.arguments` | 模型返回的参数，已解析为 JSON 对象。 |

失败为非 2xx，响应体为 `{"code":<业务码>,"message":"<中文原因>","data":null}`。拟新增业务码如下（待 aicenter 接口契约收录）：

| 业务码 | HTTP | 含义 |
|---|---|---|
| `40000` | 400 | 请求格式不合法：缺必填字段、版本不支持、`tools` 为空。 |
| `40100` | 401 | 令牌缺失、无效或过期。 |
| `40400` | 404 | 人格不存在、已停用，或所属世界观缺失。 |
| `50200` | 502 | 模型调用失败，或模型没有返回可解析的工具调用。 |
| `50400` | 504 | aicenter 调用模型超时。 |
| `50000` | 500 | aicenter 内部错误。 |

prd 对失败响应的处理统一走 §9 的降级。

## 9. PRD 侧处理规则（协议约束）

1. **发起条件**：当前行动者必须是 NPC；战役 AI 托管开启；该角色被指定为 AI 托管；人格有效（PRD 本地人格记录存在、已启用、已同步且带 `aiCenterPersonaId`，所属世界观已同步）；战役处于允许行动的状态。任一不满足不发起。
2. **人格有效性**：以 PRD 校验为准。aicenter 侧的 404 也按请求失败降级。
3. **校验与执行**：prd 校验工具名在本次 `tools` 内、参数符合 schema 与规则。通过后经 PRD 既有行动引擎执行。执行被引擎拒绝时视为非法动作。
4. **非法动作重试**：状态不变，`stepNo` 不变，新请求携带 `feedback`。同一步最多尝试 **3 次**（含首次）。第 3 次仍不合法，按降级处理。
5. **继续请求**：动作执行成功且不是 `end_turn` 时，`stepNo + 1`，携带刷新后的状态再次请求。
6. **动作上限**：同一 NPC 同一回合最多成功执行 **20 个动作**（默认，可配）。第 20 个动作不是 `end_turn` 时不再发起，按降级处理。`end_turn` 正常结束回合。
7. **降级**：请求超时、通信失败、非 2xx、响应不符合 §8、模型调用失败、非法重试用尽、超出动作上限，均按以下处理：
   - 主持人接管该 NPC 本回合余下行动。
   - **暂停该角色的 AI 托管**：清除该角色本次战役的托管指定。店家重新指定后才恢复。不关闭整个战役的托管，不影响其他角色。
   - 记录失败原因与最后一次 `requestId`。
   - 主持人接管后，该角色在途请求的迟到响应一律丢弃，不得执行。
8. **结束回合**：收到合法 `end_turn` 并执行后，该 NPC 的回合结束。若下一位行动者也是被托管的 NPC，由 prd 回合引擎发起新的决策。
9. **主持人手动介入**：AI 循环进行中，主持人手动操作该角色时，PRD 立即取消本次循环并清除该角色本次战役的 `ai_hosted` 托管指定；店家重新指定后才恢复。
10. **取消托管或暂停战役**：PRD 立即停止后续请求；已发出请求的迟到响应一律丢弃，不得执行。

## 10. 安全与信任边界

- `history` 中的玩家对话属于不可信输入。模型可能被其中的文字误导，但模型只能从本次 `tools` 返回一个工具调用；合法性完全由 prd 判定。
- prd 只发送该 NPC 当前可感知的信息，以及已拍板的近 5 回合参与记录。不发送其他角色的隐藏数值、主持人备注与未揭示信息。
- aicenter 不向模型暴露模型服务密钥、鉴权令牌与 prd 内部信息。
- aicenter 调用日志不得包含鉴权令牌、模型 API 密钥、完整提示词或模型原文。日志只记录元数据与结果：`requestId`、战役 ID、人格 ID、模型服务与模型名、工具名、耗时、结果或错误摘要。日志进 aicenter 管理端展示，可按场景或结果筛选。
- 任何一方都不得让模型直接写库或直连 prd 数据。所有动作经 prd 执行。

## 11. 不在本版范围

- 逐条人工审核、审核策略与待审冻结。
- 旁白（`NARRATE`）动作与独立叙事消息表。
- 跨回合长期记忆存储与摘要。
- 模型选择、温度、提示词版本管理的协议约定（属 aicenter 内部实现）。
- token 或金额预算。
- 流式输出、回调、批量、异步任务。
- 玩家角色的 AI 托管。
- 旧 v1.0 的战斗字段、`memoryHints` 范围键。

## 12. 评审确认记录

以下默认项已于 2026-12-20 经用户确认，随 v2.0 一并冻结：

1. 鉴权复用现有 `Authorization: Bearer` 平台令牌，路径用 `/v2/decisions`，不再使用共享密钥。
2. §7.2 各列表的渲染写法与空值写法「无」；§7.3 反馈追加段的文案。
3. aicenter 新增业务码 `50200`、`50400` 的编号与 HTTP 状态。
4. 超时默认值：prd 请求 60 秒，aicenter 调模型 50 秒。

已确认（2026-12-20）：装备与数值状态写入提示词正文。模板新增【角色状态】【装备】两个占位符，对应 §7.1 与 §7.2。

以上确认项均已纳入本冻结版本。

## 13. 示例

请求（节选）：

```json
{
  "protocolVersion": "2.0",
  "requestId": "9f1c0a7d2b8e4c6aa3f5d1e0b7c24918",
  "campaignId": "c1a2b3c4d5e6f708192a3b4c5d6e7f80",
  "roundNo": 12,
  "stepNo": 2,
  "npc": {
    "campaignCharacterId": "cc01",
    "characterId": "d1a2",
    "characterName": "守门人",
    "personaId": "a1b2c3d4e5f60718293a4b5c6d7e8f90"
  },
  "state": {
    "name": "守门人",
    "level": 5,
    "profession": "战士",
    "professionLevel": 2,
    "healthPoint": 12, "maxHealthPoint": 12,
    "spiritPoint": 5, "maxSpiritPoint": 5,
    "staminaPoint": 8, "professionPoint": 3, "mindPoint": 4,
    "attributes": { "strength": 8, "constitution": 7, "spirit": 4, "agility": 6, "charm": 5 },
    "attacked": true, "dialogued": true, "explored": true,
    "equipment": [
      { "characterItemId": "ci-weapon-01", "equipSlot": "RIGHT_HAND", "equipSlotName": "右手",
        "itemType": "WEAPON", "itemTypeName": "武器", "name": "长剑", "description": "一把常用的长剑。" }
    ],
    "items": [ { "characterItemId": "ci-potion-01", "name": "治疗药水", "quantity": 2, "description": "恢复少量生命值。" } ],
    "skills": [ { "skillId": "sk01", "name": "重击", "type": "ACTIVE", "typeName": "主动", "description": "一次强力的攻击。" } ],
    "talents": [ { "name": "警觉", "description": "不容易被偷袭。" } ],
    "buffs": [ { "name": "戒备", "category": "BUFF", "categoryName": "增益", "remainingRounds": 2, "description": "防御略微提升。" } ],
    "visionCells": [ { "row": 4, "col": 7, "terrainCode": "FLOOR", "passable": true } ],
    "visibleCharacters": [ { "campaignCharacterId": "cc02", "name": "旅人", "kind": "PLAYER", "row": 5, "col": 8 } ]
  },
  "history": {
    "actions": [ { "roundNo": 12, "text": "第12回合，守门人对旅人说话。" } ],
    "dialogues": [ { "roundNo": 12, "text": "第12回合，守门人对旅人说：“城门在日落之后不开。”" } ]
  },
  "tools": [
    {
      "type": "function",
      "function": {
        "name": "move",
        "description": "移动到本回合可到达的一格。",
        "parameters": {
          "type": "object",
          "properties": {
            "toRowNo": { "type": "integer", "enum": [5] },
            "toColNo": { "type": "integer", "enum": [7] }
          },
          "required": ["toRowNo", "toColNo"],
          "additionalProperties": false
        }
      }
    },
    { "type": "function", "function": { "name": "end_turn", "description": "结束本角色的回合。", "parameters": { "type": "object", "properties": {}, "additionalProperties": false } } }
  ],
  "feedback": null
}
```

响应：

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "protocolVersion": "2.0",
    "requestId": "9f1c0a7d2b8e4c6aa3f5d1e0b7c24918",
    "toolName": "move",
    "arguments": { "toRowNo": 5, "toColNo": 7 }
  }
}
```

## 14. 修改记录

| 日期 | 版本 | 说明 |
|---|---|---|
| 2026-12-20 | v2.0 草案初稿 | 按用户口径起草：回合驱动、一次一动作循环、8 个工具、固定提示词模板、非法动作反馈重试、超时与超限降级。未冻结。 |
| 2026-12-20 | v2.0 草案二稿 | 按用户确认，模板新增【角色状态】【装备】两个占位符，数值状态与装备进入提示词正文；删除对应待评审项。 |
| 2026-12-20 | v2.0 草案三稿 | 用户确认 §12 全部默认项与装备、数值进入提示词。正文条款无回退；状态仍为未冻结，待 F0 冻结程序。 |
| 2026-12-20 | v2.0 正式冻结 | 全部评审项确认完毕；协议正文写入真源，自 2026-12-20 起生效。 |
