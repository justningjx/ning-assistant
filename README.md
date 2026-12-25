# 🌟 Ning 伙伴助手（ning-assistant）v0.3.0

**小白**是一个**界面与 Muse App 一致**的个人 AI 助手：左侧边栏（主聊天 / 动态 / 点子 / 目标 / 伙伴 / 协作项目 / 伙伴互联 / 连接器 / 设置）、简洁大方的浅色 UI（大留白、黑白灰 + 一处强调色、圆角卡片，可切深色）。**伙伴由你自己创建**：等于多个不同模型的小白集成在一起，**可以互相沟通（伙伴互联群聊）、相互协作（协作项目）**。预置多家**免费大模型**，填上你自己免费申请的 Key 就能用，零花费。

含 **安卓 App（APK）** + **Python 核心**，两边都支持多伙伴、协作、记忆、工具与简报。

> English: A high-fidelity, original re-implementation of the Muse-style assistant experience — chat-first UI with streaming, option buttons, long-term memory, goals, morning briefings, tool use, and multiple partners each running its own free-tier LLM, collaborating on office tasks. Android app + Python core.

## 🎯 高仿对照：Muse 的能力 → 本项目实现

| Muse 的体验 | 本项目 v0.3.0 实现 |
|---|---|
| 聊天优先、流式打字输出 | ✅ SSE 流式输出 + 打字机效果（演示模式亦模拟） |
| 选项按钮（点选回复） | ✅ `[[OPTIONS: 甲 \| 乙]]` 协议，界面渲染为可点按钮 |
| 长期记忆（记住偏好） | ✅ 本地记忆库；聊天说「记住…」直存，自动注入系统提示；记忆页可查看/删除 |
| 目标追踪 | ✅ 目标页：新建、记进展、完成/恢复 |
| Feed / 晨间简报 | ✅ 定时晨间简报（AlarmManager + 通知），关注领域/城市可配，也可手动生成 |
| 工具调用（查天气、提醒等） | ✅ Agent 工具循环：时间、计算器、天气（Open-Meteo 免 Key）、抓网页、笔记、定时提醒、记住、建目标 |
| 左侧边栏（选项卡） | ✅ 与 Muse 一致：伙伴名标题、「选项卡」、长按重新排序、选中项灰色药丸高亮 |
| 动态 Feed | ✅ 晨间简报、协作项目完成、伙伴留言汇集成卡片流 |
| 点子 Ideas | ✅ 伙伴结合目标/记忆出点子，收藏/忽略，一键运行变协作项目 |
| 多伙伴 / 子智能体协作 | ✅ 伙伴由用户创建，各选不同模型；协作项目三种模式：流水线接力 / 圆桌讨论 / 群聊讨论 |
| 伙伴互联 | ✅ 群聊房：伙伴轮流发言、互相回应、@点名接力，用户随时插话 |
| 语音输入 / 朗读 | ✅ 安卓语音识别输入 + TTS 朗读开关 |
| 图片附件 | ✅ 选图发送；Gemini 等视觉模型可看图，非视觉模型优雅降级提示 |
| Markdown 渲染 | ✅ 粗体、列表、链接、代码块基础渲染 |
| 大脑（模型本身） | ⚠️ 边界说明：本项目**不包含也不复制** Muse 的模型与内部实现；大脑是你自选的免费大模型，聪明程度取决于你选的模型。架构与体验为原创高仿实现 |

## 🤍 吉祥物小白

白色圆脸、胖乎乎脸颊的原创吉祥物（Canvas 绘制 + 启动图标同款）：待机呼吸眨眼、思考时眼睛上看冒点点、说话时嘴巴开合、开心弹跳笑眼、久了会困打哈欠；点它会压扁回弹随机反应（眨眼/爱心/转圈）并冒泡说话，可以拖着它走，长按切伙伴。设置里可关动画。静态图：[docs/xiaobai-mascot.png](docs/xiaobai-mascot.png)。仓库名与包名保持 ning-assistant / com.justningjx.ningassistant 不变。

## ✨ 功能一览

- **主聊天**：伙伴切换条、消息气泡、流式输出、选项按钮、工具活动提示、图片附件、语音输入、朗读
- **动态**：晨间简报、项目完成、伙伴留言的卡片流；可手动生成简报/让伙伴写动态
- **点子**：伙伴出点子卡片，运行→协作项目，收藏/忽略
- **目标**：目标与进展、长期记忆、晨间简报定时设置
- **伙伴**：用户自己创建多个小白——名字、头像、角色、性格、各自选不同免费模型，可设默认
- **协作项目**：项目列表/详情，流水线/圆桌/群聊三种协作方式，每位伙伴贡献可见，最终成果可存笔记/分享
- **伙伴互联**：群聊房，伙伴互相沟通、@点名接力，用户插话或 @指定伙伴，停止按钮
- **免费模型开箱配置**：Gemini、Groq、OpenRouter 免费模型、硅基流动免费模型、Ollama 本地模型，另有离线演示模式（可体验工具/记忆/选项全流程）
- **隐私**：Key 与记忆只存在手机/电脑本地，仓库里没有任何真实 Key

