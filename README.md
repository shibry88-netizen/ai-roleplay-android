# 境 · AI 角色扮演（Android）

单文件 HTML 业务层 + 原生 WebView 壳。所有界面与逻辑在 `assets/index.html`，原生层只负责运行时能力（状态栏、返回键、文件选择、生命周期）。

## v2.0 更新

- **真实模型对话**：OpenAI 兼容 `/chat/completions` 与 Claude 兼容 `/v1/messages`，SSE 流式输出，可中途停止。
- **数值状态引擎**：`[m] 心情`、`[d] 依赖度`、`[de] 开发度`、`[shame] 羞耻度`（0-100）。
  每次回复由模型先输出 `<state>` 增量块，应用后写回角色；下一轮 prompt 自动携带新值，并要求表演体现数值。
  模型未返回状态块时，用语义规则（关键词 + 关系阶段）兜底估算，保证数值始终有反馈。
- **Prompt 组装顺序**：角色描述 → 角色设定 → 当前状态值 → 世界模板 → 记忆 → 表演要求 → 输出格式。
- **自定义世界**：新建/编辑世界（名称、简介、基础设定、时代、规则），保存后出现在「人物 → 角色书 → 添加世界」，可被任意角色引用。
- **角色头像**：点详情页头像上传图片，自动压缩到 240px 存入本地，列表/对话页同步显示。
- **持久化**：角色、世界、群聊、会话消息、记忆节点、API 配置全部落 `localStorage`；升级自动迁移 v1 的角色设定。
- **修复**：聊天页输入框被顶出屏幕、空白人物串用上一个角色设定、世界/群聊编辑不保存、消息 HTML 注入、历史对话串角色、拉取模型回退逻辑等。

## 功能

- 人物 / 多人 / 世界 三大内容域，列表 + 详情 + 模板
- 群聊：用户发言全体成员依次回复；输入 `@` 指定成员单独回复；模型按「角色名：台词」分条输出
- 角色编辑工作室：核心内容 / 角色设定 / 初始状态 / 角色书（世界书）/ 快捷回复
- 记忆系统：按轮次或数值骤变自动生成，注入后续对话
- 模型设置：API 地址/密钥/模型，自动拉取模型列表，思考强度与上下文长度
- 深色简约 UI（墨黑 + 暖金）

> 云端官方模板的真实后端尚未接入；App 内「云端设定」展示本地内置模板。

## 构建

CI 自动构建签名 APK 并发布 Release：
`Actions` → `Build Signed APK` → Artifacts，或 Releases 页面直接下载。

本地构建（需 Android SDK + JDK 17）：

```
gradle assembleRelease
```

## CI 签名配置（必读）

仓库 `.github/workflows/build.yml` 从以下 Secrets 读取签名凭据：

- `KEYSTORE_BASE64` — release.jks 的 base64
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

**签名证书是固定的**：后续所有版本必须用同一份 keystore 签名，否则用户更新时需先卸载旧版。证书 SHA256：
`52:DF:83:B9:78:AC:90:BC:82:6B:12:EB:E9:3D:60:3A:89:45:16:B2:85:06:7B:3C:4B:DB:D4:4D:43:DE:08:17`

> ⚠️ keystore 与密码绝不入库（`.gitignore` 已排除 `signing/`、`*.jks`、`secrets.local.md`）。请离线备份 keystore。

## 结构

```
app/src/main/assets/index.html            # 全部业务功能（单文件）
app/src/main/java/.../MainActivity.java   # WebView 壳
.github/workflows/build.yml               # CI 签名构建 + Release
app/build.gradle                          # 签名/版本号从环境变量读取
```
