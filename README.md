# 境 · AI 角色扮演（Android / Kotlin + Compose）

原生重写版。v1–v2 是 WebView + 单文件 HTML；v3 起业务层全部改为 Kotlin，UI 用 Jetpack Compose，暗色 + 暖金的视觉系统重新设计，不再依赖 WebView。

## 技术栈

| 层 | 选择 |
|---|---|
| UI | Jetpack Compose（Material 3 组件，自绘导航图标） |
| 架构 | 单 Activity + `AppViewModel`（AndroidViewModel）+ Repository |
| 存储 | 应用私有目录 `jing_v3.json`（kotlinx.serialization），配置存 SharedPreferences |
| 网络 | OkHttp 4.12，手写 SSE 解析，支持 OpenAI 与 Anthropic 两种协议 |
| 图片 | Coil 3 加载本地头像，相册选择用 Photo Picker，导入时压缩到 1080px |
| 构建 | AGP 8.5.2 / Gradle 8.7 / Kotlin 2.0.21 / JDK 17 / minSdk 26 / target 35 |

## 目录

```
app/src/main/java/com/airoleplay/app/
├── MainActivity.kt              单 Activity，edge-to-edge
├── AppViewModel.kt              会话、生成、状态、记忆的唯一入口
├── data/
│   ├── Models.kt                Character / World / GroupChat / ChatSession / CharState…
│   ├── Defaults.kt              4 个内置角色、4 个世界、1 个群聊
│   ├── Store.kt                 JSON 持久化 + StateFlow
│   └── ImageStore.kt            相册导入与压缩
├── domain/Prompt.kt             prompt 组装、<state> 解析、语义兜底、数值应用
├── domain/ImagePrompt.kt        外貌 + 场景 + 情绪 + 最近剧情的英文出图提示词
├── domain/TextRepair.kt         UTF-8 / cp1252 乱码还原
├── net/LlmClient.kt             /chat/completions 与 /v1/messages 流式请求
├── net/ImageClient.kt           /images/generations，兼容 b64_json 与 url 两种返回
└── ui/
    ├── App.kt                   路由栈 + 转场 + 底部导航
    ├── theme/Theme.kt           墨黑 #07070A / 暖金 #D7B57C，衬线标题
    ├── components/              Common.kt、BottomBar.kt（Canvas 自绘图标）
    └── screens/                 Home / Character / CharacterEdit / Chat / Chats /
                                 Worlds / WorldEdit / Group / GroupEdit / Memory / Settings
```

## 状态引擎（[m] / [d] / [de] / [shame]）

每轮请求的 system prompt 顺序固定为：

1. `【角色描述】`
2. `【角色设定】`（性格 / 场景 / 对话示例 / 开场白）
3. `【当前状态值】`（四项当前值 + 由数值推导的行为提示）
4. `【世界模板】`（角色书引用的世界，展开为基础设定 / 时代 / 规则）
5. `【记忆】`（最近 8 条压缩记忆）
6. `【表演要求】`（如何用动作与台词体现数值）
7. `【输出格式】`

模型每次回复的第一行必须是：

```json
<state>{"m":4,"d":3,"de":1,"shame":1,"scene":"星港 · 观星台","thought":"他记得我说过的话。","reason":"你表达了关心"}</state>
```

- 四项是本轮**增量**（-8 ~ 8），不是绝对值；App 解析后立即写回角色并生成状态卡；
- 下一轮 prompt 携带新值，并要求 m 低时冷淡、d 高时主动、shame 高时口是心非；
- 模型漏掉状态块时，用关键词 + 关系阶段规则兜底（善意 / 冒犯 / 亲密试探 / 命令 / 示弱），保证数值始终有反馈；
- 群聊共享一套团队状态；`@某人` 会在本轮提示中限定只有被点名者回应。

## 功能

