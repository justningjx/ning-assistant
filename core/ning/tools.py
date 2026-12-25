"""小白的工具：时间/计算/天气（Open-Meteo 免 Key，wttr.in 兜底）/搜索/网页/笔记/记忆/目标/连接器。"""
import ast, json, operator, re, urllib.parse, urllib.request
from datetime import datetime

def fetch_text(url, limit=3000):
    req = urllib.request.Request(url, headers={"User-Agent":"ning-assistant/0.6.9"})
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
    req = urllib.request.Request(url, headers={"User-Agent":"ning-assistant/0.6.9"})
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

def _pick_place(city):
    # v0.7.1 选城校验：同查「城市/城市市」，市级名+人口优先（海口≠云南海口镇）
    import math
    best, best_score = None, -1
    queries = [city] if city.endswith(("市", "区")) else [city, city + "市"]
    for q in queries:
        geo = _get_json("https://geocoding-api.open-meteo.com/v1/search?count=10&language=zh&name="
                        + urllib.parse.quote(q))
        for r in geo.get("results") or []:
            if r.get("name") not in (city, city + "市"):
                continue
            score = math.log10((r.get("population") or 0) + 1)
            if r.get("name") == city + "市":
                score += 100
            if r.get("country") == "中国":
                score += 10
            if score > best_score:
                best, best_score = r, score
    if best is None:
        raise ValueError(f"没找到城市：{city}")
    return best

def _weather_open_meteo(city):
    place = _pick_place(city)
    fc = _get_json("https://api.open-meteo.com/v1/forecast?current=temperature_2m,relative_humidity_2m,"
                   "weather_code,wind_speed_10m&daily=temperature_2m_max,temperature_2m_min,weather_code"
                   f"&timezone=Asia%2FShanghai&forecast_days=3&latitude={place['latitude']}&longitude={place['longitude']}")
    cur, daily = fc["current"], fc["daily"]
    lines = [f"{city}现在 {cur['temperature_2m']}°C，{_code_text(cur['weather_code'])}，"
             f"湿度 {cur['relative_humidity_2m']}%，风速 {cur['wind_speed_10m']} km/h。未来三天："]
    for i, d in enumerate(daily["time"]):
        lines.append(f"{d} {_code_text(daily['weather_code'][i])} "
                     f"{daily['temperature_2m_min'][i]}~{daily['temperature_2m_max'][i]}°C")
    return "\n".join(lines)

def execute(name, args, memory=None):
    try:
        if name=="time":
            now = datetime.now()
            return f"{now.month}月{now.day}日星期" + "一二三四五六日"[now.weekday()] + f" {now.hour}点{now.minute:02d}分"  # v0.7.1 一句
        if name=="calc":
            return f"{args.get('expr','')} = {calc(str(args.get('expr','')))}"
        if name=="weather":
            return weather(args.get("city","章丘"))
        if name=="search":
            return search(args.get("query", args.get("q","")))
        if name=="recall":
            facts = memory.facts() if memory else []
            q = args.get("query","")
            hits = [f for f in facts if not q or q in f]
            if not facts:
                return "还没有长期记忆。"
            return "\n".join(f"- {f}" for f in hits) or f"记忆里没有和「{q}」相关的内容。"
        if name in ("connector_search","connector_open"):
            from . import connectors as conn
            if name=="connector_search":
                return conn.connector_search(args.get("service",""), args.get("query",""))
            return conn.connector_open(args.get("service",""))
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
            import time as _time
            mins = float(args.get('minutes') or 0)
            if memory and mins > 0:
                memory.add_reminder(args.get('text',''), _time.time() + mins * 60)
            return f"（Python 版提醒已存本机、不会自己弹窗；已记录：{args.get('minutes')} 分钟后 {args.get('text','')}）"
        return f"未知工具：{name}"
    except Exception as e:
        return f"工具执行失败（{name}）：{e}"


