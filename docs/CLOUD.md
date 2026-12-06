# 云端服务

`https://roleplay.lucifer.yoga` · 单二进制 Go + 内嵌 SQLite（`modernc.org/sqlite`，纯 Go，无 cgo）
+ 标准库 `autocert` 自动签 Let's Encrypt。没有 Nginx，没有 Docker，常驻内存约 30 MB。

## 目录

```
/usr/local/bin/jing-cloud          二进制
/etc/jing/env                      环境变量（600，root）
/srv/jing/data/jing.db             SQLite（WAL）
/srv/jing/data/objects/<uid>/...   对象文件，一条对话一个文件
/srv/jing/data/covers/             模板封面
/srv/jing/data/acme/               ACME 证书缓存
/srv/jing/backup/                  每日数据库热备，保留 7 天
```

## 运维

```bash
systemctl status jing-cloud
journalctl -u jing-cloud -f
systemctl restart jing-cloud
curl -s https://roleplay.lucifer.yoga/healthz
```

改配置：编辑 `/etc/jing/env` 后 `systemctl restart jing-cloud`。

升级：本地 `CGO_ENABLED=0 go build -trimpath -ldflags "-s -w"` 后 scp 覆盖
`/usr/local/bin/jing-cloud`，再 restart。数据库 schema 用 `CREATE TABLE IF NOT EXISTS`，
向前兼容，不需要迁移脚本。

## 环境变量

| 变量 | 默认 | 说明 |
|---|---|---|
| `JING_DATA` | `/srv/jing/data` | 数据根目录 |
| `JING_DOMAIN` | `roleplay.lucifer.yoga` | 证书域名，也是 HostPolicy 白名单 |
| `JING_ACME_EMAIL` | — | Let's Encrypt 通知邮箱 |
| `JING_ADMIN` | `153999885@qq.com` | 这个邮箱注册即 admin + 10 GB，且免邀请码 |
| `JING_SECRET` | 自动生成到 `data/secret.key` | JWT 与验证码的 HMAC 密钥，32 字节 hex |
| `JING_SMTP_HOST` | `smtp.qq.com` | 465 隐式 TLS |
| `JING_SMTP_USER` / `JING_SMTP_PASS` | — | QQ 邮箱 + SMTP 授权码 |
| `JING_QUOTA_NORMAL` | `524288000` | 普通用户 500 MB |
| `JING_QUOTA_ADMIN` | `10737418240` | 管理员 10 GB |
| `JING_DEV` | 空 | `1` 时明文监听 `:8787` 且验证码回显，仅本机调试用 |

## 接口

除公开接口外都要 `Authorization: Bearer <token>`。出错统一返回
`{"error":"code","message":"中文提示"}`。

