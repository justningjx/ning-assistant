# Python 核心

零依赖（仅标准库）。在 `core/` 目录下：

```bash
python3 -m ning.cli partners
python3 -m ning.cli add 小红 --emoji 🌸 --role 小红书运营 --provider siliconflow
python3 -m ning.cli chat 小宁 "帮我想个周末计划"
python3 -m ning.cli collab "写一篇章丘古城小红书文案" --with 策划师,写手,审校
python3 -m unittest discover -s tests -v
```

Key 通过环境变量传入，见根目录 `.env.example`。