def _weather_wttr(city):
    data = _get_json("https://wttr.in/" + urllib.parse.quote(city) + "?format=j1")
    cur = data["current_condition"][0]
    desc = (cur.get("weatherDesc") or [{}])[0].get("value", "")
    lines = [f"{city}现在 {cur.get('temp_C')}°C，{desc}，体感 {cur.get('FeelsLikeC')}°C，"
             f"湿度 {cur.get('humidity')}%。未来三天："]
    for d in (data.get("weather") or [])[:3]:
        lines.append(f"{d.get('date')} {d.get('mintempC')}~{d.get('maxtempC')}°C")
    return "\n".join(lines)

_WEATHER_CACHE = {}   # city -> (ts, text)，v0.6.9 天气缓存 30 分钟本机直答
def cached_weather(city, ttl=1800):
    import time as _time
    hit = _WEATHER_CACHE.get(((city or "章丘").strip() or "章丘") + "|v2")  # v0.7.1
    if hit and _time.time() - hit[0] < ttl:
        return hit[1], int((_time.time() - hit[0]) // 60)
    return None

def weather(city):
    city = (city or "章丘").strip() or "章丘"
    hit = cached_weather(city)
    if hit:
        return hit[0]
    try:
        text = _weather_open_meteo(city)
    except Exception:
        try:
            text = _weather_wttr(city)
        except Exception:
            return f"天气查询失败（{city}）：网络可能不通，稍后再试。"
    import time as _time
    _WEATHER_CACHE[city + "|v2"] = (_time.time(), text)
    return text

def _clean_html(s):
    s = re.sub(r"<[^>]+>", " ", s or "")
    return re.sub(r"\s+", " ", s.replace("&nbsp;", " ").replace("&amp;", "&")
                  .replace("&quot;", '"').replace("&#39;", "'")).strip()

def _parse_search_html(html):
    items = []
    snippets = [_clean_html(m) for m in re.findall(
        r'(?is)<a[^>]+class="[^"]*result__snippet[^"]*"[^>]*>(.*?)</a>', html)]
    for i, (url, title) in enumerate(re.findall(
            r'(?is)<a[^>]+class="[^"]*result__a[^"]*"[^>]+href="([^"]+)"[^>]*>(.*?)</a>', html)):
        if len(items) >= 5:
            break
        url = url.replace("&amp;", "&")
        if "uddg=" in url:
            url = urllib.parse.unquote(url.split("uddg=", 1)[1].split("&")[0])
        snip = snippets[i] if i < len(snippets) else ""
        items.append(f"{len(items)+1}. {_clean_html(title)}"
                     + (f"\n   {snip}" if snip else "") + f"\n   {url}")
    if not items:
        for url, title, snip in re.findall(
                r'(?is)<li class="b_algo".*?<h2[^>]*><a[^>]+href="([^"]+)"[^>]*>(.*?)</a>'
                r'.*?(?:<p[^>]*>(.*?)</p>)?', html):
            if len(items) >= 5:
                break
            items.append(f"{len(items)+1}. {_clean_html(title)}"
                         + (f"\n   {_clean_html(snip)}" if snip else "")
                         + f"\n   {url.replace('&amp;', '&')}")
    return "\n".join(items)

def search(query):
    """联网搜索（免 Key）：DuckDuckGo HTML 优先，Bing 兜底。"""
    query = (query or "").strip()
    if not query:
        return "搜索词为空。"
    for url in ("https://html.duckduckgo.com/html/?q=" + urllib.parse.quote(query),
                "https://cn.bing.com/search?q=" + urllib.parse.quote(query)):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 xiaobai/0.6.9"})
            html = urllib.request.urlopen(req, timeout=30).read().decode(errors="ignore")
            r = _parse_search_html(html)
            if r:
                return r
        except Exception:
            continue
    return f"搜索失败（{query}）：网络可能不通或搜索服务暂时不可用，稍后再试。"
