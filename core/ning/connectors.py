"""连接器注册表：微信/淘宝/京东/美团/支付宝/小红书/抖音/快手/微博/汽水音乐。

直连方式（与安卓版一致，诚实说明）：个人账号大多没有开放 API，
采用官方网页登录（用户自己登录）+ 原生 App 深链 + 官方搜索链接。
不收集密码、不绕过登录/验证码；发布/下单/付款由用户在平台内确认。
"""
from __future__ import annotations
from dataclasses import dataclass
from urllib.parse import quote


@dataclass
class Connector:
    id: str; name: str; icon: str; desc: str
    login_url: str; home_url: str; search_url: str; package: str
    api_note: str = ""; api_url: str = ""

    def search_link(self, query):
        return self.search_url.replace("{q}", quote(query))


CONNECTORS = {c.id: c for c in [
    Connector("wechat", "微信", "💬", "打开微信、分享内容到微信",
              "https://mp.weixin.qq.com/", "https://mp.weixin.qq.com/",
              "https://mp.weixin.qq.com/", "com.tencent.mm",
              "个人微信无开放 API；公众号/小程序可在微信开放平台申请 AppID",
              "https://developers.weixin.qq.com/"),
    Connector("taobao", "淘宝", "🛍️", "搜商品、看订单（下单付款在淘宝内确认）",
              "https://login.taobao.com/", "https://www.taobao.com/",
              "https://s.taobao.com/search?q={q}", "com.taobao.taobao",
              "淘宝开放平台可申请 AppKey", "https://open.taobao.com/"),
    Connector("jd", "京东", "🐶", "搜商品、比价、看订单（下单付款在京东内确认）",
              "https://passport.jd.com/new/login.aspx", "https://www.jd.com/",
              "https://search.jd.com/Search?keyword={q}", "com.jingdong.app.mall",
              "京东开放平台可申请 AppKey", "https://jos.jd.com/"),
    Connector("meituan", "美团", "🍔", "搜美食/外卖/团购（下单付款在美团内确认）",
              "https://passport.meituan.com/account/unitivelogin", "https://www.meituan.com/",
              "https://www.meituan.com/s/{q}/", "com.sankuai.meituan",
              "美团开放平台面向商家，个人账号无 API", "https://developer.meituan.com/"),
    Connector("alipay", "支付宝", "💙", "打开支付宝（付款永远由你本人确认）",
              "https://auth.alipay.com/login/index.htm", "https://www.alipay.com/",
              "https://www.alipay.com/", "com.eg.android.AlipayGphone",
              "支付宝开放平台可申请 AppID", "https://open.alipay.com/"),
    Connector("xiaohongshu", "小红书", "📕", "看笔记、发笔记（创作平台）",
              "https://creator.xiaohongshu.com/login", "https://www.xiaohongshu.com/",
              "https://www.xiaohongshu.com/search_result?keyword={q}", "com.xingin.xhs",
              "个人账号无开放 API；创作平台网页登录即可发布",
              "https://creator.xiaohongshu.com/"),
    Connector("douyin", "抖音", "🎵", "看视频、搜内容（发布在抖音内确认）",
              "https://www.douyin.com/", "https://www.douyin.com/",
              "https://www.douyin.com/search/{q}", "com.ss.android.ugc.aweme",
              "抖音开放平台可申请应用（需审核）", "https://developer.open-douyin.com/"),
    Connector("kuaishou", "快手", "📹", "看视频、搜内容（发布在快手内确认）",
              "https://www.kuaishou.com/", "https://www.kuaishou.com/",
              "https://www.kuaishou.com/search/video?searchKey={q}", "com.smile.gifmaker",
              "快手开放平台可申请应用（需审核）", "https://open.kuaishou.com/"),
    Connector("weibo", "微博", "👁️", "看热搜、发微博",
              "https://weibo.com/login.php", "https://weibo.com/",
              "https://s.weibo.com/weibo?q={q}", "com.sina.weibo",
              "微博开放平台可申请 AppKey", "https://open.weibo.com/"),
    Connector("qishui", "汽水音乐", "🥤", "听歌、搜歌",
              "https://www.qishui.com/", "https://www.qishui.com/",
              "https://www.qishui.com/search?keyword={q}", "com.luna.music",
              "汽水音乐暂无个人开放 API，网页/App 直连", "https://www.qishui.com/"),
]}


def by_name(name):
    if not name:
        return None
    name = name.strip()
    for c in CONNECTORS.values():
        if c.name == name or c.id == name:
            return c
    return None


def connector_search(service, query):
    """小白的工具：生成官方搜索链接（用户点开，登录/下单/付款在平台内确认）。"""
    c = by_name(service)
    if c is None:
        return "没有这个连接器。可选：" + "、".join(x.name for x in CONNECTORS.values()) + "。"
    return (f"已为你在{c.name}搜索「{query}」，点链接打开（登录/下单/付款请在平台内确认）：\n"
            f"[在{c.name}打开搜索]({c.search_link(query)})")


def connector_open(service):
    c = by_name(service)
    if c is None:
        return "没有这个连接器。可选：" + "、".join(x.name for x in CONNECTORS.values()) + "。"
    return f"点链接打开{c.name}：\n[打开{c.name}]({c.home_url})"
