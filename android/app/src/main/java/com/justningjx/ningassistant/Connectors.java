package com.justningjx.ningassistant;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/**
 * 连接器注册表：微信 / 淘宝 / 京东 / 美团 / 支付宝 / 小红书 / 抖音 / 快手 / 微博 / 汽水音乐。
 *
 * 直连方式（诚实说明）：这些平台的个人账号大多没有开放 API，
 * 因此采用「官方网页 WebView 登录（用户自己登录，会话 Cookie 只存手机本地）
 * + 原生 App 深链跳转 + 官方搜索链接」的方式直连。
 * 本 App 不收集、不存储任何账号密码，不绕过登录/验证码，
 * 发布/下单/付款等动作永远由用户在平台自己的页面/App 里确认完成。
 */
public class Connectors {
    public static class Service {
        public String id, name, icon, desc, loginUrl, homeUrl, searchUrl, pkg, apiNote, apiUrl;
        Service(String id,String name,String icon,String desc,String loginUrl,String homeUrl,
                String searchUrl,String pkg,String apiNote,String apiUrl){
            this.id=id;this.name=name;this.icon=icon;this.desc=desc;this.loginUrl=loginUrl;
            this.homeUrl=homeUrl;this.searchUrl=searchUrl;this.pkg=pkg;
            this.apiNote=apiNote;this.apiUrl=apiUrl;
        }
        public String searchLink(String query){
            try{ return searchUrl.replace("{q}", URLEncoder.encode(query,"UTF-8")); }
            catch(UnsupportedEncodingException e){ return homeUrl; }
        }
    }

    public static final Service[] ALL = {
        new Service("wechat","微信","💬","打开微信、分享内容到微信",
            "https://mp.weixin.qq.com/","https://mp.weixin.qq.com/",
            "https://mp.weixin.qq.com/","com.tencent.mm",
            "个人微信无开放 API；公众号/小程序可在微信开放平台申请 AppID",
            "https://developers.weixin.qq.com/"),
        new Service("taobao","淘宝","🛍️","搜商品、看订单（下单付款在淘宝内确认）",
            "https://login.taobao.com/","https://www.taobao.com/",
            "https://s.taobao.com/search?q={q}","com.taobao.taobao",
            "淘宝开放平台可申请 AppKey（商家/开发者）",
            "https://open.taobao.com/"),
        new Service("jd","京东","🐶","搜商品、比价、看订单（下单付款在京东内确认）",
            "https://passport.jd.com/new/login.aspx","https://www.jd.com/",
            "https://search.jd.com/Search?keyword={q}","com.jingdong.app.mall",
            "京东开放平台可申请 AppKey（商家/开发者）",
            "https://jos.jd.com/"),
        new Service("meituan","美团","🍔","搜美食/外卖/团购（下单付款在美团内确认）",
            "https://passport.meituan.com/account/unitivelogin","https://www.meituan.com/",
            "https://www.meituan.com/s/{q}/","com.sankuai.meituan",
            "美团开放平台面向商家入驻，个人账号无 API",
            "https://developer.meituan.com/"),
        new Service("alipay","支付宝","💙","打开支付宝（付款永远由你本人确认）",
            "https://auth.alipay.com/login/index.htm","https://www.alipay.com/",
            "https://www.alipay.com/","com.eg.android.AlipayGphone",
            "支付宝开放平台可申请 AppID（商家/开发者）",
            "https://open.alipay.com/"),
        new Service("xiaohongshu","小红书","📕","看笔记、发笔记（创作平台）",
            "https://creator.xiaohongshu.com/login","https://www.xiaohongshu.com/",
            "https://www.xiaohongshu.com/search_result?keyword={q}","com.xingin.xhs",
            "个人账号无开放 API；创作平台网页登录即可发布",
            "https://creator.xiaohongshu.com/"),
        new Service("douyin","抖音","🎵","看视频、搜内容（发布在抖音内确认）",
            "https://www.douyin.com/","https://www.douyin.com/",
            "https://www.douyin.com/search/{q}","com.ss.android.ugc.aweme",
            "抖音开放平台可申请应用（需审核）",
            "https://developer.open-douyin.com/"),
        new Service("kuaishou","快手","📹","看视频、搜内容（发布在快手内确认）",
            "https://www.kuaishou.com/","https://www.kuaishou.com/",
            "https://www.kuaishou.com/search/video?searchKey={q}","com.smile.gifmaker",
            "快手开放平台可申请应用（需审核）",
            "https://open.kuaishou.com/"),
        new Service("weibo","微博","👁️","看热搜、发微博",
            "https://weibo.com/login.php","https://weibo.com/",
            "https://s.weibo.com/weibo?q={q}","com.sina.weibo",
            "微博开放平台可申请 AppKey",
            "https://open.weibo.com/"),
        new Service("qishui","汽水音乐","🥤","听歌、搜歌",
            "https://www.qishui.com/","https://www.qishui.com/",
            "https://www.qishui.com/search?keyword={q}","com.luna.music",
            "汽水音乐暂无个人开放 API，网页/App 直连",
            "https://www.qishui.com/"),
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
}
