# Python 核心（v0.2.0）

零依赖（仅标准库）。与安卓版同构：多伙伴各选模型、Agent 工具循环、选项按钮协议、
长期记忆、目标、晨间简报、流水线协作与圆桌讨论。

在 `core/` 目录下：

```bash
python3 -m ning.cli partners
python3 -m ning.cli add 小红 --emoji 🌸 --role 小红书运营 --provider siliconflow
python3 -m ning.cli chat 小白 "记住我住在章丘，喜欢摄影"
python3 -m ning.cli chat 小白 "章丘天气怎么样"     # 自动调用天气工具
python3 -m ning.cli memory                          # 查看长期记忆
python3 -m ning.cli goals "用手机拍好风景和城市"      # 新建目标；无参数查看
python3 -m ning.cli briefing                        # 生成晨间简报
python3 -m ning.cli collab "写一篇章丘古城小红书文案" --with 策划师,写手,审校
python3 -m unittest discover -s tests -v
```

工具协议：模型输出 `[[TOOL: 工具名 {"参数":"值"}]]` 触发工具（time/calc/weather/fetch/note/notes/remember/goal），
输出 `[[OPTIONS: 甲 | 乙]]` 给出选项按钮。没配 Key 时把伙伴 provider 改为 `mock` 可离线体验全流程。

Key 通过环境变量传入，见根目录 `.env.example`。

## v0.3.0 新增：伙伴互联 / 协作项目 / 点子 / 动态

- `ning.social.GroupChat`：伙伴群聊，轮流发言、互相回应、@点名接力
- `ning.social.Project` + `run_project`：协作项目，pipeline / roundtable / group 三种模式
- `ning.social.generate_ideas` / `idea_to_project`：点子生成与一键变项目
- `ning.social.SocialStore`：项目/点子/动态本地 JSON 存储
- CLI：`group` / `project` / `ideas` / `feed` 命令