### 账号

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/v1/auth/verify/start` | `{email}` → 发确认信，返回 `ticket` 供 App 轮询；同邮箱 60 秒一次，同 IP 10 分钟 6 次 |
| POST | `/api/v1/auth/verify/status` | `{ticket}` → `{verified}`，App 每 3 秒问一次 |
| POST | `/api/v1/auth/verify/confirm` | `{email, code}` → App 内直接输 6 位码，幂等 |
| GET | `/verify?t=<token>` | 邮件里按钮打开这个地址，一次性 token，15 分钟有效 |
| POST | `/api/v1/auth/register` | `{email, password, invite, code?}`；邮箱必须确认过，管理员邮箱免邀请码 |
| POST | `/api/v1/auth/code` | 旧客户端的验证码接口，保留兼容；新流程不再使用 |
| POST | `/api/v1/auth/login` | 返回 access（2h）+ refresh（30d） |
| POST | `/api/v1/auth/refresh` | 轮换，旧 refresh 立即失效 |
| POST | `/api/v1/auth/logout` | 作废 refresh |
| GET | `/api/v1/me` | 用户与实时用量 |

口令 PBKDF2-HMAC-SHA256，12 万次迭代，16 字节随机盐。

**邮箱确认**（3.2.0 起）：注册前置。`verify/start` 生成三样东西——邮件链接用的 `token`、
App 轮询用的 `ticket`、邮件正文里的 6 位 `code`，库里只存后两者的 HMAC。确认状态在
`email_verify` 表里，`verified_at` 置位后 30 分钟内必须完成注册，注册成功即删除。
邮件链接可以重复点开（显示「已确认」而不是「已失效」），但过期后一律拒绝。
旧的 `codes` 表仍保留，`/auth/code` 发出的码在注册时同样能用，照顾 3.1.0 的老客户端。

### 云存储

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/v1/storage?since=` | 对象清单 + 墓碑 + 用量 |
| PUT | `/api/v1/storage/object?kind=&key=` | 原始字节，单对象 ≤ 8 MB |
| GET | `/api/v1/storage/object?kind=&key=` | 取回，带 ETag |
| DELETE | `/api/v1/storage/object?kind=&key=` | 删除并写墓碑（30 天） |
| POST | `/api/v1/storage/batch-delete` | 离线攒下的待删队列 |
| POST | `/api/v1/storage/audit` | 对账：删掉清单外且早于 `before` 的对象；空清单需 `force` |

`kind` 取值：`chat` / `char` / `world` / `settings` / `template` / `other`。
`key` 只允许字母数字与 `. _ -`，最长 128。

额度在同一个事务里加减，并发不会超卖；覆盖写只按差值算。

### 模板

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/v1/templates?q=` | 公开列表 |
| GET | `/api/v1/templates/{id}` | 详情，含 payload |
| GET | `/api/v1/templates/{id}/cover` | 封面 |
| POST | `/api/v1/admin/templates` | 管理员，multipart：`meta` / `payload` / `cover` |
| DELETE | `/api/v1/admin/templates/{id}` | 下架（软删） |
| GET | `/api/v1/app/update?current=3.5.0` | 查有没有新版本（服务端代查 GitHub，缓存 10 分钟） |
| GET | `/api/v1/app/download` | 服务端代理下载安装包（镜像全挂时兜底） |
| GET | `/api/v1/announce` | 读云公告（匿名可读） |
| POST | `/api/v1/admin/announce` | 管理员发公告 |
| DELETE | `/api/v1/admin/announce/{id}` | 管理员撤公告 |

### 存储 kind 的分界

模板侧与存档侧用不同 kind，客户端按 kind 分开传，服务端白名单放行：

| kind | 属于 | 内容 |
|---|---|---|
| `char` / `world` / `template` | 模板 | 只有设定，可以发布、可以公开 |
| `save` | 存档 | 进度 + 设定快照 |
| `chat` / `memory` | 存档 | 某一局的对话与记忆 |
| `settings` / `other` | 通用 | 配置、头像文件 |

下架后 `status` 置 0：列表、详情、封面三个入口同时失效，已取用到本机的角色不受影响。
客户端入口是模板页长按卡片（仅 `role=admin` 的账号有），先弹确认再发请求。

### 管理

`/api/v1/admin/users`（列表 / 改额度改角色 / 删号）、`/api/v1/admin/invites`（生成 / 列表 / 作废）。

## 数据模型

对象按「一条对话 / 一个角色 / 一本书」拆开存，不整包上传——否则 500 MB 额度没有意义。
客户端用内容 sha256 判断要不要传，删除靠「上次同步清单里有、这次本地没有」推断，
所以离线删掉的东西联网后会自动补删，闪退也不会漏。

## 备份

`/usr/local/bin/jing-backup.sh` 每天 03:30 用 `sqlite3 .backup` 热备数据库，gzip 后保留 7 天。
对象文件不在备份内（占大头，且删了还能从设备重传）；要全量备份直接
`tar -C /srv/jing -czf jing-full.tgz data`。
