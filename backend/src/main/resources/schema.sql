-- 本文件由 tools/schema/generate.mjs 生成 —— 请勿手工编辑。
-- 表结构来源：tools/schema/designs/*.json（经 ctdutil 生成）
-- 目标库：H2（文件模式） | 生成器：ctdutil 2.2.0
-- 已改写为幂等形态（if not exists），可被 Spring Boot 在每次启动时安全重复执行。

-- ======== t-admin-token.json ========
create table if not exists public.t_admin_token (
    token_hash varchar(64) not null,
    user_id varchar(32),
    expires_at timestamp,
    created_at timestamp
);

comment on table public.t_admin_token is '管理员登录令牌（只存 SHA-256 摘要，不存明文）';
comment on column public.t_admin_token.token_hash is '令牌的 SHA-256 摘要（64 位十六进制）';
comment on column public.t_admin_token.user_id is '所属管理员ID（逻辑关联 T_ADMIN_USER.user_id）';
comment on column public.t_admin_token.expires_at is '令牌过期时间';
comment on column public.t_admin_token.created_at is '令牌签发时间';

alter table public.t_admin_token add constraint if not exists pk_t_admin_token primary key (token_hash);

create index if not exists idx_t_admin_token_user on public.t_admin_token (user_id);

-- ======== t-admin-user.json ========
create table if not exists public.t_admin_user (
    user_id varchar(32) not null,
    username varchar(64),
    password_hash varchar(100),
    display_name varchar(64),
    enabled int,
    created_at timestamp,
    updated_at timestamp
);

comment on table public.t_admin_user is '管理员账号（管理台登录使用）';
comment on column public.t_admin_user.user_id is '管理员ID（32 位十六进制）';
comment on column public.t_admin_user.username is '登录用户名（不区分大小写唯一）';
comment on column public.t_admin_user.password_hash is 'BCrypt 密码哈希';
comment on column public.t_admin_user.display_name is '显示名称';
comment on column public.t_admin_user.enabled is '启用状态：1=启用，0=停用';
comment on column public.t_admin_user.created_at is '创建时间';
comment on column public.t_admin_user.updated_at is '最后修改时间';

alter table public.t_admin_user add constraint if not exists pk_t_admin_user primary key (user_id);

create unique index if not exists uq_t_admin_user_username on public.t_admin_user (username);

-- ======== t-ai-call-log.json ========
create table if not exists public.t_ai_call_log (
    log_id varchar(32) not null,
    provider_id varchar(32),
    provider_name varchar(64),
    scene varchar(32),
    model_name varchar(128),
    success int,
    latency_ms int,
    http_status int,
    reply_preview varchar(1000),
    error_message varchar(1000),
    created_at timestamp
);

comment on table public.t_ai_call_log is '模型调用日志（服务名与模型名为调用当时的快照）';
comment on column public.t_ai_call_log.log_id is '调用日志ID（32 位十六进制）';
comment on column public.t_ai_call_log.provider_id is '模型服务ID（调用当时的值，服务删除后仍保留，可空）';
comment on column public.t_ai_call_log.provider_name is '模型服务名称快照';
comment on column public.t_ai_call_log.scene is '调用场景：CONNECTIVITY_TEST 为连通性测试';
comment on column public.t_ai_call_log.model_name is '模型名称快照';
comment on column public.t_ai_call_log.success is '调用结果：1=成功，0=失败';
comment on column public.t_ai_call_log.latency_ms is '调用耗时毫秒数（可空）';
comment on column public.t_ai_call_log.http_status is '上游 HTTP 状态码（连接失败或超时时为空）';
comment on column public.t_ai_call_log.reply_preview is '模型回复摘要（最长 500 字，可空）';
comment on column public.t_ai_call_log.error_message is '失败原因（最长 1000 字，可空）';
comment on column public.t_ai_call_log.created_at is '记录时间';

alter table public.t_ai_call_log add constraint if not exists pk_t_ai_call_log primary key (log_id);

create index if not exists idx_t_ai_call_log_created on public.t_ai_call_log (created_at);

create index if not exists idx_t_ai_call_log_provider on public.t_ai_call_log (provider_id);

-- ======== t-model-provider.json ========
create table if not exists public.t_model_provider (
    provider_id varchar(32) not null,
    name varchar(64),
    provider_type varchar(32),
    base_url varchar(512),
    api_key_cipher varchar(1024),
    model_name varchar(128),
    timeout_ms int,
    enabled int,
    remark varchar(500),
    created_at timestamp,
    updated_at timestamp
);

comment on table public.t_model_provider is '模型服务端点（当前仅支持 OpenAI 兼容协议）';
comment on column public.t_model_provider.provider_id is '模型服务ID（32 位十六进制）';
comment on column public.t_model_provider.name is '服务名称（不区分大小写唯一）';
comment on column public.t_model_provider.provider_type is '服务类型：当前仅 OPENAI_COMPATIBLE';
comment on column public.t_model_provider.base_url is '接口根地址（http 或 https，末尾不含斜杠）';
comment on column public.t_model_provider.api_key_cipher is 'API 密钥密文（AES-256-GCM，Base64，可空）';
comment on column public.t_model_provider.model_name is '模型名称';
comment on column public.t_model_provider.timeout_ms is '调用超时毫秒数（1000 到 120000）';
comment on column public.t_model_provider.enabled is '启用状态：1=启用，0=停用';
comment on column public.t_model_provider.remark is '备注（可空）';
comment on column public.t_model_provider.created_at is '创建时间';
comment on column public.t_model_provider.updated_at is '最后修改时间';

alter table public.t_model_provider add constraint if not exists pk_t_model_provider primary key (provider_id);

create unique index if not exists uq_t_model_provider_name on public.t_model_provider (name);

create index if not exists idx_t_model_provider_updated on public.t_model_provider (updated_at);

-- ======== t-persona.json ========
create table if not exists public.t_persona (
    persona_id varchar(32) not null,
    name varchar(64),
    title varchar(100),
    description varchar(2000),
    system_prompt varchar(20000),
    tags varchar(500),
    enabled int,
    created_at timestamp,
    updated_at timestamp
);

comment on table public.t_persona is '人格资产（身份、说明、系统提示词与标签）';
comment on column public.t_persona.persona_id is '人格ID（32 位十六进制）';
comment on column public.t_persona.name is '人格名称（不区分大小写唯一）';
comment on column public.t_persona.title is '身份或称谓（可空）';
comment on column public.t_persona.description is '人格说明（可空）';
comment on column public.t_persona.system_prompt is '系统提示词正文（可空，最长 20000 字）';
comment on column public.t_persona.tags is '标签（英文逗号分隔，已去重规范化，可空）';
comment on column public.t_persona.enabled is '启用状态：1=启用，0=停用';
comment on column public.t_persona.created_at is '创建时间';
comment on column public.t_persona.updated_at is '最后修改时间';

alter table public.t_persona add constraint if not exists pk_t_persona primary key (persona_id);

create unique index if not exists uq_t_persona_name on public.t_persona (name);

create index if not exists idx_t_persona_updated on public.t_persona (updated_at);
