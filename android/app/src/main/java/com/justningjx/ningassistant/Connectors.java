package com.justningjx.ningassistant;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/**
 * 连接器注册表（v0.7.3 分类版）：按「来自你的设备（置顶）/ 精选 / 效率 / 购物 / 旅行 /
 * 社交 / 健康 / 商业 / 美食 / 创意 / 开发者 / 财务 / 家居 / 办事 / 娱乐」分类，
 * 国内常用软件为主（微信/淘宝/京东/美团/支付宝/小红书/抖音/快手/微博/汽水音乐
 * + 高德/百度地图/12306/携程/滴滴/拼多多/B站/知乎/网易云/QQ音乐等）。
 *
 * 直连方式（诚实说明）：这些平台的个人账号大多没有开放 API，
 * 因此采用「官方网页 WebView 登录（用户自己登录，会话 Cookie 只存手机本地）
 * + 原生 App 深链跳转 + 官方搜索链接」的方式直连。
 * 「来自你的设备」是手机系统功能（日历/联系人/消息/电话/通知），只在本机打开/读取，
 * 权限按需申请。本 App 不收集、不存储任何账号密码，不绕过登录/验证码，
 * 发布/下单/付款/拨号/发送等动作永远由用户在平台/系统自己的页面里确认完成。
 */
public class Connectors {
    public static class Service {
        public String id, name, category, desc, loginUrl, homeUrl, searchUrl, pkg, color, kind;
        public boolean featured;
        // 兼容旧字段
        public String icon="", apiNote="", apiUrl="";
        Service(String id,String name,String category,String desc,String loginUrl,String homeUrl,
                String searchUrl,String pkg,String color,boolean featured,String kind){
            this.id=id;this.name=name;this.category=category;this.desc=desc;
            this.loginUrl=loginUrl;this.homeUrl=homeUrl;this.searchUrl=searchUrl;
            this.pkg=pkg;this.color=color;this.featured=featured;this.kind=kind;
            this.apiUrl=homeUrl;
        }
        public boolean isDevice(){ return "device".equals(kind); }
        public String searchLink(String query){
            try{ return searchUrl.replace("{q}", URLEncoder.encode(query,"UTF-8")); }
            catch(UnsupportedEncodingException e){ return homeUrl; }
        }
    }

    /** 分类顺序：来自你的设备置顶，其后精选，再按效率→娱乐。 */
    public static final String[] CATEGORIES = {
        "来自你的设备","精选","效率","购物","旅行","社交","健康","商业",
        "美食","创意","开发者","财务","家居","办事","娱乐"
    };

