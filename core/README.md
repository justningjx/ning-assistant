# Python 核心（v0.6.1）

零依赖（仅标准库）。与安卓版同构：**单一助手「小白」**——名字与性格固定
（温暖、能干），可自由选择的只有免费服务商与模型。Agent 工具循环、选项
按钮协议、长期记忆、目标、侧聊、空间/资源、点子、动态、晨间简报、
10 个平台连接器。

在 `core/` 目录下：

```bash
python3 -m ning.cli --provider mock chat "记住我住在章丘，喜欢摄影"
python3 -m ning.cli --provider mock chat "章丘天气怎么样"   # 自动调用天气工具
python3 -m ning.cli side-chats "摄影练习"                   # 新建侧聊，记下返回的 id
python3 -m ning.cli --provider mock chat --conversation <侧聊id> "今天拍什么好"
python3 -m ning.cli memory                                  # 查看长期记忆
python3 -m ning.cli goals "用手机拍好风景和城市"            # 新建目标；无参数查看
python3 -m ning.cli --provider mock ideas                   # 结合目标/记忆出点子
python3 -m ning.cli feed                                    # 查看动态
python3 -m ning.cli --provider mock briefing                # 生成晨间简报
python3 -m ning.cli connectors                              # 10 个平台连接器
python3 -m ning.cli connectors 淘宝 --search 章丘铁锅       # 官方搜索链接
python3 -m unittest discover -s tests -v
```

模型选择（优先级从高到低）：`--provider/--model` 参数（命令前后均可）>
环境变量 `NING_PROVIDER`/`NING_MODEL` > 配置文件（`--config` 或
`NING_ASSISTANT`，格式见 `../config/assistant.example.json`）> 默认
`gemini/gemini-2.0-flash`。免费预设见 `ning/providers.py`
（gemini / groq / openrouter / siliconflow / ollama / mock）。
没配 Key 时用 `--provider mock` 可离线体验全流程。

Key 通过环境变量传入，见根目录 `.env.example`。

## 模块

- `ning.assistant.Assistant`：小白的配置（provider+model 可选，性格固定），
  `load_assistant()` 按上面的优先级解析，`client(api_keys)` 给出聊天客户端
- `ning.agent.run_agent(assistant, ...)`：工具循环 + 选项协议；
  `conversation_id` 区分主聊天（`main`）与侧聊
- `ning.memory.Memory`：SQLite 存会话（主聊天/侧聊）、长期记忆、目标、
  笔记、空间与资源
- `ning.ideas.generate_ideas(assistant, ...)` / `IdeasStore`：点子生成与
  点子/动态存储；点子可一键变侧聊（`idea_to_side_chat`）或目标
- `ning.briefing.generate_briefing(assistant, ...)`：晨间简报
- `ning.connectors`：微信/淘宝/京东/美团/支付宝/小红书/抖音/快手/微博/
  汽水音乐，官方网页登录 + 深链 + 搜索链接，不收集密码
- `ning.providers`：免费服务商预设（全部 OpenAI 兼容接口）与统一客户端
- `ning.tools`：time/calc/weather/fetch/note/notes/remember/goal

工具协议：模型输出 `[[TOOL: 工具名 {"参数":"值"}]]` 触发工具，
输出 `[[OPTIONS: 甲 | 乙]]` 给出选项按钮。
