# 🌟 Ning 伙伴助手（ning-assistant）v0.2.0

一个**高仿 Muse / Ning 体验与架构**的个人 AI 助手：聊天优先、流式输出、选项按钮、长期记忆、目标追踪、晨间简报、工具调用——同时保留**多伙伴**：每位伙伴有自己的名字、头像、性格和角色，**各自选择不同的大模型**，还能**组队协作办公**。预置多家**免费大模型**，填上你自己免费申请的 Key 就能用，零花费。

含 **安卓 App（APK）** + **Python 核心**，两边都支持多伙伴、协作、记忆、工具与简报。

> English: A high-fidelity, original re-implementation of the Muse/Ning assistant experience — chat-first UI with streaming, option buttons, long-term memory, goals, morning briefings, tool use, and multiple partners each running its own free-tier LLM, collaborating on office tasks. Android app + Python core.

## 🎯 高仿对照：Ning 的能力 → 本项目实现

| Ning / Muse 的体验 | 本项目 v0.2.0 实现 |
|---|---|
| 聊天优先、流式打字输出 | ✅ SSE 流式输出 + 打字机效果（演示模式亦模拟） |
| 选项按钮（点选回复） | ✅ `[[OPTIONS: 甲 \| 乙]]` 协议，界面渲染为可点按钮 |
| 长期记忆（记住偏好） | ✅ 本地记忆库；聊天说「记住…」直存，自动注入系统提示；记忆页可查看/删除 |
| 目标追踪 | ✅ 目标页：新建、记进展、完成/恢复 |
| Feed / 晨间简报 | ✅ 定时晨间简报（AlarmManager + 通知），关注领域/城市可配，也可手动生成 |
| 工具调用（查天气、提醒等） | ✅ Agent 工具循环：时间、计算器、天气（Open-Meteo 免 Key）、抓网页、笔记、定时提醒、记住、建目标 |
| 多伙伴 / 子智能体协作 | ✅ 多伙伴各选模型，流水线协作（策划→写作→审校→汇总），Python 版另有圆桌 |
| 语音输入 / 朗读 | ✅ 安卓语音识别输入 + TTS 朗读开关 |
| 图片附件 | ✅ 选图发送；Gemini 等视觉模型可看图，非视觉模型优雅降级提示 |
| Markdown 渲染 | ✅ 粗体、列表、链接、代码块基础渲染 |
| 大脑（模型本身） | ⚠️ 边界说明：本项目**不包含也不复制** Muse 的模型与内部实现；大脑是你自选的免费大模型，聪明程度取决于你选的模型。架构与体验为原创高仿实现 |

## ✨ 功能一览

- **聊天**：伙伴切换条、消息气泡、流式输出、选项按钮、工具活动提示、图片附件、语音输入、朗读
- **伙伴**：新建 / 编辑 / 删除，设置名字、头像、角色、性格、服务商与模型，可设默认伙伴
- **协作**：给任务、勾选伙伴按顺序接力，每步用各自模型，最后汇总交付版，可存为笔记
- **记忆 · 目标 · 简报**：长期记忆管理、目标与进展、每日晨间简报定时推送
- **免费模型开箱配置**：Gemini、Groq、OpenRouter 免费模型、硅基流动免费模型、Ollama 本地模型，另有离线演示模式（可体验工具/记忆/选项全流程）
- **隐私**：Key 与记忆只存在手机/电脑本地，仓库里没有任何真实 Key

## 📱 安卓 App

底部五页：**聊天 / 伙伴 / 协作 / 记忆 / 设置**。安装：下载 APK 直接安装（需允许“安装未知应用”）。最低 Android 8.0（API 26）。

自己打包：

```bash
cd android
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

没有 Gradle 环境时可用 `android/build-apk-manual.sh`（用 Android SDK 的 aapt2/d8/apksigner 手工打包）。
GitHub Actions 会在每次推送时自动构建 APK 并上传为 Artifact，打 `v*` 标签会自动发 Release。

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

零依赖（标准库）：伙伴管理、Agent 工具循环、选项协议、长期记忆与目标（SQLite）、晨间简报、流水线协作与圆桌讨论、命令行聊天。详见 [core/README.md](core/README.md)。

```bash
cd core
export GEMINI_API_KEY=你的免费Key
python3 -m ning.cli chat 小宁 "记住我住在章丘，喜欢摄影"
python3 -m ning.cli chat 小宁 "章丘天气怎么样"
python3 -m ning.cli briefing
python3 -m ning.cli collab "写一篇章丘古城小红书文案" --with 策划师,写手,审校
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
