"""小工具：抓网页文本、读写文件（伙伴协作时可用）。"""
import re, urllib.request
def fetch_text(url, limit=4000):
    req = urllib.request.Request(url, headers={"User-Agent":"ning-assistant/0.1"})
    html = urllib.request.urlopen(req, timeout=30).read().decode(errors="ignore")
    text = re.sub(r"<(script|style)[^>]*>.*?</\1>","",html,flags=re.S|re.I)
    text = re.sub(r"<[^>]+>"," ",text)
    return re.sub(r"\s+"," ",text).strip()[:limit]
def read_file(path): return open(path, encoding="utf-8").read()
def write_file(path, content):
    open(path,"w",encoding="utf-8").write(content); return f"已写入 {path}"
