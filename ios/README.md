# 小白 iOS 版

> v0.7.44 源码同步（未编译验证：开发机无 Xcode，IPA 仍为 v0.7.1 未签名旧版，新 IPA 需 GitHub Actions 构建）：提醒进主聊天——前台到达直接成小白消息不弹横幅，后台系统通知点开/打开 App 后补进主聊天并去重。

> v0.7.44 源码同步（未编译验证：开发机无 Xcode，IPA 仍为 v0.7.1 未签名旧版，新 IPA 需 GitHub Actions 构建）：MARKETING_VERSION 0.7.44；新增相册选图发送（缩略图+×、无注解，当次自动切视觉模型——硅基 Qwen/Qwen2-VL-7B-Instruct / 智谱 glm-4.6v-flash / Gemini 本模型 / OpenRouter gemma-3，无视觉模型的服务商如实说明不装看懂）；报错不显示状态码；换服务商各记已选模型、空 Key 不删已保存 Key；工作中只显示「工作中」。

> v0.7.18 源码同步（未编译验证：开发机无 Xcode）：动作逐帧帧表（idle/listening/speaking/thinking/working/happy/wave/sleepy，与安卓同参数）、
> 小白管家（任务/例行本地通知/记忆/审批模式/黑名单/花费上限/审计/长对话摘要）、相关记忆召回、没配置模型本机兜底+友好引导。
> 手机独立运行、配好模型 Key 就能用，不依赖电脑/服务器；iOS 系统不开放读屏点按，读屏操作只有安卓版有。
> 安装仍是下面的**未签名 IPA** 自签流程，说明保留不变。
> 源码同步（未编译验证，IPA 仍为现有 v0.7.1 未签名版）：默认形象改小胖
> （`Resources/mascot_pang.png` 纯白绒毛、原脸粉腮红，工作图 `mascot_pang_working.png`），
> 设置「形象」可切换第二形象小白猫；新增 `StatsReport.swift` 匿名报到
> （无开关、无按钮，首次启动自动一次，UserDefaults 持久保存随机匿名机器标识、
> 成功后记账去重，同一机器只报到一次；主题 `xiaobai/v1/stats-heartbeat` 与安卓一致，
> JSON 含 `id_hash`+`os=ios`+`ver`+`ts`，另以保留消息发子主题
> `xiaobai/v1/stats-heartbeat/<id_hash>`），App 启动时调用。


原生 SwiftUI 应用，iOS 16+，Bundle ID `com.justningjx.ningassistant`。
功能与安卓版对齐核心部分：流式聊天、免费模型配置（智谱/硅基流动/魔搭/阿里百炼/火山方舟/百度千帆/腾讯混元/Gemini/Groq/OpenRouter/Ollama/演示模式）、
Key 存系统钥匙串、选择即保存、工具（时间/天气/计算/记忆）、说人话输出守卫、连接器列表、中文朗读与语音听写。

## 安装包在哪

GitHub Actions 在 macOS 上自动打包 **未签名 IPA**（`Xiaobai-unsigned.ipa`）：

- 打 `v*` 标签时，IPA 会自动挂到对应 Release，和安卓 APK 放一起；
- 也可以在仓库 Actions 页手动运行 **Build iOS IPA (unsigned)**，在运行结果里下载 artifact。

## 怎么装到 iPhone 上（免费自签）

未签名 IPA 不能直接装，需要用你自己的 Apple ID 重新签名，全程免费：

1. 电脑装 [AltStore](https://altstore.io/) 或 [Sideloadly](https://sideloadly.io/)（Windows/Mac 都行）；
2. iPhone 用数据线连电脑，打开 AltStore/Sideloadly，选 `Xiaobai-unsigned.ipa`，登录你自己的 Apple ID 签名安装；
3. iPhone 上到「设置 → 通用 → VPN与设备管理」里信任你的开发者证书；
4. 免费 Apple ID 签的 App **7 天过期**，到期用 AltStore 连同一 Wi-Fi 自动续签，或重新装一次。

## 为什么没有 App Store / TestFlight 版

上架 App Store 或发 TestFlight 需要 Apple 开发者账号（99 美元/年）。
本项目坚持永久开源免费、零花费，所以不买开发者账号，只提供源码 + 未签名 IPA 自签安装。
谁有开发者账号，都可以 fork 后自己签名上架（请保留开源许可）。

## 自己编译

需要 Mac + Xcode 15+：

```bash
brew install xcodegen
cd ios
xcodegen generate
open Xiaobai.xcodeproj
```

在 Xcode 里选你的 Apple ID 作为签名团队，选真机直接运行即可。

## 关于图片资源

小白形象图和连接器真实图标是二进制文件，放在 `ios/Xiaobai/Resources/`（`mascot.png`、`mascot_working.png`、`connector_*.png`）。
如果仓库里缺这些图（例如连接器推送限制），App 会自动用 SwiftUI 画的白色圆脸小白 + 品牌色块图标兜底，不影响使用；
本地编译前把安卓版 `android/app/src/main/assets/` 里的同名图片拷过来即可显示真图。
图标为各平台商标，归其权利方所有，仅作平台识别用途。
