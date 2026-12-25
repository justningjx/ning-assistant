"""小白的工具：时间/计算/天气（Open-Meteo 免 Key）/网页/笔记/记忆/目标。"""
import ast, json, operator, re, urllib.parse, urllib.request
from datetime import datetime

def fetch_text(url, limit=3000):
    req = urllib.request.Request(url, headers={"User-Agent":"ning-assistant/0.4"})
    html = urllib.request.urlopen(req, timeout=30).read().decode(errors="ignore")
    text = re.sub(r"<(script|style)[^>]*>.*?</\1>","",html,flags=re.S|re.I)
    text = re.sub(r"<[^>]+>"," ",text)
    return re.sub(r"\s+"," ",text).strip()[:limit]
def read_file(path): return open(path, encoding="utf-8").read()
def write_file(path, content):
    open(path,"w",encoding="utf-8").write(content); return f"已写入 {path}"

_OPS = {ast.Add:operator.add, ast.Sub:operator.sub, ast.Mult:operator.mul,
        ast.Div:operator.truediv, ast.USub:operator.neg, ast.Mod:operator.mod}
def calc(expr):
    def ev(node):
        if isinstance(node, ast.Expression): return ev(node.body)
        if isinstance(node, ast.Constant) and isinstance(node.value,(int,float)): return node.value
        if isinstance(node, ast.BinOp) and type(node.op) in _OPS:
            return _OPS[type(node.op)](ev(node.left), ev(node.right))
        if isinstance(node, ast.UnaryOp) and type(node.op) in _OPS:
            return _OPS[type(node.op)](ev(node.operand))
        raise ValueError("表达式有误")
    v = ev(ast.parse(expr.replace("×","*").replace("÷","/"), mode="eval"))
    return int(v) if float(v).is_integer() else v

def _get_json(url):
    req = urllib.request.Request(url, headers={"User-Agent":"ning-assistant/0.4"})
    return json.loads(urllib.request.urlopen(req, timeout=30).read().decode())

def _code_text(code):
    if code==0: return "晴"
    if code<=2: return "多云"
    if code==3: return "阴"
    if code in (45,48): return "雾"
    if 51<=code<=57: return "毛毛雨"
    if 61<=code<=67: return "雨"
    if 71<=code<=77: return "雪"
    if 80<=code<=82: return "阵雨"
    if code>=95: return "雷阵雨"
    return f"天气代码{code}"

def weather(city):
    geo = _get_json("https://geocoding-api.open-meteo.com/v1/search?count=1&language=zh&name="
                    + urllib.parse.quote(city))
    results = geo.get("results") or []
    if not results: return f"没找到城市：{city}"
    place = results[0]
    fc = _get_json("https://api.open-meteo.com/v1/forecast?current=temperature_2m,relative_humidity_2m,"
                   "weather_code,wind_speed_10m&daily=temperature_2m_max,temperature_2m_min,weather_code"
                   f"&timezone=Asia%2FShanghai&forecast_days=3&latitude={place['latitude']}&longitude={place['longitude']}")
    cur, daily = fc["current"], fc["daily"]
    lines = [f"{place.get('name',city)}现在 {cur['temperature_2m']}°C，{_code_text(cur['weather_code'])}，"
             f"湿度 {cur['relative_humidity_2m']}%，风速 {cur['wind_speed_10m']} km/h。未来三天："]
    for i, d in enumerate(daily["time"]):
        lines.append(f"{d} {_code_text(daily['weather_code'][i])} "
                     f"{daily['temperature_2m_min'][i]}~{daily['temperature_2m_max'][i]}°C")
    return "\n".join(lines)

def execute(name, args, memory=None):
    try:
        if name=="time":
            return datetime.now().strftime("%Y年%m月%d日 %H:%M")
        if name=="calc":
            return f"{args.get('expr','')} = {calc(str(args.get('expr','')))}"
        if name=="weather":
            return weather(args.get("city","北京"))
        if name=="fetch":
            return fetch_text(args.get("url",""))
        if name=="note":
            if memory: memory.add_note(args.get("text",""))
            return "已记下笔记：" + args.get("text","")
        if name=="notes":
            ns = memory.notes() if memory else []
            return "\n".join(f"{i+1}. {n}" for i,n in enumerate(ns)) or "还没有笔记。"
        if name=="remember":
            if memory: memory.remember_fact(args.get("text",""))
            return "已记住：" + args.get("text","")
        if name=="goal":
            if memory: memory.add_goal(args.get("title",""))
            return "已创建目标：" + args.get("title","")
        if name=="remind":
            return f"（Python 版提醒需配合系统定时；已记录：{args.get('minutes')} 分钟后 {args.get('text','')}）"
        return f"未知工具：{name}"
    except Exception as e:
        return f"工具执行失败（{name}）：{e}"