    public static final Service[] ALL = {
        new Service("calendar","日历","来自你的设备","查看日程、生日提醒（只在本机读）","","","","","#E8442E",false,"device"),
        new Service("contacts","联系人","来自你的设备","查看联系人、生日（只在本机读）","","","","","#3B82F6",false,"device"),
        new Service("messages","消息","来自你的设备","打开短信（发送由你确认）","","","","","#34C759",false,"device"),
        new Service("phone","电话号码","来自你的设备","打开拨号（拨出由你确认）","","","","","#30B0C7",false,"device"),
        new Service("notifications","通知","来自你的设备","小白的通知设置","","","","","#FF9500",false,"device"),
        new Service("feishu","飞书","效率","消息、文档、会议","https://www.feishu.cn/","https://www.feishu.cn/","https://www.feishu.cn/","com.ss.android.lark","#3370FF",false,"web"),
        new Service("dingtalk","钉钉","效率","消息、考勤、会议","https://www.dingtalk.com/","https://www.dingtalk.com/","https://www.dingtalk.com/","com.alibaba.android.rimet","#1677FF",false,"web"),
        new Service("wecom","企业微信","效率","工作消息、客户联系","https://work.weixin.qq.com/","https://work.weixin.qq.com/","https://work.weixin.qq.com/","com.tencent.wework","#2E7CF6",false,"web"),
        new Service("tencent_meeting","腾讯会议","效率","开会、入会","https://meeting.tencent.com/","https://meeting.tencent.com/","https://meeting.tencent.com/","com.tencent.wemeet.app","#0066FF",false,"web"),
        new Service("wps","WPS Office","效率","看文档、改表格","https://www.wps.cn/","https://www.wps.cn/","https://www.wps.cn/","cn.wps.moffice_eng","#E60012",false,"web"),
        new Service("baidu_netdisk","百度网盘","效率","文件、照片备份","https://pan.baidu.com/","https://pan.baidu.com/","https://pan.baidu.com/","com.baidu.netdisk","#06A7FF",false,"web"),
        new Service("taobao","淘宝","购物","搜商品、看订单（下单付款在淘宝内确认）","https://login.taobao.com/","https://www.taobao.com/","https://s.taobao.com/search?q={q}","com.taobao.taobao","#FF6A00",true,"web"),
        new Service("jd","京东","购物","搜商品、比价、看订单（下单付款在京东内确认）","https://passport.jd.com/new/login.aspx","https://www.jd.com/","https://search.jd.com/Search?keyword={q}","com.jingdong.app.mall","#E1251B",true,"web"),
        new Service("pinduoduo","拼多多","购物","搜商品、拼单（下单付款在拼多多内确认）","https://www.pinduoduo.com/","https://www.pinduoduo.com/","https://www.pinduoduo.com/","com.xunmeng.pinduoduo","#E02E24",false,"web"),
        new Service("xianyu","闲鱼","购物","二手买卖（交易在闲鱼内确认）","https://www.goofish.com/","https://www.goofish.com/","https://www.goofish.com/search?q={q}","com.taobao.idlefish","#FFDA44",false,"web"),
        new Service("vipshop","唯品会","购物","品牌特卖（下单付款在唯品会内确认）","https://www.vip.com/","https://www.vip.com/","https://category.vip.com/suggest.php?keyword={q}","com.achievo.vipshop","#E4007F",false,"web"),
        new Service("suning","苏宁易购","购物","家电数码（下单付款在苏宁内确认）","https://www.suning.com/","https://www.suning.com/","https://search.suning.com/{q}/","com.suning.mobile.ebuy","#FF6600",false,"web"),
        new Service("amap","高德地图","旅行","导航、查路线、找地点","https://www.amap.com/","https://www.amap.com/","https://www.amap.com/search?query={q}","com.autonavi.minimap","#00B0F0",true,"web"),
        new Service("baidu_map","百度地图","旅行","导航、查路线","https://map.baidu.com/","https://map.baidu.com/","https://map.baidu.com/search/{q}","com.baidu.BaiduMap","#3385FF",false,"web"),
        new Service("rail12306","铁路12306","旅行","查火车票（购票付款在12306内确认）","https://www.12306.cn/","https://www.12306.cn/","https://www.12306.cn/","com.MobileTicket","#2E6BE6",true,"web"),
        new Service("ctrip","携程旅行","旅行","机票酒店火车票（预订付款在携程内确认）","https://www.ctrip.com/","https://www.ctrip.com/","https://www.ctrip.com/","ctrip.android.view","#2577E3",false,"web"),
        new Service("qunar","去哪儿旅行","旅行","机票酒店比价","https://www.qunar.com/","https://www.qunar.com/","https://www.qunar.com/","com.Qunar","#00AFC7",false,"web"),
        new Service("fliggy","飞猪旅行","旅行","机票酒店门票","https://www.fliggy.com/","https://www.fliggy.com/","https://www.fliggy.com/","com.taobao.trip","#FFC900",false,"web"),
        new Service("didi","滴滴出行","旅行","打车（叫车付款在滴滴内确认）","https://www.didiglobal.com/","https://www.didiglobal.com/","https://www.didiglobal.com/","com.sdu.didi.psnger","#FF7A45",false,"web"),
        new Service("hellobike","哈啰出行","旅行","共享单车、电动车","https://www.hellobike.com/","https://www.hellobike.com/","https://www.hellobike.com/","com.jingyao.easybike","#00C2FF",false,"web"),
        new Service("wechat","微信","社交","打开微信、分享内容到微信","https://mp.weixin.qq.com/","https://mp.weixin.qq.com/","https://mp.weixin.qq.com/","com.tencent.mm","#07C160",true,"web"),
        new Service("qq","QQ","社交","聊天、QQ空间","https://im.qq.com/","https://im.qq.com/","https://im.qq.com/","com.tencent.mobileqq","#12B7F5",false,"web"),
        new Service("xiaohongshu","小红书","社交","看笔记、发笔记（创作平台）","https://creator.xiaohongshu.com/login","https://www.xiaohongshu.com/","https://www.xiaohongshu.com/search_result?keyword={q}","com.xingin.xhs","#FF2442",true,"web"),
        new Service("douyin","抖音","社交","看视频、搜内容（发布在抖音内确认）","https://www.douyin.com/","https://www.douyin.com/","https://www.douyin.com/search/{q}","com.ss.android.ugc.aweme","#161823",true,"web"),
        new Service("kuaishou","快手","社交","看视频、搜内容（发布在快手内确认）","https://www.kuaishou.com/","https://www.kuaishou.com/","https://www.kuaishou.com/search/video?searchKey={q}","com.smile.gifmaker","#FF4906",false,"web"),
        new Service("weibo","微博","社交","看热搜、发微博","https://weibo.com/login.php","https://weibo.com/","https://s.weibo.com/weibo?q={q}","com.sina.weibo","#E6162D",false,"web"),
        new Service("zhihu","知乎","社交","看回答、搜问题","https://www.zhihu.com/","https://www.zhihu.com/","https://www.zhihu.com/search?q={q}","com.zhihu.android","#0066FF",false,"web"),
        new Service("douban","豆瓣","社交","电影书评、小组","https://www.douban.com/","https://www.douban.com/","https://www.douban.com/search?q={q}","com.douban.frodo","#00B51D",false,"web"),
        new Service("keep","Keep","健康","健身课程、跑步记录","https://www.gotokeep.com/","https://www.gotokeep.com/","https://www.gotokeep.com/","com.gotokeep.keep","#24C789",false,"web"),
        new Service("boohee","薄荷健康","健康","查食物热量、减重记录","https://www.boohee.com/","https://www.boohee.com/","https://www.boohee.com/","com.boohee.one","#00C853",false,"web"),
        new Service("haodf","好大夫在线","健康","查医生、问诊（就医请遵医嘱）","https://www.haodf.com/","https://www.haodf.com/","https://www.haodf.com/","com.haodf.android","#FF8A00",false,"web"),
        new Service("alibaba1688","1688","商业","批发进货（下单付款在1688内确认）","https://www.1688.com/","https://www.1688.com/","https://s.1688.com/selloffer/offer_search.htm?keywords={q}","com.alibaba.wireless","#FF6A00",false,"web"),
        new Service("boss","BOSS直聘","商业","找工作、招人","https://www.zhipin.com/","https://www.zhipin.com/","https://www.zhipin.com/web/geek/job?query={q}","com.hpbr.bosszhipin","#00BEBD",false,"web"),
        new Service("qichacha","企查查","商业","查企业信息","https://www.qcc.com/","https://www.qcc.com/","https://www.qcc.com/web/search?key={q}","com.android.qcc","#0066FF",false,"web"),
        new Service("meituan","美团","美食","搜美食/外卖/团购（下单付款在美团内确认）","https://passport.meituan.com/account/unitivelogin","https://www.meituan.com/","https://www.meituan.com/s/{q}/","com.sankuai.meituan","#FFC300",true,"web"),
        new Service("eleme","饿了么","美食","点外卖（下单付款在饿了么内确认）","https://www.ele.me/","https://www.ele.me/","https://www.ele.me/","me.ele","#0097FF",false,"web"),
        new Service("dianping","大众点评","美食","找餐厅、看评价","https://www.dianping.com/","https://www.dianping.com/","https://www.dianping.com/search/keyword/0/0_{q}","com.dianping.v1","#FF6633",false,"web"),
        new Service("xiachufang","下厨房","美食","搜菜谱、学做菜","https://www.xiachufang.com/","https://www.xiachufang.com/","https://www.xiachufang.com/search/?keyword={q}","com.xiachufang","#E94F37",false,"web"),
        new Service("jianying","剪映","创意","剪视频、做字幕","https://www.capcut.cn/","https://www.capcut.cn/","https://www.capcut.cn/","com.lemon.lv","#111111",false,"web"),
        new Service("xingtu","醒图","创意","修图、滤镜","https://www.xingtu.com/","https://www.xingtu.com/","https://www.xingtu.com/","com.xt.retouch","#FF5C8A",false,"web"),
        new Service("meitu","美图秀秀","创意","修图、拼图","https://www.meitu.com/","https://www.meitu.com/","https://www.meitu.com/","com.mt.mtxx.mtxx","#FF4D8D",false,"web"),
        new Service("gaoding","稿定设计","创意","做海报、封面图","https://www.gaoding.com/","https://www.gaoding.com/","https://www.gaoding.com/","com.gaoding.design","#6C5CE7",false,"web"),
        new Service("github","GitHub","开发者","看代码、仓库","https://github.com/","https://github.com/","https://github.com/search?q={q}","com.github.android","#24292F",false,"web"),
        new Service("gitee","Gitee码云","开发者","国内代码托管","https://gitee.com/","https://gitee.com/","https://gitee.com/search?q={q}","com.oschina.gitapp","#C71D23",false,"web"),
        new Service("csdn","CSDN","开发者","技术博客、问答","https://www.csdn.net/","https://www.csdn.net/","https://so.csdn.net/so/search?q={q}","net.csdn.csdnplus","#FC5531",false,"web"),
        new Service("juejin","掘金","开发者","技术文章","https://juejin.cn/","https://juejin.cn/","https://juejin.cn/search?query={q}","com.daimajia.gold","#1E80FF",false,"web"),
        new Service("alipay","支付宝","财务","打开支付宝（付款永远由你本人确认）","https://auth.alipay.com/login/index.htm","https://www.alipay.com/","https://www.alipay.com/","com.eg.android.AlipayGphone","#1677FF",true,"web"),
        new Service("unionpay","云闪付","财务","银行卡、支付（付款由你本人确认）","https://www.unionpay.com/","https://www.unionpay.com/","https://www.unionpay.com/","com.unionpay","#E60012",false,"web"),
        new Service("tonghuashun","同花顺","财务","看行情（交易在券商内确认）","https://www.10jqka.com.cn/","https://www.10jqka.com.cn/","https://www.10jqka.com.cn/","com.hexin.plat.android","#E60012",false,"web"),
        new Service("eastmoney","东方财富","财务","财经资讯、行情","https://www.eastmoney.com/","https://www.eastmoney.com/","https://so.eastmoney.com/web/s?keyword={q}","com.eastmoney.android.berlin","#F26522",false,"web"),
        new Service("mijia","米家","家居","小米智能家居","https://home.mi.com/","https://home.mi.com/","https://home.mi.com/","com.xiaomi.smarthome","#FF6900",false,"web"),
        new Service("huawei_smartlife","华为智慧生活","家居","华为智能家居","https://consumer.huawei.com/cn/","https://consumer.huawei.com/cn/","https://consumer.huawei.com/cn/","com.huawei.smarthome","#CF0A2C",false,"web"),
        new Service("tmall_genie","天猫精灵","家居","智能音箱、家居控制","https://www.tmall.com/","https://www.tmall.com/","https://www.tmall.com/","com.alibaba.ailabs.tg","#FF0036",false,"web"),
        new Service("gov","国家政务服务平台","办事","政务办事、证件","https://gjzwfw.www.gov.cn/","https://gjzwfw.www.gov.cn/","https://gjzwfw.www.gov.cn/","","#C0392B",false,"web"),
        new Service("traffic12123","交管12123","办事","查违章、驾照","https://www.122.gov.cn/","https://www.122.gov.cn/","https://www.122.gov.cn/","com.tmri.app.main","#1B4F9C",false,"web"),
        new Service("tax","个人所得税","办事","个税申报、退税","https://etax.chinatax.gov.cn/","https://etax.chinatax.gov.cn/","https://etax.chinatax.gov.cn/","cn.gov.tax.its","#2E7D32",false,"web"),
        new Service("china_mobile","中国移动","办事","查话费、办业务","https://www.10086.cn/","https://www.10086.cn/","https://www.10086.cn/","com.greenpoint.android.mc10086.activity","#0085D0",false,"web"),
        new Service("bilibili","哔哩哔哩","娱乐","看视频、追番","https://www.bilibili.com/","https://www.bilibili.com/","https://search.bilibili.com/all?keyword={q}","tv.danmaku.bili","#FB7299",true,"web"),
        new Service("qishui","汽水音乐","娱乐","听歌、搜歌","https://www.qishui.com/","https://www.qishui.com/","https://www.qishui.com/search?keyword={q}","com.luna.music","#00C2A8",false,"web"),
        new Service("netease_music","网易云音乐","娱乐","听歌、歌单","https://music.163.com/","https://music.163.com/","https://music.163.com/#/search/m/?s={q}","com.netease.cloudmusic","#E60026",false,"web"),
        new Service("qqmusic","QQ音乐","娱乐","听歌、歌单","https://y.qq.com/","https://y.qq.com/","https://y.qq.com/","com.tencent.qqmusic","#31C27C",false,"web"),
        new Service("tencent_video","腾讯视频","娱乐","看剧、看电影","https://v.qq.com/","https://v.qq.com/","https://v.qq.com/x/search/?q={q}","com.tencent.qqlive","#FF7A00",false,"web"),
        new Service("iqiyi","爱奇艺","娱乐","看剧、看电影","https://www.iqiyi.com/","https://www.iqiyi.com/","https://so.iqiyi.com/so/q_{q}","com.qiyi.video","#00BE06",false,"web"),
        new Service("youku","优酷","娱乐","看剧、看电影","https://www.youku.com/","https://www.youku.com/","https://so.youku.com/search_video/q_{q}","com.youku.phone","#00A0E9",false,"web"),
        new Service("mgtv","芒果TV","娱乐","综艺、电视剧","https://www.mgtv.com/","https://www.mgtv.com/","https://so.mgtv.com/so/k-{q}","com.hunantv.imgo.activity","#FF6A00",false,"web"),
    };

    public static Service byId(String id){
        for(Service s:ALL) if(s.id.equals(id)) return s;
        return null;
    }
    public static Service byName(String name){
        if(name==null) return null;
        for(Service s:ALL) if(s.name.equals(name.trim()) || s.id.equals(name.trim())) return s;
        return null;
    }
    /** 某分类下的服务；「精选」取 featured 的常用服务（与原分类重复展示，方便找）。 */
    public static java.util.List<Service> inCategory(String cat){
        java.util.List<Service> out=new java.util.ArrayList<>();
        for(Service s:ALL){
            if("精选".equals(cat)){ if(s.featured) out.add(s); }
            else if(s.category.equals(cat)) out.add(s);
        }
        return out;
    }
}
