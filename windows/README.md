# 小白 Windows 版（Win7 / Win11）

> v0.7.44：版本号与安卓对齐；电脑版没有定时提醒/下方蹦字类提醒，消息都在聊天区呈现。

> v0.7.44：版本号与安卓对齐；新增「发图片」（当次自动切视觉模型 Qwen/Qwen2-VL-7B-Instruct，不改已保存模型；没配 Key 如实说明看不了图）；技术报错转人话不显示错误码/JSON；设置留空不冲掉已保存 Key/模型；回复不批注式说教。

原生 Win32 程序，32 位，Win7 与 Win11 通用（Win11 上以 32 位运行）。

## 功能
- 双形象聊天窗口：默认小胖（纯白绒毛、原脸粉腮红，素材 `xiaopang.png`，源自当前形象图；应用/安装图标也是小胖），设置里可切换第二形象小白猫，选择存本机配置
- 匿名报到（无开关、无按钮）：首次启动自动向公共 MQTT 中继报到一次，本机 `%APPDATA%\Xiaobai\config.ini` `[stats]` 持久保存随机匿名机器标识、成功后记账去重，同一机器只报到一次；主题 `xiaobai/v1/stats-heartbeat`（与安卓一致），JSON 含 `id_hash`（`xiaobai-stats-v1|`+随机标识的 SHA-256 前 16 字节）、`os=windows`、`ver`、`ts`（毫秒），另以保留消息发子主题 `xiaobai/v1/stats-heartbeat/<id_hash>`，不含个人信息；极简 MQTT 3.1.1 QoS0（Winsock+BCrypt，Win7 可用）
- 设置里填硅基流动 API Key（只存本机 `%APPDATA%\Xiaobai\config.ini`），默认免费模型 Qwen/Qwen2.5-7B-Instruct，WinHTTP 联网对话
- 没配 Key 时本机能力：时间日期、计算、生成 txt/md 文件到「文档\XiaobaiFiles」、能力自检
- 工作时只显示「工作中」+ 进度特效，隐藏具体步骤和链接；生成文件直接落本地，点「打开文件」打开，不给链接

## 构建
- 交叉编译：`zig c++ -target x86-windows-gnu`（或 mingw-w64 i686，见 build.sh），子系统版本 6.01
- 安装包：NSIS `makensis installer.nsi` 生成 xiaobai-windows-setup.exe

## 说明
- Win7 需打过系统更新（UCRT KB2999226，正常 Windows Update 的 Win7 已包含）；Win11 自带。
- 未在真机 Win7/Win11 上验证，交付前已做 PE 头、依赖 DLL 检查。
