#!/usr/bin/env node
/**
 * 把 tools/schema/designs/*.json 编译成 H2 建表脚本与《表设计总览》自动段。
 *
 * 用法（在仓库根目录）：
 *   node tools/schema/generate.mjs            生成 schema.sql 并刷新 docs/表设计总览.md 的自动段
 *   node tools/schema/generate.mjs --check    只检查是否漂移，不写文件；漂移则退出码 1
 *
 * 产出：
 *   backend/src/main/resources/schema.sql     后端启动执行（幂等形态）
 *   docs/表设计总览.md                        只替换 BEGIN AUTO / END AUTO 之间的自动段
 *
 * 约束：
 *   1. ctdutil 是独立项目，这里只按 tools/schema/ctdutil.lock.json 锚定版本与入口，不复制源码。
 *      可用 CTDUTIL_HOME 覆盖锁文件里的 home。
 *   2. 不捕获子进程 stdout：用 --out / --ddl-out 落盘再读回，诊断信息直通。
 *   3. ctdutil 生成的是 create table / create index（无 if not exists），这里统一改写成幂等形态，
 *      让 Spring Boot 每次启动都能安全执行。注意唯一索引是 create unique index。
 *   4. 输出必须逐字节稳定，不写时间戳或随机量，--check 才能作为漂移闸门。
 */
