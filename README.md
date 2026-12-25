# 🌟 Ning 伙伴助手（ning-assistant）

一个像 Muse 一样聪明的个人 AI 助手，**可以创建多个伙伴**：每位伙伴有自己的名字、头像、性格和角色，**各自选择不同的大模型**，还能**组队协作办公**。预置了多家**免费大模型**，填上你自己免费申请的 Key 就能用，零花费。

含 **安卓 App（APK）** + **Python 核心**，两边都支持多伙伴与协作。

> English: A multi-agent personal AI assistant. Create multiple partners, each with its own personality and model, and let them collaborate on office tasks. Ships with several free-tier LLM providers, an Android app, and a Python core.

## ✨ 功能

- **多伙伴**：新建 / 编辑 / 删除伙伴，设置名字、头像表情、角色、性格（系统提示）
- **每位伙伴独立选模型**：策划师用 Groq、写手用硅基流动、审校用 OpenRouter……自由搭配
- **协作办公**：给一个任务，勾选伙伴按顺序接力（策划 → 写作 → 审校），每步用各自的模型，最后汇总成交付版；Python 版还有圆桌讨论模式
- **预置 5 位伙伴**：🌟小宁（全能）、🧭策划师、✍️写手、🔍审校、🏠本地管家
- **免费模型开箱配置**：Gemini、Groq、OpenRouter 免费模型、硅基流动免费模型、Ollama 本地模型，另有离线演示模式
- **隐私**：Key 只存在手机/电脑本地，仓库里没有任何真实 Key

## 📱 安卓 App

界面三页：**伙伴**（列表/聊天/编辑）、**协作**（选伙伴接力完成任务）、**设置**（填免费 Key）。

安装：下载 APK 后直接安装（需允许“安装未知应用”）。最低 Android 8.0（API 26）。

自己打包：

```bash
cd android
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

没有 Gradle 环境时可用 `android/build-apk-manual.sh`（用 Android SDK 的 aapt2/d8/apksigner 手工打包）。
GitHub Actions 也会在每次推送时自动构建 APK 并上传为 Artifact，打 `v*` 标签会自动发 Release。

## 🔑 免费 Key 申请（任选一家即可开始）

| 服务商 | 免费情况 | 申请地址 | 预置模型 |
|---|---|---|---|
| Google Gemini | 每日免费额度 | https://aistudio.google.com/apikey | gemini-2.0-flash 等 |
| Groq | 注册送免费额度，极速 | https://console.groq.com/keys | llama-3.3-70b-versatile 等 |
| OpenRouter | `:free` 模型免费 | https://openrouter.ai/keys | llama-3.3-70b:free、deepseek-r1:free 等 |
| 硅基流动 | 小模型免费，国内直连 | https://cloud.siliconflow.cn/account/ak | Qwen2.5-7B、glm-4-9b 等 |
| Ollama | 本地运行，完全免费 | https://ollama.com | llama3.2、qwen2.5:7b 等 |

在 App「设置」页粘贴 Key 保存即可。没填 Key 时，把伙伴模型改成「演示模式」可先体验流程。

Ollama 说明：电脑上 `ollama serve` 后，手机在设置里把地址改成电脑局域网 IP，如 `http://192.168.1.10:11434/v1`。

## 🐍 Python 核心

零依赖（标准库），支持伙伴管理、记忆（SQLite）、工具（抓网页/读写文件）、流水线协作与圆桌讨论、命令行聊天。详见 [core/README.md](core/README.md)。

```bash
cd core
export GEMINI_API_KEY=你的免费Key
python3 -m ning.cli collab "写一篇章丘古城小红书文案" --with 策划师,写手,审校
```

## 🗂 项目结构

```
android/    安卓 App（Java，零第三方依赖，包体小）
core/       Python 核心（伙伴/模型/记忆/工具/协作/CLI + 测试）
config/     伙伴配置示例
.github/    CI：自动构建 APK、打标签发 Release
```

## 📄 License

MIT
