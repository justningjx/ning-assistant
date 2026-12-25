"""连接器注册表（v0.7.3 分类版）：来自你的设备（置顶，安卓/iOS/鸿蒙端）/精选/效率/购物/
旅行/社交/健康/商业/美食/创意/开发者/财务/家居/办事/娱乐，国内常用软件为主。

直连方式（与安卓版一致，诚实说明）：个人账号大多没有开放 API，
采用官方网页登录（用户自己登录）+ 原生 App 深链 + 官方搜索链接。
不收集密码、不绕过登录/验证码；发布/下单/付款由用户在平台内确认。
"""
from __future__ import annotations
from dataclasses import dataclass
from urllib.parse import quote

CATEGORIES = ["来自你的设备", "精选", "效率", "购物", "旅行", "社交", "健康", "商业",
              "美食", "创意", "开发者", "财务", "家居", "办事", "娱乐"]


@dataclass
class Connector:
    id: str; name: str; icon: str; desc: str
    login_url: str; home_url: str; search_url: str; package: str
    api_note: str = ""; api_url: str = ""; category: str = ""; featured: bool = False

    def search_link(self, query):
        return self.search_url.replace("{q}", quote(query))


CONNECTORS = {c.id: c for c in [
    Connector('feishu', '飞书', "", '消息、文档、会议',
              'https://www.feishu.cn/', 'https://www.feishu.cn/',
              'https://www.feishu.cn/', 'com.ss.android.lark', category='效率', featured=False),
    Connector('dingtalk', '钉钉', "", '消息、考勤、会议',
              'https://www.dingtalk.com/', 'https://www.dingtalk.com/',
              'https://www.dingtalk.com/', 'com.alibaba.android.rimet', category='效率', featured=False),
    Connector('wecom', '企业微信', "", '工作消息、客户联系',
              'https://work.weixin.qq.com/', 'https://work.weixin.qq.com/',
              'https://work.weixin.qq.com/', 'com.tencent.wework', category='效率', featured=False),
    Connector('tencent_meeting', '腾讯会议', "", '开会、入会',
              'https://meeting.tencent.com/', 'https://meeting.tencent.com/',
              'https://meeting.tencent.com/', 'com.tencent.wemeet.app', category='效率', featured=False),
    Connector('wps', 'WPS Office', "", '看文档、改表格',
              'https://www.wps.cn/', 'https://www.wps.cn/',
              'https://www.wps.cn/', 'cn.wps.moffice_eng', category='效率', featured=False),
    Connector('baidu_netdisk', '百度网盘', "", '文件、照片备份',
              'https://pan.baidu.com/', 'https://pan.baidu.com/',
              'https://pan.baidu.com/', 'com.baidu.netdisk', category='效率', featured=False),
    Connector('taobao', '淘宝', "", '搜商品、看订单（下单付款在淘宝内确认）',
              'https://www.taobao.com/', 'https://www.taobao.com/',
              'https://s.taobao.com/search?q={q}', 'com.taobao.taobao', category='购物', featured=True),
    Connector('jd', '京东', "", '搜商品、比价、看订单（下单付款在京东内确认）',
              'https://www.jd.com/', 'https://www.jd.com/',
              'https://search.jd.com/Search?keyword={q}', 'com.jingdong.app.mall', category='购物', featured=True),
    Connector('pinduoduo', '拼多多', "", '搜商品、拼单（下单付款在拼多多内确认）',
              'https://www.pinduoduo.com/', 'https://www.pinduoduo.com/',
              'https://www.pinduoduo.com/', 'com.xunmeng.pinduoduo', category='购物', featured=False),
    Connector('xianyu', '闲鱼', "", '二手买卖（交易在闲鱼内确认）',
              'https://www.goofish.com/', 'https://www.goofish.com/',
              'https://www.goofish.com/search?q={q}', 'com.taobao.idlefish', category='购物', featured=False),
    Connector('vipshop', '唯品会', "", '品牌特卖（下单付款在唯品会内确认）',
              'https://www.vip.com/', 'https://www.vip.com/',
              'https://category.vip.com/suggest.php?keyword={q}', 'com.achievo.vipshop', category='购物', featured=False),
    Connector('suning', '苏宁易购', "", '家电数码（下单付款在苏宁内确认）',
              'https://www.suning.com/', 'https://www.suning.com/',
              'https://search.suning.com/{q}/', 'com.suning.mobile.ebuy', category='购物', featured=False),
    Connector('amap', '高德地图', "", '导航、查路线、找地点',
              'https://www.amap.com/', 'https://www.amap.com/',
              'https://www.amap.com/search?query={q}', 'com.autonavi.minimap', category='旅行', featured=True),
    Connector('baidu_map', '百度地图', "", '导航、查路线',
              'https://map.baidu.com/', 'https://map.baidu.com/',
              'https://map.baidu.com/search/{q}', 'com.baidu.BaiduMap', category='旅行', featured=False),
    Connector('rail12306', '铁路12306', "", '查火车票（购票付款在12306内确认）',
              'https://www.12306.cn/', 'https://www.12306.cn/',
              'https://www.12306.cn/', 'com.MobileTicket', category='旅行', featured=True),
    Connector('ctrip', '携程旅行', "", '机票酒店火车票（预订付款在携程内确认）',
              'https://www.ctrip.com/', 'https://www.ctrip.com/',
              'https://www.ctrip.com/', 'ctrip.android.view', category='旅行', featured=False),
    Connector('qunar', '去哪儿旅行', "", '机票酒店比价',
              'https://www.qunar.com/', 'https://www.qunar.com/',
              'https://www.qunar.com/', 'com.Qunar', category='旅行', featured=False),
    Connector('fliggy', '飞猪旅行', "", '机票酒店门票',
              'https://www.fliggy.com/', 'https://www.fliggy.com/',
              'https://www.fliggy.com/', 'com.taobao.trip', category='旅行', featured=False),
    Connector('didi', '滴滴出行', "", '打车（叫车付款在滴滴内确认）',
              'https://www.didiglobal.com/', 'https://www.didiglobal.com/',
              'https://www.didiglobal.com/', 'com.sdu.didi.psnger', category='旅行', featured=False),
    Connector('hellobike', '哈啰出行', "", '共享单车、电动车',
              'https://www.hellobike.com/', 'https://www.hellobike.com/',
              'https://www.hellobike.com/', 'com.jingyao.easybike', category='旅行', featured=False),
    Connector('wechat', '微信', "", '打开微信、分享内容到微信',
              'https://mp.weixin.qq.com/', 'https://mp.weixin.qq.com/',
              'https://mp.weixin.qq.com/', 'com.tencent.mm', category='社交', featured=True),
    Connector('qq', 'QQ', "", '聊天、QQ空间',
              'https://im.qq.com/', 'https://im.qq.com/',
              'https://im.qq.com/', 'com.tencent.mobileqq', category='社交', featured=False),
    Connector('xiaohongshu', '小红书', "", '看笔记、发笔记（创作平台）',
              'https://www.xiaohongshu.com/', 'https://www.xiaohongshu.com/',
              'https://www.xiaohongshu.com/search_result?keyword={q}', 'com.xingin.xhs', category='社交', featured=True),
    Connector('douyin', '抖音', "", '看视频、搜内容（发布在抖音内确认）',
              'https://www.douyin.com/', 'https://www.douyin.com/',
              'https://www.douyin.com/search/{q}', 'com.ss.android.ugc.aweme', category='社交', featured=True),
    Connector('kuaishou', '快手', "", '看视频、搜内容（发布在快手内确认）',
              'https://www.kuaishou.com/', 'https://www.kuaishou.com/',
              'https://www.kuaishou.com/search/video?searchKey={q}', 'com.smile.gifmaker', category='社交', featured=False),
    Connector('weibo', '微博', "", '看热搜、发微博',
              'https://weibo.com/', 'https://weibo.com/',
              'https://s.weibo.com/weibo?q={q}', 'com.sina.weibo', category='社交', featured=False),
    Connector('zhihu', '知乎', "", '看回答、搜问题',
              'https://www.zhihu.com/', 'https://www.zhihu.com/',
              'https://www.zhihu.com/search?q={q}', 'com.zhihu.android', category='社交', featured=False),
    Connector('douban', '豆瓣', "", '电影书评、小组',
              'https://www.douban.com/', 'https://www.douban.com/',
              'https://www.douban.com/search?q={q}', 'com.douban.frodo', category='社交', featured=False),
    Connector('keep', 'Keep', "", '健身课程、跑步记录',
              'https://www.gotokeep.com/', 'https://www.gotokeep.com/',
              'https://www.gotokeep.com/', 'com.gotokeep.keep', category='健康', featured=False),
    Connector('boohee', '薄荷健康', "", '查食物热量、减重记录',
              'https://www.boohee.com/', 'https://www.boohee.com/',
              'https://www.boohee.com/', 'com.boohee.one', category='健康', featured=False),
    Connector('haodf', '好大夫在线', "", '查医生、问诊（就医请遵医嘱）',
              'https://www.haodf.com/', 'https://www.haodf.com/',
              'https://www.haodf.com/', 'com.haodf.android', category='健康', featured=False),
    Connector('alibaba1688', '1688', "", '批发进货（下单付款在1688内确认）',
              'https://www.1688.com/', 'https://www.1688.com/',
              'https://s.1688.com/selloffer/offer_search.htm?keywords={q}', 'com.alibaba.wireless', category='商业', featured=False),
    Connector('boss', 'BOSS直聘', "", '找工作、招人',
              'https://www.zhipin.com/', 'https://www.zhipin.com/',
              'https://www.zhipin.com/web/geek/job?query={q}', 'com.hpbr.bosszhipin', category='商业', featured=False),
    Connector('qichacha', '企查查', "", '查企业信息',
              'https://www.qcc.com/', 'https://www.qcc.com/',
              'https://www.qcc.com/web/search?key={q}', 'com.android.qcc', category='商业', featured=False),
    Connector('meituan', '美团', "", '搜美食/外卖/团购（下单付款在美团内确认）',
              'https://www.meituan.com/', 'https://www.meituan.com/',
              'https://www.meituan.com/s/{q}/', 'com.sankuai.meituan', category='美食', featured=True),
    Connector('eleme', '饿了么', "", '点外卖（下单付款在饿了么内确认）',
              'https://www.ele.me/', 'https://www.ele.me/',
              'https://www.ele.me/', 'me.ele', category='美食', featured=False),
    Connector('dianping', '大众点评', "", '找餐厅、看评价',
              'https://www.dianping.com/', 'https://www.dianping.com/',
              'https://www.dianping.com/search/keyword/0/0_{q}', 'com.dianping.v1', category='美食', featured=False),
    Connector('xiachufang', '下厨房', "", '搜菜谱、学做菜',
              'https://www.xiachufang.com/', 'https://www.xiachufang.com/',
              'https://www.xiachufang.com/search/?keyword={q}', 'com.xiachufang', category='美食', featured=False),
    Connector('jianying', '剪映', "", '剪视频、做字幕',
              'https://www.capcut.cn/', 'https://www.capcut.cn/',
              'https://www.capcut.cn/', 'com.lemon.lv', category='创意', featured=False),
    Connector('xingtu', '醒图', "", '修图、滤镜',
              'https://www.xingtu.com/', 'https://www.xingtu.com/',
              'https://www.xingtu.com/', 'com.xt.retouch', category='创意', featured=False),
    Connector('meitu', '美图秀秀', "", '修图、拼图',
              'https://www.meitu.com/', 'https://www.meitu.com/',
              'https://www.meitu.com/', 'com.mt.mtxx.mtxx', category='创意', featured=False),
    Connector('gaoding', '稿定设计', "", '做海报、封面图',
              'https://www.gaoding.com/', 'https://www.gaoding.com/',
              'https://www.gaoding.com/', 'com.gaoding.design', category='创意', featured=False),
    Connector('github', 'GitHub', "", '看代码、仓库',
              'https://github.com/', 'https://github.com/',
              'https://github.com/search?q={q}', 'com.github.android', category='开发者', featured=False),
    Connector('gitee', 'Gitee码云', "", '国内代码托管',
              'https://gitee.com/', 'https://gitee.com/',
              'https://gitee.com/search?q={q}', 'com.oschina.gitapp', category='开发者', featured=False),
    Connector('csdn', 'CSDN', "", '技术博客、问答',
              'https://www.csdn.net/', 'https://www.csdn.net/',
              'https://so.csdn.net/so/search?q={q}', 'net.csdn.csdnplus', category='开发者', featured=False),
    Connector('juejin', '掘金', "", '技术文章',
              'https://juejin.cn/', 'https://juejin.cn/',
              'https://juejin.cn/search?query={q}', 'com.daimajia.gold', category='开发者', featured=False),
    Connector('alipay', '支付宝', "", '打开支付宝（付款永远由你本人确认）',
              'https://www.alipay.com/', 'https://www.alipay.com/',
              'https://www.alipay.com/', 'com.eg.android.AlipayGphone', category='财务', featured=True),
    Connector('unionpay', '云闪付', "", '银行卡、支付（付款由你本人确认）',
              'https://www.unionpay.com/', 'https://www.unionpay.com/',
              'https://www.unionpay.com/', 'com.unionpay', category='财务', featured=False),
    Connector('tonghuashun', '同花顺', "", '看行情（交易在券商内确认）',
              'https://www.10jqka.com.cn/', 'https://www.10jqka.com.cn/',
              'https://www.10jqka.com.cn/', 'com.hexin.plat.android', category='财务', featured=False),
    Connector('eastmoney', '东方财富', "", '财经资讯、行情',
              'https://www.eastmoney.com/', 'https://www.eastmoney.com/',
              'https://so.eastmoney.com/web/s?keyword={q}', 'com.eastmoney.android.berlin', category='财务', featured=False),
    Connector('mijia', '米家', "", '小米智能家居',
              'https://home.mi.com/', 'https://home.mi.com/',
              'https://home.mi.com/', 'com.xiaomi.smarthome', category='家居', featured=False),
    Connector('huawei_smartlife', '华为智慧生活', "", '华为智能家居',
              'https://consumer.huawei.com/cn/', 'https://consumer.huawei.com/cn/',
              'https://consumer.huawei.com/cn/', 'com.huawei.smarthome', category='家居', featured=False),
    Connector('tmall_genie', '天猫精灵', "", '智能音箱、家居控制',
              'https://www.tmall.com/', 'https://www.tmall.com/',
              'https://www.tmall.com/', 'com.alibaba.ailabs.tg', category='家居', featured=False),
    Connector('gov', '国家政务服务平台', "", '政务办事、证件',
              'https://gjzwfw.www.gov.cn/', 'https://gjzwfw.www.gov.cn/',
              'https://gjzwfw.www.gov.cn/', '', category='办事', featured=False),
    Connector('traffic12123', '交管12123', "", '查违章、驾照',
              'https://www.122.gov.cn/', 'https://www.122.gov.cn/',
              'https://www.122.gov.cn/', 'com.tmri.app.main', category='办事', featured=False),
    Connector('tax', '个人所得税', "", '个税申报、退税',
              'https://etax.chinatax.gov.cn/', 'https://etax.chinatax.gov.cn/',
              'https://etax.chinatax.gov.cn/', 'cn.gov.tax.its', category='办事', featured=False),
    Connector('china_mobile', '中国移动', "", '查话费、办业务',
              'https://www.10086.cn/', 'https://www.10086.cn/',
              'https://www.10086.cn/', 'com.greenpoint.android.mc10086.activity', category='办事', featured=False),
    Connector('bilibili', '哔哩哔哩', "", '看视频、追番',
              'https://www.bilibili.com/', 'https://www.bilibili.com/',
              'https://search.bilibili.com/all?keyword={q}', 'tv.danmaku.bili', category='娱乐', featured=True),
    Connector('qishui', '汽水音乐', "", '听歌、搜歌',
              'https://www.qishui.com/', 'https://www.qishui.com/',
              'https://www.qishui.com/search?keyword={q}', 'com.luna.music', category='娱乐', featured=False),
    Connector('netease_music', '网易云音乐', "", '听歌、歌单',
              'https://music.163.com/', 'https://music.163.com/',
              'https://music.163.com/#/search/m/?s={q}', 'com.netease.cloudmusic', category='娱乐', featured=False),
    Connector('qqmusic', 'QQ音乐', "", '听歌、歌单',
              'https://y.qq.com/', 'https://y.qq.com/',
              'https://y.qq.com/', 'com.tencent.qqmusic', category='娱乐', featured=False),
    Connector('tencent_video', '腾讯视频', "", '看剧、看电影',
              'https://v.qq.com/', 'https://v.qq.com/',
              'https://v.qq.com/x/search/?q={q}', 'com.tencent.qqlive', category='娱乐', featured=False),
    Connector('iqiyi', '爱奇艺', "", '看剧、看电影',
              'https://www.iqiyi.com/', 'https://www.iqiyi.com/',
              'https://so.iqiyi.com/so/q_{q}', 'com.qiyi.video', category='娱乐', featured=False),
    Connector('youku', '优酷', "", '看剧、看电影',
              'https://www.youku.com/', 'https://www.youku.com/',
              'https://so.youku.com/search_video/q_{q}', 'com.youku.phone', category='娱乐', featured=False),
    Connector('mgtv', '芒果TV', "", '综艺、电视剧',
              'https://www.mgtv.com/', 'https://www.mgtv.com/',
              'https://so.mgtv.com/so/k-{q}', 'com.hunantv.imgo.activity', category='娱乐', featured=False),
]}


def by_name(name):
    if not name:
        return None
    name = name.strip()
    for c in CONNECTORS.values():
        if c.name == name or c.id == name:
            return c
    return None


def in_category(cat):
    if cat == "精选":
        return [c for c in CONNECTORS.values() if c.featured]
    return [c for c in CONNECTORS.values() if c.category == cat]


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