import { spawnSync } from 'node:child_process'
import { existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const HERE = dirname(fileURLToPath(import.meta.url))
const ROOT = resolve(HERE, '..', '..')
const DESIGNS_DIR = join(HERE, 'designs')
const TMP_DIR = join(HERE, '.tmp')
const SCHEMA_TARGET = join(ROOT, 'backend', 'src', 'main', 'resources', 'schema.sql')
const CATALOG = join(ROOT, 'docs', '表设计总览.md')
const CATALOG_BEGIN = '<!-- BEGIN AUTO: 表与字段清单 -->'
const CATALOG_END = '<!-- END AUTO: 表与字段清单 -->'
const CHECK_ONLY = process.argv.includes('--check')

/** 逻辑关系（只用于 ER 图；数据库不建外键，一致性由应用层保证）。 */
const RELATIONS = [
  { from: 'T_ADMIN_USER', to: 'T_ADMIN_TOKEN', label: '签发' },
  { from: 'T_MODEL_PROVIDER', to: 'T_AI_CALL_LOG', label: '调用产生' },
]

function fail(message) {
  console.error(`[schema] 失败：${message}`)
  process.exit(1)
}

const lock = JSON.parse(readFileSync(join(HERE, 'ctdutil.lock.json'), 'utf8'))
const home = process.env[lock.homeEnvOverride] || lock.home
const cli = join(home, lock.entry)

if (!existsSync(cli)) {
  fail(
    `找不到 ctdutil 入口 ${cli}\n` +
      `        请设置环境变量 ${lock.homeEnvOverride} 指向 ctdutil 项目根目录。`,
  )
}

/** 把 ctdutil 的 DDL 改成可重复执行形态。comment on 本身幂等，原样保留。 */
function makeIdempotent(sql) {
  return sql
    .replace(/\bcreate table\s+(?!if not exists\b)/gi, 'create table if not exists ')
    .replace(
      /\bcreate (unique )?index\s+(?!if not exists\b)/gi,
      (_, unique) => `create ${unique ? 'unique ' : ''}index if not exists `,
    )
    .replace(/\badd constraint\s+(?!if not exists\b)/gi, 'add constraint if not exists ')
}

const code = (s) => `\`${s}\``

/** 设计源中文类型 → 展示用 H2 类型（与 ctdutil H2 输出一致）。 */
function sqlTypeOf(f) {
  switch (f.type) {
    case '字符型':
      return `varchar(${f.length})`
    case '数值型':
      return `numeric(${f.precision},${f.scale})`
    case '整型':
      return 'int'
    case '日期型':
      return 'date'
    case '时间戳':
      return 'timestamp'
    default:
      return String(f.type ?? '字符型')
  }
}

function renderErDiagram(tables) {
  const names = new Set(tables.map((t) => t.table))
  const lines = ['```mermaid', 'erDiagram']
  for (const rel of RELATIONS) {
    if (names.has(rel.from) && names.has(rel.to)) {
      lines.push(`    ${rel.from} ||--o{ ${rel.to} : "${rel.label}"`)
    }
  }
  lines.push('```')
  return lines.join('\n')
}

function renderCatalogSection(tables) {
  const out = []
  const fieldTotal = tables.reduce((n, t) => n + t.fields.length, 0)
  out.push('')
  out.push('### 实体关系图（ER）')
  out.push('')
  out.push(renderErDiagram(tables))
  out.push('')
  out.push('> 图中是逻辑关系，数据库不建外键。一致性由应用层与事务保证。')
  out.push('')
  out.push('### 表清单')
  out.push('')
  out.push('| 表名 | 含义 | 字段数 |')
  out.push('|---|---|---|')
  for (const t of tables) {
    out.push(`| ${code(t.table)} | ${t.tableDesc} | ${t.fields.length} |`)
  }
  out.push('')
  out.push(`共 ${tables.length} 张表、${fieldTotal} 个字段。`)
  out.push('')

  out.push('### 字段明细')
  for (const t of tables) {
    out.push('')
    out.push(`#### ${code(t.table)} — ${t.tableDesc}`)
    out.push('')
    const pk = (t.pk?.fields ?? []).map(code).join('、') || '—'
    const uniq =
      (t.indexes ?? [])
        .filter((i) => i.unique === true)
        .map((i) => `${code(i.name)}（${i.fields.map(code).join('、')}）`)
        .join('　') || '—'
    const idx =
      (t.indexes ?? [])
        .filter((i) => i.unique !== true)
        .map((i) => `${code(i.name)}（${i.fields.map(code).join('、')}）`)
        .join('　') || '—'
    out.push(`主键：${pk}　|　唯一约束：${uniq}　|　普通索引：${idx}`)
    out.push('')
    out.push('| 字段 | 类型 | 说明 |')
    out.push('|---|---|---|')
    for (const f of t.fields) {
      out.push(`| ${code(f.name)} | ${sqlTypeOf(f)} | ${f.desc} |`)
    }
  }
  out.push('')
  return out.join('\n')
}

/** 只替换两个标记之间的内容。标记缺失返回 null。 */
function spliceCatalog(current, section) {
  const i = current.indexOf(CATALOG_BEGIN)
  const j = current.indexOf(CATALOG_END)
  if (i < 0 || j < 0 || j < i) return null
  return `${current.slice(0, i + CATALOG_BEGIN.length)}\n${section}${current.slice(j)}`
}

const designs = readdirSync(DESIGNS_DIR).filter((f) => f.endsWith('.json')).sort()
if (designs.length === 0) {
  fail(`设计源目录 ${DESIGNS_DIR} 下没有任何 .json 文件。`)
}

rmSync(TMP_DIR, { recursive: true, force: true })
mkdirSync(TMP_DIR, { recursive: true })

const problems = []
const blocks = []
const tables = []
const versions = new Set()
const seenTables = new Map()

for (const file of designs) {
  const src = join(DESIGNS_DIR, file)
  const resFile = join(TMP_DIR, `${file}.result.json`)
  const ddlFile = join(TMP_DIR, `${file}.ddl.sql`)

  let design
  try {
    design = JSON.parse(readFileSync(src, 'utf8'))
  } catch (e) {
    problems.push(`${file}: JSON 解析失败 → ${e.message}`)
    continue
  }
  if (String(design.db || '').toLowerCase() !== lock.targetDb) {
    problems.push(`${file}: db="${design.db}"，本项目后端是 ${lock.targetDb}，拒绝混入`)
    continue
  }
  const key = String(design.table || '').toLowerCase()
  if (!key) {
    problems.push(`${file}: 缺少 table`)
    continue
  }
  if (seenTables.has(key)) {
    problems.push(`${file}: 表名 ${design.table} 与 ${seenTables.get(key)} 重复`)
    continue
  }
  seenTables.set(key, file)

  const run = spawnSync(
    process.execPath,
    [cli, '--in', src, '--out', resFile, '--ddl-out', ddlFile, '--strict'],
    { stdio: ['ignore', 'ignore', 'inherit'] },
  )

  if (!existsSync(resFile)) {
    problems.push(`${file}: ctdutil 未产出结果对象（退出码 ${run.status}）`)
    continue
  }
  const result = JSON.parse(readFileSync(resFile, 'utf8'))
  if (result.version) versions.add(result.version)

  if (!result.ok) {
    const reasons = (result.errors ?? []).map((e) => `${e.code}${e.message ? `(${e.message})` : ''}`).join('; ')
    problems.push(`${file}: ctdutil 校验未通过 → ${reasons}`)
    continue
  }
  if (!existsSync(ddlFile)) {
    problems.push(`${file}: DDL 未落盘（ddlOut.reason=${result.ddlOut && result.ddlOut.reason}）`)
    continue
  }

  blocks.push(`-- ======== ${file} ========\n${makeIdempotent(readFileSync(ddlFile, 'utf8').trim())}`)
  tables.push(design)
}

for (const version of versions) {
  if (version !== lock.expectedVersion) {
    problems.push(
      `ctdutil 版本漂移：锚定 ${lock.expectedVersion}，实际 ${version}\n` +
        '        升级 ctdutil 后请先复核生成的 DDL 差异，再更新 tools/schema/ctdutil.lock.json',
    )
  }
}
if (versions.size === 0) {
  problems.push('未能读取 ctdutil 版本号')
}

if (problems.length > 0) {
  console.error(`[schema] 有 ${problems.length} 处问题：`)
  for (const p of problems) console.error(`  - ${p}`)
  rmSync(TMP_DIR, { recursive: true, force: true })
  process.exit(1)
}

const sortedTables = [...tables].sort((a, b) => String(a.table).localeCompare(String(b.table)))
const version = [...versions][0]
const fieldTotal = sortedTables.reduce((n, t) => n + t.fields.length, 0)

const header = [
  '-- 本文件由 tools/schema/generate.mjs 生成 —— 请勿手工编辑。',
  '-- 表结构来源：tools/schema/designs/*.json（经 ctdutil 生成）',
  `-- 目标库：${lock.targetDb.toUpperCase()}（文件模式） | 生成器：ctdutil ${version}`,
  '-- 已改写为幂等形态（if not exists），可被 Spring Boot 在每次启动时安全重复执行。',
].join('\n')
const schemaContent = `${[header, ...blocks].join('\n\n')}\n`

if (!existsSync(CATALOG)) {
  fail(`找不到 ${CATALOG}。它是「自动段 + 人工段」的载体，需要先在仓库里存在。`)
}
const catalogCurrent = readFileSync(CATALOG, 'utf8')
const catalogNext = spliceCatalog(catalogCurrent, renderCatalogSection(sortedTables))
if (catalogNext === null) {
  fail(`${CATALOG} 里找不到自动段标记，无法替换。`)
}

const outputs = [
  { path: SCHEMA_TARGET, current: existsSync(SCHEMA_TARGET) ? readFileSync(SCHEMA_TARGET, 'utf8') : null, next: schemaContent },
  { path: CATALOG, current: catalogCurrent, next: catalogNext },
]

if (CHECK_ONLY) {
  const drifted = outputs.filter((o) => o.current !== o.next).map((o) => o.path)
  if (drifted.length > 0) {
    console.error('[schema] 检测到漂移：')
    for (const p of drifted) console.error(`  - ${p}`)
    console.error('        请运行 node tools/schema/generate.mjs 重新生成并提交设计源与产物。')
    rmSync(TMP_DIR, { recursive: true, force: true })
    process.exit(1)
  }
  console.log(
    `[schema] 通过：${sortedTables.length} 张表、${fieldTotal} 个字段；schema.sql 与表设计总览均为最新（ctdutil ${version}）。`,
  )
} else {
  const changed = []
  for (const o of outputs) {
    if (o.current !== o.next) {
      writeFileSync(o.path, o.next, 'utf8')
      changed.push(o.path.replace(`${ROOT}${process.platform === 'win32' ? '\\' : '/'}`, ''))
    }
  }
  console.log(
    `[schema] 已生成 ${sortedTables.length} 张表、${fieldTotal} 个字段 | 目标库 ${lock.targetDb.toUpperCase()} | ctdutil ${version} | ` +
      (changed.length > 0 ? `已更新：${changed.join('，')}` : '产物已是最新，无需改写'),
  )
}
rmSync(TMP_DIR, { recursive: true, force: true })