- **人物**：列表 / 详情 / 编辑 / 头像上传 / 外貌特征 / 世界书引用（≤5）/ 快捷回复 / 初始状态滑杆 / 模板新建与空白新建
- **出图**：聊天输入栏一键生成画面。提示词按「外貌特征 → 当前场景 → 情绪表情 → 最近两轮剧情」组装，外貌单独成段放最前；风格可选电影感 / 写实 / 动画 / 水墨 / 胶片，画幅与精细度按模型适配（gpt-image-1 用 quality，dall-e-3 用 style，其余退化为 size）
- **聊天**：SSE 流式输出、停止生成、失败重试、状态卡（含「她没说出口」）、快捷回复、自动滚动、键盘避让
- **多人**：成员多选、群聊分角色输出（`角色名：台词`）、@ 指定、成员头像堆叠
- **世界**：新建 / 编辑 / 删除，自定义世界自动进入角色书可选列表
- **记忆**：每 N 轮自动生成摘要，可单条删除或清空
- **设置**：分「对话模型 / 生图模型」两页。对话页：OpenAI / Claude 协议切换、拉取模型列表（默认折叠，展开后全量显示并支持搜索，对话模型优先排序）、温度 / 上限 / 记忆间隔；生图页：可复用同一地址与密钥，也可单独填写；出图模型支持从上游 `/models` 自动拉取（识别图像类模型并排在前面，弹窗内可搜索、切「图像 / 全部」、重新拉取），也可直接手填；另有画幅、精细度、画面风格与补充要求
- **模型能力**：上下文长度取接口字段 → 公开模型库 → 内置表 → 名字推测，并逐个标注来源；思考强度档位按模型能力开放（o 系 / gpt-5 走 `reasoning_effort`，Claude 4 走 `thinking.budget_tokens`）
- **剧情日历**：每局可设定第 1 天对应的公历日期（如 2024-12-21），之后随剧情天数一天天往后跳；顶栏显示年月日与星期，点顶栏日期打开月历可查看约定打点（金点）与她自己的日程（青点）、切换月份、跳到某天；选中日期可查看/增删「她自己的事」；提示词每轮注入【日历】昨天/明天与相隔天数、【接下来】约定倒计时、【她自己的事】今天/明天安排，历史消息与事件簿带游戏日日期戳；未设置时保持原「第 N 天」口径
- **角色生活**：按现有状态值（或角色卡自定义的好感度数值）派生五档亲密度并注入【亲密程度】；按亲密阶段本地掷骰触发 30 条突发事件池（冷却 6 轮、每日最多 2 次、同轮重试结果不变）；角色按人设主题确定性拥有今天起两周的日程（工作日 1 件 / 周末 2 件），当天第一轮会主动提起一件，之后降为背景；主动消息也会参考当天安排；设置页「角色生活」可分别关闭两项
- **模板库**：取用同一个模板时复用已有角色 / 双人房间，不会在人物列表堆出同名副本；角色去重会自动合并早期的重复角色并迁移群聊、存档与记忆引用
- **云端**：QQ 邮箱注册登录（邀请码准入，管理员可生成），对话 / 角色 / 世界书 / 群聊 / 设置按对象增量同步；本地删除会推到云端（下次同步补删），换机可一键恢复；普通用户 500 MB、管理员 10 GB，用量条实时可见
- **模板**：底部「册」页，管理员把自建角色发布成模板，所有人一键取用，取用后成为本机角色
- **技能**：对话页输入栏左侧工具图标。App 内选 Claude 标准 zip，只取包里的 SKILL.md 正文原样保存；云端存一份、本地留副本，按会话勾选，勾中的技能全文放在系统提示最前面，不改写、不摘要、不截断
- **主题**：8 套（墨金 / 靛夜 / 松烟 / 绛紫 / 宣纸 / 月白 / 茶烟 / 樱雪），深浅各四，切换即时生效
- **编码兜底**：网关把 UTF-8 当 cp1252 解码时，正文与状态字段自动反向还原；历史脏数据在启动时清洗一次
- **转场**：路由切换为缓动渐隐 + 高斯模糊（API 31+ 生效，低版本退化为淡入淡出 + 轻微缩放）

## 构建

```bash
# 本地（需 Android SDK 35 + JDK 17）
./gradlew assembleRelease
```

CI：`.github/workflows/build.yml` 在 push 到 `main` 时自动用 Secrets 中的 keystore 签名，产出 APK 并发布 Release。

需要的 Secrets：`KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`。

> 证书必须与旧版一致（SHA-256 `52:DF:83:B9:78:AC:90:BC:82:6B:12:EB:E9:3D:60:3A:89:45:16:B2:85:06:7B:3C:4B:DB:D4:4D:43:DE:08:17`），否则覆盖安装会失败。

## 数据与隐私

- 对话、角色、记忆只写入应用私有目录，不上传；
- API Key 存在应用私有 SharedPreferences 中（未做硬件级加密）；
- 卸载或清除数据会丢失全部内容；v2（WebView）的 localStorage 数据不会迁移到 v3。
