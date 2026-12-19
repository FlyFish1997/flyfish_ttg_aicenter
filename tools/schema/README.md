# tools/schema · 表结构生成

AI 中心的 H2 表结构由设计源生成，不手写 `schema.sql`。

## 文件

| 路径 | 作用 |
|---|---|
| `designs/*.json` | 表设计源。一张表一个文件，字段、中文说明、长度、主键、索引、唯一索引都写在这里 |
| `ctdutil.lock.json` | 锚定 `ctdutil` 版本（当前 `2.2.0`）与入口；可用环境变量 `CTDUTIL_HOME` 覆盖 home |
| `generate.mjs` | 调用 `ctdutil` 生成 DDL，改写为幂等形态，写后端 `schema.sql` 与 `docs/表设计总览.md` 自动段 |
| `.tmp/` | 生成过程中的临时文件，每次运行自动清理（已在 `.gitignore`） |

## 常用命令

在仓库根目录执行：

```powershell
node tools/schema/generate.mjs            # 重新生成 schema.sql 与表设计总览自动段
node tools/schema/generate.mjs --check    # 只检查是否漂移；漂移退出码 1，不写文件
```

本机 `ctdutil` 默认位于 `D:/DISK/CODE/dsh/ctdutil`（锁文件内）。换机器时设置：

```powershell
$env:CTDUTIL_HOME = 'D:\path\to\ctdutil'
node tools/schema/generate.mjs --check
```

## 新增或修改一张表

1. 修改或新增 `tools/schema/designs/t-xxx.json`。字段必须有 `name`、`desc`、`type`；字符型必须有 `length`。类型只能取 `字符型`、`数值型`、`整型`、`日期型`、`时间戳`。
2. 需要唯一约束时，在 `indexes` 里写 `{ "name": "uq_t_xxx_col", "fields": ["col"], "unique": true }`。`unique` 只认布尔 `true`。
3. 更新 `docs/表设计总览.md` 自动段外的人工内容：表关系、设计决策、变更记录。
4. 运行 `node tools/schema/generate.mjs`，核对 `schema.sql` 与 `docs/表设计总览.md` 的差异。
5. 修改 Java 实体与 DTO，使字段类型与列类型一致；布尔列在数据库用 `整型` `1` / `0`，实体字段用 `int` 并在 getter/setter 转布尔。
6. 运行 `node tools/schema/generate.mjs --check` 与 `mvn -B -ntp -o -s .sandbox/settings.xml test`（在 `backend/`）。
7. 开发库需要重建：`.\stop.ps1` → 删除 `backend\data` → `.\start.ps1`。

## 三个必须知道的约束

1. **`schema.sql` 是生成物，不得手改。** 手改会被下一次生成覆盖，`--check` 也会报漂移。
2. **`create table if not exists` 不会迁移旧表。** 已有表不会自动加列、改类型或删列。改结构后必须重建开发库；正式数据迁移要另写迁移脚本，不能依赖本生成器。
3. **`ctdutil` 只负责表、列、注释、主键与普通 / 唯一索引。** 不生成外键、检查约束、触发器与数据字典种子。这些需求由应用层校验或在设计评审后另行处理，不得绕开生成器手改 `schema.sql`。

## 版本升级

`ctdutil` 版本与锁文件不一致时，`generate.mjs` 会报版本漂移并退出码 1。此时先对比新旧生成 DDL，再由人工更新 `ctdutil.lock.json` 的 `expectedVersion`，不得只改版本号跳过复核。
