# 小白 · 鸿蒙版 v0.6.2（ArkTS / ArkUI 原生源码）

> v0.7.18 说明：安卓版已升 v0.7.18（小白管家/逐帧动作/审批审计/没 Key 本机兜底），**不依赖 GMS**，
> 鸿蒙 4 及更早、以及纯血鸿蒙上用卓易通跑安卓 APK 时都能装；卓易通/鸿蒙下无障碍读屏、通知监听
> 若系统不给入口或开不了，小白自动降级为不用读屏的本机功能（任务/例行/记忆/审批/审计照常），
> 通知被拦时提醒改写进「动态」不丢。纯血鸿蒙原生源码**未同步** v0.7.18 管家功能、未编译，
> 仍是下面的 v0.6.2 源码现状，不假装已适配。

给华为鸿蒙手机准备的小白原生版，和安卓版 v0.6.2 同一副样子、同一套聊天方式：
浅蓝/浅灰大圆角气泡、三点打字、白色浮动任务卡带「停止」、语音通话悬浮层
（大圆头像 + 状态胶囊 + 右侧竖排挂断/静音/展开，不出转写字）、声音选择卡片、
连接器直连 10 个平台（微信/淘宝/京东/美团/支付宝/小红书/抖音/快手/微博/汽水音乐）、
国内免费模型通道（智谱/魔搭/百炼/火山/千帆/混元/硅基流动/Gemini/Groq/OpenRouter/Ollama/演示）。

> **先说清现状**：这是**源码**，还没有现成的 `.hap` 安装包。原因见下面「为什么没有现成安装包」。
> 大脑仍是你自选的免费模型，聪明程度看模型本身；小白不是 Muse 本身。

## 先看你的手机是哪种鸿蒙（最重要）

打开手机 **设置 → 关于本机**，看 HarmonyOS 版本：

| 系统版本 | 能装什么 | 你该怎么做 |
|---|---|---|
| **HarmonyOS 4.x 及更早**（含 EMUI） | 兼容安卓，**能直接装 APK** | 不用鸿蒙版，直接装安卓版小白 v0.6.2 的 APK 就行，功能最全 |
| **HarmonyOS 5.x / 6.x（纯血鸿蒙，HarmonyOS NEXT）** | **不兼容安卓 APK**，只能装鸿蒙原生 `.hap` | 需要这个鸿蒙版，按下面步骤构建+签名安装 |

Pang 现在的华为 PLA-AL10 能装安卓版 v0.6.2，说明当前系统还兼容 APK（大概率鸿蒙 4）。
**只要不升级到纯血鸿蒙，继续用安卓版就行**；哪天升级了纯血鸿蒙，再用这个鸿蒙版。
注意：纯血鸿蒙上也有「卓易通」这类安卓兼容容器能跑部分 APK，但体验和保活都打折，
原生鸿蒙版才是正路。

## 为什么没有现成安装包（诚实说明）

1. **构建工具**：鸿蒙原生包要用华为的 DevEco Studio / hvigor + HarmonyOS SDK 构建。
   Ning 的电脑（Linux）上没有 DevEco 和鸿蒙 SDK，所以这次只交付了完整源码并做了
   语法/结构自检，**没有假装构建成功**。
2. **签名**：纯血鸿蒙真机安装 `.hap` 必须签名。用自己的华为账号在 DevEco 里
   自动签名是免费的（不用买开发者账号），但签名绑定你的账号和设备，
   别人签好的包你也装不上——这正是不能直接发一个现成包的原因。
   自签名调试包有有效期（常见说法：未实名约 14 天，华为开发者实名认证后约 180 天，
   以华为官方当前规则为准），到期重新签名覆盖安装即可。
3. **上架应用市场**需要开发者实名+审核，本项目零花费、不上架，走自签名自用路线。

## 怎么构建并装到手机（纯血鸿蒙时用）

需要一台 Windows 或 Mac 电脑，步骤：

1. 去华为开发者联盟官网下载 **DevEco Studio**（认准 developer.huawei.com），
   安装时勾选 HarmonyOS SDK（API 12 或更高，与手机系统版本匹配）。
2. 用 DevEco Studio 打开本仓库的 `harmony/` 目录，等它同步（ohpm 装依赖）完成。
3. 手机开开发者模式：设置 → 关于本机 → 连点版本号；再到
   设置 → 系统和更新 → 开发者选项，打开 USB 调试，数据线连电脑。