## 📱 安卓 App

左侧边栏（点 ☰ 打开，长按可重新排序）：**主聊天 / 动态 / 点子 / 目标 / 伙伴 / 协作项目 / 伙伴互联 / 连接器 / 设置**。整个 UI 简洁大方：浅色默认（白底黑字、灰色药丸选中态、大留白、圆角卡片），设置里可切深色。安装：下载 APK 直接安装（需允许“安装未知应用”）。最低 Android 8.0（API 26）。

自己打包：

```bash
cd android
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

没有 Gradle 环境时可用 `android/build-apk-manual.sh`（用 Android SDK 的 aapt2/d8/apksigner 手工打包）。
GitHub Actions 会在每次推送时自动构建 APK 并上传为 Artifact，打 `v*` 标签会自动发 Release。


## 🧩 连接器（直连 10 个平台）

侧边栏「连接器」页可直连：**微信、淘宝、京东、美团、支付宝、小红书、抖音、快手、微博、汽水音乐**。

| 平台 | 连接方式 | 伙伴能帮你 |
|---|---|---|
| 微信 | 打开 App / 公众平台网页 | 打开微信、分享内容 |
| 淘宝 | 官方网页登录 / 打开 App | 搜商品、生成搜索链接 |
| 京东 | 官方网页登录 / 打开 App | 搜商品比价、生成搜索链接 |
| 美团 | 官方网页登录 / 打开 App | 搜美食团购 |
| 支付宝 | 官方网页登录 / 打开 App | 打开支付宝 |
| 小红书 | 创作平台网页登录 / 打开 App | 搜笔记、发笔记 |
| 抖音 | 官方网页 / 打开 App | 搜视频内容 |
| 快手 | 官方网页 / 打开 App | 搜视频内容 |
| 微博 | 官方网页登录 / 打开 App | 看热搜、搜微博 |
| 汽水音乐 | 官方网页 / 打开 App | 搜歌听歌 |

**诚实说明**：这些平台的个人账号大多没有开放 API，所以直连方式是「官方网页登录（你自己登录，会话只存手机本地）+ App 深链跳转 + 官方搜索链接」。本项目**不收集、不存储任何账号密码，不绕过登录/验证码**；发布、下单、付款等动作永远由你在平台自己的页面/App 里确认，伙伴只负责搜索、打开页面和出主意。微博/淘宝/京东/支付宝的官方开放平台 AppKey 可在「设置」里选填（自己申请，仅存本地）。

## 🔑 免费 Key 申请（任选一家即可开始）

| 服务商 | 免费情况 | 申请地址 | 预置模型 |
|---|---|---|---|
| Google Gemini | 每日免费额度，支持看图 | https://aistudio.google.com/apikey | gemini-2.0-flash 等 |
| Groq | 注册送免费额度，极速 | https://console.groq.com/keys | llama-3.3-70b-versatile 等 |
| OpenRouter | `:free` 模型免费 | https://openrouter.ai/keys | llama-3.3-70b:free、deepseek-r1:free 等 |
| 硅基流动 | 小模型免费，国内直连 | https://cloud.siliconflow.cn/account/ak | Qwen2.5-7B、glm-4-9b 等 |
| Ollama | 本地运行，完全免费 | https://ollama.com | llama3.2、qwen2.5:7b 等 |

在 App「设置」页粘贴 Key 保存即可。没填 Key 时，把伙伴模型改成「演示模式」可先体验全部流程（试试问「现在几点」「123*456」「章丘天气怎么样」，或说「记住我喜欢喝茶」）。

Ollama 说明：电脑上 `ollama serve` 后，手机在设置里把地址改成电脑局域网 IP，如 `http://192.168.1.10:11434/v1`。

## 🐍 Python 核心

零依赖（标准库）：伙伴管理、Agent 工具循环、选项协议、长期记忆与目标（SQLite）、晨间简报、伙伴互联群聊、协作项目（流水线/圆桌/群聊）、点子与动态、命令行。详见 [core/README.md](core/README.md)。

```bash
cd core
export GEMINI_API_KEY=你的免费Key
python3 -m ning.cli chat 小宁 "记住我住在章丘，喜欢摄影"
python3 -m ning.cli chat 小宁 "章丘天气怎么样"
python3 -m ning.cli briefing
python3 -m ning.cli collab "写一篇章丘古城小红书文案" --with 策划师,写手,审校
python3 -m ning.cli group "大家讨论一下怎么帮我练摄影"
python3 -m ning.cli project "写一篇章丘古城小红书文案" --mode roundtable
python3 -m ning.cli ideas
python3 -m ning.cli feed
```

## 🗂 项目结构

```
android/    安卓 App（Java，零第三方依赖，包体小）
core/       Python 核心（伙伴/模型/Agent/记忆/目标/简报/协作/CLI + 测试）
config/     伙伴配置示例
.github/    CI：自动构建 APK、打标签发 Release
```

## 📄 License

MIT。本项目为原创实现，与 Meta / Muse 无隶属关系；“高仿”指体验与架构模式，模型由用户自选的免费大模型提供。
