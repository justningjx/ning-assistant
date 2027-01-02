# 小白 macOS 版

> v0.7.44：版本号与安卓对齐；电脑版没有定时提醒/下方蹦字类提醒，消息都在聊天区呈现。

> v0.7.44：版本号与安卓对齐（此前内部 0.1.0）；新增发图片（缩略图预览+×删除、无注解，当次自动切视觉模型，不改已保存模型；没配 Key 如实说明）；技术报错转人话；回复不批注式说教。

Go 标准库单文件程序（`main.go` + `ui.go`），Linux 交叉编译，零花费。
启动后监听 `127.0.0.1` 随机端口并自动打开浏览器聊天页（本地 Web 界面）。

## 功能（对齐 Windows 版）
- 聊天界面默认形象为小胖（胖胖纯白绒毛、原脸粉腮红，素材 `assets/xiaopang.png`，源自 ~/workspace/avatars/ 当前形象图；应用图标也是小胖），设置里可切换第二形象小白猫（`assets/xiaocat.png`，与 Windows/官网同源），选择存本机配置
- 设置填硅基流动 API Key，只存本机
  `~/Library/Application Support/Xiaobai/config.json`（0600），程序内无 Key；
  默认免费模型 Qwen/Qwen2.5-7B-Instruct，联网对话走
  `https://api.siliconflow.cn/v1/chat/completions`
- 没 Key 本机能力：时间日期、算数、生成 txt/md 文件到
  `~/Documents/XiaobaiFiles`、说「你能干什么」自检
- 工作时只显示「工作中」+ 省略号动画，隐藏具体步骤；生成文件直接落本地，
  点「打开文件」用系统默认应用打开，不给链接
- 匿名报到（无开关、无按钮）：首次启动自动向公共 MQTT 中继
  （broker.emqx.io / test.mosquitto.org / broker.hivemq.com，1883，极简 MQTT 3.1.1 QoS0 实现）
  报到一次，本机持久保存随机匿名机器标识、成功后记账去重，同一机器只报到一次；
  主题 `xiaobai/v1/stats-heartbeat`（与安卓一致），JSON 含 `id_hash`
  （`xiaobai-stats-v1|`+随机标识的 SHA-256 前 16 字节）、`os=macos`、`ver`、`ts`（毫秒），
  另以保留消息发子主题 `xiaobai/v1/stats-heartbeat/<id_hash>`，不含个人信息
- 本地服务只绑 127.0.0.1 且带随机 token，局域网/外网访问不到

## 构建
需要 Go 1.23+；可选 rcodesign（ad-hoc 签名，Apple Silicon 必需）、
genisoimage（生成 dmg 镜像）。

```bash
export PATH=$PATH:/path/to/go/bin:/path/to/rcodesign-dir
bash build.sh
```

产物在 `dist/`：
- `Xiaobai.app`：arm64 + amd64 通用（fat）二进制，脚本内 Python 合并，等价 `lipo -create`
- `xiaobai-macos.app.zip`：app + 使用说明.txt
- `xiaobai-macos.dmg`（装了 genisoimage 时）：ISO9660/HFS 混合镜像。
  注意这不是苹果 UDIF 压缩 dmg；macOS 能否直接挂载未真机验证，
  所以同时交付 zip 兜底。

## 签名与 Gatekeeper
零花费无开发者证书，只做 ad-hoc 签名（rcodesign），未公证。
首次打开需右键 → 打开绕过 Gatekeeper；若提示「已损坏」执行
`xattr -dr com.apple.quarantine /Applications/Xiaobai.app`。详见 `使用说明.txt`。

## 验证状态
- Linux 上交叉编译成功，`file` 核对双架构 Mach-O；同一源码 Linux 版实跑
  自检/算数/时间/生成文件/设置接口。
- 未在真机 Mac 上验证：浏览器自动打开、Gatekeeper 流程、dmg 挂载、
  硅基流动联网对话（无 Key 未测）、MQTT 心跳实际送达均未实测。