4. DevEco 里 **File → Project Structure → Signing Configs**，
   勾选 **Automatically generate signature**，登录你的华为账号（免费），
   它会自动生成调试签名。
5. 点运行（▶）选你的手机，小白就会构建、签名并装到手机上。
   也可以命令行构建：
   ```bash
   ohpm install --all
   hvigorw assembleHap --mode module -p product=default -p buildMode=debug --no-daemon
   # 产物：entry/build/default/outputs/default/entry-default-signed.hap
   hdc install -r entry/build/default/outputs/default/entry-default-signed.hap
   ```
6. 首次打开：设置页选模型（默认智谱免费）、填免费 Key（选择即保存，Key 只存本机），
   或先切演示模式体验。语音通话需要允许麦克风权限。

## 云端构建（GitHub Actions）可行性

仓库 `docs/ci/build-harmony.yml` 放了一份**未启用**的 workflow 副本：
用社区维护的鸿蒙命令行工具容器镜像在 GitHub Actions 上构建**未签名** `.hap`
（免费额度内）。未签名包不能直接装真机，还得拿回来用自己的华为账号签名
（DevEco 或签名工具）。等确认要启用时，把它复制到 `.github/workflows/` 即可；
启用前请核对镜像来源与 SDK 版本是否与工程 `compatibleSdkVersion` 匹配。

## 功能对齐情况（对照安卓 v0.6.2）

| 功能 | 鸿蒙版 | 说明 |
|---|---|---|
| 流式聊天、浅蓝/浅灰大圆角气泡、三点打字 | ✅ 源码实现 | SSE 流式，防 null 刷屏 |
| 聊天人格（像朋友、说人话、选项按钮） | ✅ | 与安卓/Python/iOS 同步的系统提示 |
| 模型配置（国内免费通道、选择即保存、Key 本地存） | ✅ | Key 存应用沙箱 preferences，后续可迁 Asset Store 加密 |
| 工具：时间/天气（默认章丘）/计算/记忆/笔记 | ✅ | 天气 Open-Meteo 免 Key |
| 联网搜索 | ✅ | DuckDuckGo 免 Key，失败有人话兜底 |
| 宽容工具解析、防泄漏防 null | ✅ | 与安卓 v0.4.8/v0.4.9 同步逻辑 |
| 连接器 10 平台 | ✅ | Want 跳鸿蒙原生 App，失败开官方网页；图标为品牌色块（真实图标 PNG 二进制未入仓） |
| 语音通话悬浮层、任务浮卡带停止、声音卡片 | ✅ 样式与逻辑 | 停止真实断连接+代次失效 |
| 系统 TTS / 语音识别 | ⚠️ 已接 CoreSpeechKit | 未经真机验证，引擎不可用时降级文字并提示 |
| 吉祥物小白 | ⚠️ ArkUI 兜底形象 | 白圆脸同款配色；真形象 PNG 二进制传不了 GitHub，真机可放进 media 目录替换 |
| 动态/点子/目标/旁聊/空间/简报 | ❌ 暂未移植 | 先对齐聊天主线，后续按需补 |

## 目录结构

```
harmony/
  AppScope/app.json5            应用信息（包名 com.justningjx.ningassistant，v0.6.2）
  build-profile.json5           工程构建配置（compatibleSdkVersion 5.0.0(12)）
  entry/src/main/
    module.json5                模块与权限（网络/麦克风）
    ets/entryability/           入口 Ability
    ets/pages/Index.ets         主界面（聊天/连接器/设置/通话悬浮层/任务卡）
    ets/common/
      Providers.ets             免费模型通道
      Persona.ets               聊天人格系统提示
      ChatClient.ets            流式聊天+工具循环+演示模式
      ToolParse.ets             宽容工具解析
      Tools.ets                 工具执行
      Connectors.ets            连接器 10 平台
      Voice.ets                 系统 TTS/识别
      Store.ets                 本地存储（选择即保存）
      Mascot.ets                吉祥物兜底形象
      JsonText.ets              防 null/防泄漏守卫
```

## 边界重申

- 零花费：不买开发者账号/证书/素材，免费模型、免费签名。
- 不收集密码：连接器登录在各平台自己的页面完成，会话只存本机；
  不绕过登录/验证码，发布/下单/付款由用户在平台内确认。
- 未经 DevEco 真构建、未经真机验证；首次构建若报 API 差异，按报错微调即可，
  欢迎把报错发回来继续修。
