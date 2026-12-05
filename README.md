# 境 · AI 角色扮演（Android 版）

单文件 HTML 原型通过 Android WebView 封装为原生 App。**全部业务功能在 HTML 内实现**，原生壳只提供运行时能力（文件选择、返回键、深色状态栏、外部链接）。

## 功能

- 人物 / 多人 / 世界 三大内容域，列表 + 详情 + 模板
- 群聊：用户发言全体成员依次回复；输入 `@` 指定成员单独回复
- 角色编辑工作室：核心内容 / 角色设定 / 互动设置 / 角色书（世界书），保存写入 `localStorage`，刷新不丢
- 状态卡、记忆系统（按轮次/特殊事件自动生成）
- 模型设置页（API 地址/密钥/拉取模型，可对接自定义服务）
- 深色简约 UI（墨黑 + 暖金）

> 云端官方模板的**真实后端**暂未接入（待自建服务器）；App 内云端设定页仍展示本地内置模板。

## 构建

CI 会自动构建并上传签名 APK（`Actions` → `Build Signed APK` → Artifacts）。

本地构建（需 Android SDK）：
```bash
# 未配置签名时产出未签名包
gradle assembleRelease
```

## CI 签名配置（必读）

仓库 `.github/workflows/build.yml` 从以下 Secrets 读取签名凭据（见管理员持有的 `secrets.local.md`）：

- `KEYSTORE_BASE64` — release.jks 的 base64
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

**签名证书是固定的**：后续所有版本必须用同一份 keystore 签名，否则用户更新时需先卸载旧版。证书 SHA256：
`52:DF:83:B9:78:AC:90:BC:82:6B:12:EB:E9:3D:60:3A:89:45:16:B2:85:06:7B:3C:4B:DB:D4:4D:43:DE:08:17`

> ⚠️ keystore 与密码绝不入库（`.gitignore` 已排除 `signing/`、`*.jks`、`secrets.local.md`）。请妥善离线备份 keystore —— 丢失后无法再用同一身份更新已安装用户。

## 结构

```
app/src/main/assets/index.html    # 全部业务功能（单文件）
app/src/main/java/.../MainActivity.java   # WebView 壳
.github/workflows/build.yml       # CI 签名构建
app/build.gradle                  # 签名从环境变量读取
```
