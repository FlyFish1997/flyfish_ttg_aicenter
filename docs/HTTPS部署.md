# HTTPS 与网络暴露边界

> 结论：**本机开发只走回环 HTTP；跨机器访问必须由 TLS 反向代理终止 HTTPS。**
> 明文 HTTP 只允许出现在同一台机器的回环接口上。

## 1. 当前骨架的默认边界

| 组件 | 默认监听 | 说明 |
|---|---|---|
| 后端 Spring Boot | `127.0.0.1:8002` | [application.yml](../backend/src/main/resources/application.yml) 配置 `server.address=${SERVER_ADDRESS:127.0.0.1}`，默认不监听局域网网卡 |
| 管理台 Vite preview | `127.0.0.1:4174` | 仅本机访问；`/api` 由 Vite 代理转发到 `127.0.0.1:8002` |
| 管理台 Vite dev | `127.0.0.1:5174` | `pnpm dev` 或 `start.ps1 -Dev` |

浏览器与后端之间的 API 调用在回环接口内完成，不出本机网卡。其他机器无法直接连接默认端口。

> 回环 HTTP 能防止链路上的其他机器抓包，但不能防止本机上的其他进程、浏览器扩展或已经拿到本机账号的人。生产与多人环境仍必须使用 HTTPS，并保护管理员账号与字段密钥文件。

## 2. 跨机器访问的推荐形态

```text
浏览器
  │  HTTPS（TLS 终止）
  ▼
反向代理（Caddy / Nginx / 内网网关）   ← 证书、HSTS、访问控制
  ├─ /            → frontend/dist 静态文件（SPA 回退 index.html）
  └─ /api/*       → http://127.0.0.1:8002（仅回环明文）
                         │
                         ▼
                   AI 中心后端（只监听 127.0.0.1）
```

- TLS 在反向代理终止。后端继续只监听 `127.0.0.1`，不直接对外。
- 管理台与后端同源：浏览器访问 `https://<域名>/api/...`，由反向代理转给后端；前端不需要改成绝对后端地址，也不产生混合内容或 CORS。
- 登录令牌、模型服务配置（含录入的 API 密钥）、调用请求全部在 HTTPS 链路内传输。
- 数据库仍在本机文件 `backend\data`；字段密钥在 `%LOCALAPPDATA%\flyfish-aicenter\field.key`，两者都不得暴露到公网。

### Caddy 示例

```caddyfile
ai.example.internal {
    # 内网可用 tls internal 自签内部 CA；正式环境换成受信任证书。
    tls internal

    handle /api/* {
        reverse_proxy 127.0.0.1:8002
    }

    handle {
        root * D:/DISK/CODE/dsh/flyfish_ttg_aicenter/frontend/dist
        try_files {path} /index.html
        file_server
    }
}
```

1. 先执行 `pnpm -C frontend build` 生成最新 `frontend/dist`。
2. 执行 `.\start.ps1 -BackendOnly` 只启动后端；静态文件由 Caddy 直接提供，不需要再启动 Vite preview。
3. 启动 Caddy，浏览器访问 `https://ai.example.internal`。
4. 内网使用 `tls internal` 时，需要让访问端信任该内部 CA；正式域名使用公开或企业受信任证书。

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

    location / {
        try_files $uri $uri/ /index.html;
    }
}
```

## 3. 不得做的事

- 不得把 Spring Boot 的 `SERVER_ADDRESS` 改成 `0.0.0.0` 后直接用 HTTP 暴露到局域网或公网。
- 不得把 Vite dev / preview 的 `host` 改成 `0.0.0.0` 绕过 TLS 反向代理。
- 不得用自签证书 + 关闭浏览器校验的方式冒充生产 HTTPS；内网自签必须通过受信任的内部 CA 分发。
- 不得把 `AICENTER_FIELD_KEY`、`field.key` 或 `backend\data` 放进容器镜像、代码仓库、共享网盘或错误截图。
- 反向代理访问日志不得记录请求体与 `Authorization` 头；AI 中心后端自身日志也不记录。

## 4. 验证边界

- 已验证：默认后端只绑定 `127.0.0.1`；默认 Vite 代理仅连接回环后端。
- 未验证：本仓库未随附 Caddy / Nginx 实例与证书；示例配置需要按部署环境安装并实测证书链、SPA 回退与 `/api` 代理。
- 当前 `start.ps1` 只负责回环内的进程启停，不终止 TLS，也不管理证书。
