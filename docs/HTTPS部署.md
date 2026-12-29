# HTTPS 与网络暴露边界

> **结论**：本机访问只走回环 HTTP；跨机器访问必须由 TLS 反向代理终止 HTTPS。后端与 Vite 服务不得直接以 HTTP 对外。

## 1. 监听边界

| 组件 | 默认监听 | 说明 |
|---|---|---|
| Spring Boot 后端 | `127.0.0.1:8002` | `server.address=${SERVER_ADDRESS:127.0.0.1}`，默认不监听局域网网卡 |
| 管理台 Vite preview | `127.0.0.1:4174` | 仅本机访问，`/api` 代理到 `127.0.0.1:8002` |
| 管理台 Vite dev | `127.0.0.1:5174` | `pnpm dev` 或 `start.ps1 -Dev` |

回环 HTTP 不出本机网卡，但不能防止本机其他进程、浏览器扩展或已取得本机账号者。生产与多人环境必须使用 HTTPS，并保护管理员账号、字段密钥与 H2 数据。

## 2. 跨机器部署形态

```text
浏览器 / flyfish_ttg_platform
  │ HTTPS（TLS 终止）
  ▼
反向代理（Caddy / Nginx / 内网网关）  ← 证书、HSTS、访问控制
  ├─ /api/*  → http://127.0.0.1:8002（仅回环明文）
  ├─ /v2/*   → http://127.0.0.1:8002（仅回环明文）
  └─ /       → frontend/dist 静态文件（SPA 回退 index.html）
```

- TLS 在反向代理终止，后端继续只监听 `127.0.0.1`，不直接对外。
- **`/api/*` 与 `/v2/*` 都必须反代到后端**：管理台使用 `/api/*`；flyfish_ttg_platform 的决策与规则问答调用使用 `/v2/decisions`、`/v2/rule-qa`。
- 管理台与后端同源：浏览器访问 `https://<域名>/api/...`，前端使用相对路径，不产生混合内容或 CORS。
- 登录令牌、模型服务配置（含 API 密钥）与全部模型请求均在 HTTPS 链路内传输。跨机 flyfish_ttg_platform 的 AICenter 地址应配置为 `https://<域名>`。
- H2 数据文件 `backend\data` 与字段密钥 `%LOCALAPPDATA%\flyfish-aicenter\field.key` 留在本机，不得暴露到公网。

### Caddy 示例

```caddyfile
ai.example.internal {
    # 内网可用 tls internal；正式环境使用受信任证书。
    tls internal

    @backend path /api/* /v2/*
    handle @backend {
        reverse_proxy 127.0.0.1:8002
    }

    handle {
    root * /srv/flyfish_ttg_aicenter/frontend/dist
        try_files {path} /index.html
        file_server
    }
}
```

1. 在 `frontend/` 执行 `pnpm build` 生成最新 `frontend/dist`。
2. 在仓库根目录执行 `.\start.ps1 -BackendOnly`，静态文件由 Caddy 提供，无需启动 Vite preview。
3. 启动 Caddy，访问 `https://ai.example.internal`。内网 `tls internal` 须让访问端信任该内部 CA；正式域名使用公开或企业受信任证书。
4. flyfish_ttg_platform 使用 `https://ai.example.internal` 作为 AICenter 基础地址调用 `/v2/*`。

### Nginx 示例（片段）

```nginx
server {
    listen 443 ssl;
    server_name ai.example.internal;

    ssl_certificate     /etc/ssl/aicenter/fullchain.pem;
    ssl_certificate_key /etc/ssl/aicenter/privkey.pem;
    add_header Strict-Transport-Security "max-age=31536000" always;

    root /srv/flyfish_ttg_aicenter/frontend/dist;
    index index.html;

    location /api/ {
        proxy_pass http://127.0.0.1:8002;
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-Proto https;
    }

    location /v2/ {
        proxy_pass http://127.0.0.1:8002;
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-Proto https;
    }

    location / {
        try_files $uri $uri/ /index.html;
    }
}
```

## 3. 部署要求

- 不得把 `SERVER_ADDRESS` 改为 `0.0.0.0` 后直接用 HTTP 暴露到局域网或公网；不得把 Vite dev/preview 的 `host` 改为 `0.0.0.0` 绕过 TLS 反向代理。
- 不得用自签证书加关闭浏览器校验代替 HTTPS；内网自签须通过受信任的内部 CA 分发。
- 不得把 `AICENTER_FIELD_KEY`、`field.key` 或 `backend\data` 放入镜像、仓库、共享网盘或错误截图；两者分别备份。
- 反向代理访问日志不得记录请求体与 `Authorization` 头；AICenter 后端日志也不记录密钥、令牌、完整提示词或模型原文。

## 4. 部署验证清单

- 默认启动后确认后端与 Vite 只监听 `127.0.0.1`。
- `start.ps1` 只负责回环内进程启停，不终止 TLS、不管理证书；代理实例、证书链、HSTS、SPA 回退须在部署环境安装。
- 逐项验证：`https://<域名>/` 管理台可登录；`/api/health` 返回 `UP`；经代理调用 `/api` 管理接口与 `/v2/*` 模型接口均到达后端且证书有效；未登录 `/v2/*` 返回 HTTP 401 / `40100`。
