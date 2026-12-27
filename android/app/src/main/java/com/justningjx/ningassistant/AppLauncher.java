package com.justningjx.ningassistant;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import android.provider.Settings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
* v0.7.23 口语理解 + 打开应用（修复「打开我的淘宝」听不懂、「打开美团」找不到）。
* 根因：旧正则把「我的淘宝」整个当应用名；且没有常用 App 包名表，
* getLaunchIntentForPackage("美团") 必然失败，包可见性又只声明了启动器意图。
* 现在：先像人一样剥修饰词/容错同音字 → 别名表直达包名 → 已装标签归一化模糊匹配
* → 真没装就明说听懂了但没装，并给网页版/应用商店下一步，绝不装作打开了。
*/
public class AppLauncher {
static class AppInfo {
final String name; final String[] pkgs; final String web; final String special;
AppInfo(String n,String[] p,String w,String s){name=n;pkgs=p;web=w;special=s;}
}
static final Map<String,AppInfo> APPS=new LinkedHashMap<>();
static final Map<String,String> ALIAS=new HashMap<>();
private static void app(String name,String web,String special,String... pkgs){
APPS.put(name,new AppInfo(name,pkgs,web,special)); ALIAS.put(norm(name),name);
}
private static void alias(String canonical,String... names){
for(String n:names) ALIAS.put(norm(n),canonical);
}
static {
app("微信",null,null,"com.tencent.mm"); alias("微信","微心","威信","微信app","wechat","vx");
app("淘宝","https://www.taobao.com/",null,"com.taobao.taobao"); alias("淘宝","淘保","掏宝","桃宝","taobao");
app("京东","https://www.jd.com/",null,"com.jingdong.app.mall","com.jingdong.app.mall.lite"); alias("京东","京冬","jd","京东商城");
app("美团","https://www.meituan.com/",null,"com.sankuai.meituan"); alias("美团","没团","美传","美团app","meituan");
app("美团外卖","https://waimai.meituan.com/",null,"com.sankuai.meituan.takeout.new","com.sankuai.meituan"); alias("美团外卖","美团外买");
app("支付宝","https://www.alipay.com/",null,"com.eg.android.AlipayGphone"); alias("支付宝","支付保","支负宝","alipay");
app("小红书","https://www.xiaohongshu.com/",null,"com.xingin.xhs"); alias("小红书","小红薯","红书","xiaohongshu","rednote");
app("抖音","https://www.douyin.com/",null,"com.ss.android.ugc.aweme","com.ss.android.ugc.aweme.lite"); alias("抖音","抖银","抖印","douyin","抖音极速版");
app("快手","https://www.kuaishou.com/",null,"com.smile.gifmaker","com.kuaishou.nebula"); alias("快手","块手","快首","kuaishou","快手极速版");
app("微博","https://weibo.com/",null,"com.sina.weibo"); alias("微博","微波","weibo","新浪微博");
app("汽水音乐","https://www.qishui.com/",null,"com.luna.music"); alias("汽水音乐","汽水","气水音乐");
app("高德地图","https://www.amap.com/",null,"com.autonavi.minimap"); alias("高德地图","高德","高得地图","高得","amap");
app("拼多多","https://mobile.yangkeduo.com/",null,"com.xunmeng.pinduoduo"); alias("拼多多","拼夕夕","拼多","pinduoduo");
app("QQ",null,null,"com.tencent.mobileqq"); alias("QQ","qq","扣扣");
app("哔哩哔哩","https://www.bilibili.com/",null,"com.tv.danmaku.bili"); alias("哔哩哔哩","b站","B站","bilibili","哔哩");
app("今日头条","https://www.toutiao.com/",null,"com.ss.android.article.news","com.ss.android.article.lite"); alias("今日头条","头条","toutiao");
app("饿了么","https://www.ele.me/",null,"me.ele"); alias("饿了么","饿了吗","饿了麽","eleme");
app("滴滴","https://www.didiglobal.com/",null,"com.sdu.didi.psnger"); alias("滴滴","滴滴打车","滴滴出行","didi");
app("12306","https://www.12306.cn/",null,"com.MobileTicket"); alias("12306","铁路12306","中国铁路");
app("携程","https://www.ctrip.com/",null,"ctrip.android.view"); alias("携程","携程旅行","ctrip");
app("知乎","https://www.zhihu.com/",null,"com.zhihu.android"); alias("知乎","知呼","zhihu");
app("飞书","https://www.feishu.cn/",null,"com.ss.android.lark"); alias("飞书","飞书app","lark");
app("钉钉","https://www.dingtalk.com/",null,"com.alibaba.android.rimet"); alias("钉钉","钉钉app","dingtalk");
app("WPS",null,null,"cn.wps.moffice_eng"); alias("WPS","wps","wpsoffice");
app("网易云音乐","https://music.163.com/",null,"com.netease.cloudmusic"); alias("网易云音乐","网易云","云音乐");
app("QQ音乐",null,null,"com.tencent.qqmusic"); alias("QQ音乐","qq音乐");
app("百度","https://www.baidu.com/",null,"com.baidu.searchbox"); alias("百度","baidu");
app("百度地图","https://map.baidu.com/",null,"com.baidu.BaiduMap"); alias("百度地图","百毒地图");
app("腾讯视频","https://v.qq.com/",null,"com.tencent.qqlive"); alias("腾讯视频","腾迅视频");
app("爱奇艺","https://www.iqiyi.com/",null,"com.qiyi.video"); alias("爱奇艺","爱奇意","iqiyi");
app("优酷","https://www.youku.com/",null,"com.youku.phone"); alias("优酷","youku");
app("闲鱼","https://www.goofish.com/",null,"com.taobao.idlefish"); alias("闲鱼","咸鱼");
app("天猫","https://www.tmall.com/",null,"com.tmall.wireless"); alias("天猫","天毛","tmall");
app("大众点评","https://www.dianping.com/",null,"com.dianping.v1"); alias("大众点评","点评");
app("去哪儿","https://www.qunar.com/",null,"com.Qunar"); alias("去哪儿","去哪儿旅行","去哪");
app("同程旅行","https://www.ly.com/",null,"com.tongcheng.android"); alias("同程旅行","同程");
app("相机",null,"camera"); alias("相机","照相机","摄像头");
app("相册",null,"gallery"); alias("相册","照片","图库","相片");
app("设置",null,"settings"); alias("设置","系统设置");
app("浏览器",null,"browser"); alias("浏览器","网页浏览器");
app("电话",null,"dial"); alias("电话","拨号","打电话");
app("短信",null,"sms"); alias("短信","信息","发短信");
app("时钟",null,"clock"); alias("时钟","闹钟","闹铃");
app("文件管理",null,"files"); alias("文件管理","文件","我的文件");
app("应用商店",null,"store"); alias("应用商店","应用市场","软件商店");
}

/** 归一化：去空格/标点、全角转半角、小写。 */
public static String norm(String s){
if(s==null) return "";
StringBuilder sb=new StringBuilder();
for(char c:s.trim().toCharArray()){
if(c=='　') continue;
if(c>=65281&&c<=65374) c=(char)(c-65248);
if(" \t\r\n·•-—_，。！？!?、：:；;「」『』\"'()（）[]".indexOf(c)>=0) continue;
sb.append(Character.toLowerCase(c));
}
return sb.toString();
}
/** 剥口语修饰词，得到干净的应用名候选。 */
public static String cleanTarget(String raw){
if(raw==null) return "";
String s=raw.trim().replaceAll("[。！？!?，,、；;：:]+$","");
boolean changed=true;
while(changed){
changed=false;
String[] pre={"我的","我","这个","那个","这","那","一下","下","的"};
for(String p:pre) if(s.startsWith(p)&&s.length()>p.length()){s=s.substring(p.length()).trim();changed=true;}
String[] suf={"看看","看一下","刷一下","一下","吧","呀","啊","呢","哦","嘛","应用","软件","App","app","APP"};
for(String p:suf) if(s.endsWith(p)&&s.length()>p.length()){s=s.substring(0,s.length()-p.length()).trim();changed=true;}
}
return s.trim();
}
/** 别名/同音字 → 规范应用名；不认识返回 null。 */
public static String canonical(String raw){
String c=cleanTarget(raw);
String hit=ALIAS.get(norm(c));
if(hit!=null) return hit;
// 去掉极速版/青春版等后缀再查
String stripped=c.replaceAll("(极速版|青春版|Lite|lite|版)$","");
hit=ALIAS.get(norm(stripped));
return hit;
}

private static final Pattern OPEN_PAT=Pattern.compile(
"^(?:小白[，,]?)?(?:帮我|给我|请你|请|麻烦你|麻烦|能不能|可以|我想|我要|想要|想|要)?"
+"(打开|启动|进入|去|用|上|刷|看)(?:一下|下)?(.+)$");
private static final Pattern OPEN_SUFFIX_PAT=Pattern.compile(
"^(?:帮我|给我|请|麻烦)?(.+?)(?:打开|启动)(?:一下|下)?$");
private static final String[] NOT_APP={"网页","通知栏","技能","通道","任务","例行","屏幕","设置页",
"模型","文件工作区","工作区","卡片","子任务","会话","心跳","节点","审计","记录","聊天","对话"};

/**
* 解析「打开应用」口语指令。返回要打开的应用名（规范名或清理后的原名），不是打开应用指令返回 null。
* 「打开我的淘宝」→淘宝；「帮我打开一下美团吧」→美团；「我想用微信」→微信；「去抖音看看」→抖音。
* 去/用/看/上/刷 这类弱动词只认已知应用，避免抢「去章丘看看」「用英语说」。
*/
public static String parseOpenApp(String text){
if(text==null) return null;
String t=text.trim().replaceAll("[。！？!?]+$","");
if(t.isEmpty()||t.contains("http://")||t.contains("https://")) return null;
if(t.contains("网页版")) return null; // 网页版单独处理
Matcher m=OPEN_PAT.matcher(t);
String verb=null,target=null;
if(m.matches()){ verb=m.group(1); target=cleanTarget(m.group(2));}
else{
Matcher m2=OPEN_SUFFIX_PAT.matcher(t);
if(m2.matches()){ verb="打开"; target=cleanTarget(m2.group(1));}
else return null;
}
if(target.isEmpty()||target.length()>24) return null;
for(String w:NOT_APP) if(target.equals(w)||target.startsWith(w)) {
if(!"设置".equals(target)) return null;
}
String canon=canonical(target);
if(canon!=null) return canon;
boolean strong="打开".equals(verb)||"启动".equals(verb)||"进入".equals(verb);
if(!strong) return null;
// 强动词+未知名字：交给已装应用模糊匹配（如「打开剪映」）
if(target.matches(".*(什么|怎么|为什么|哪|吗|呢)$")) return null;
return target;
}

/** 「打开淘宝网页版」→ 规范名；不是返回 null。 */
public static String parseOpenWeb(String text){
if(text==null) return null;
Matcher m=Pattern.compile("^(?:帮我|给我|请|麻烦)?(?:打开|去|看)?(?:一下)?(.+?)网页版(?:吧|呀)?$").matcher(text.trim());
if(!m.matches()) return null;
String canon=canonical(cleanTarget(m.group(1)));
return canon;
}
public static String webUrl(String canonicalName){
AppInfo a=APPS.get(canonicalName); return a==null?null:a.web;
}

/** 打开网页版（官方站），诚实说明这是网页不是 App。 */
public static String openWeb(Context ctx,String canonicalName){
String url=webUrl(canonicalName);
Store store=new Store(ctx);
if(url==null) return canonicalName+"没有方便的网页版。想装 App 就去应用商店搜「"+canonicalName+"」。";
try{
ctx.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url))
.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
store.addAudit("打开网页版",canonicalName,"成功 "+url);
return "已打开"+canonicalName+"网页版（官方站 "+url+"）。这是网页，不是 App；登录/下单/付款请主人自己确认。";
}catch(Exception e){
store.addAudit("打开网页版",canonicalName,"失败 "+e.getMessage());
return canonicalName+"网页版没打开，手机上可能没有浏览器。可以去应用商店装"+canonicalName+" App。";
}
}

private static Intent specialIntent(String special){
switch(special){
case "camera": return new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
case "gallery": return new Intent(Intent.ACTION_VIEW).setType("image/*");
case "settings": return new Intent(Settings.ACTION_SETTINGS);
case "browser": return new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.baidu.com/"));
case "dial": return new Intent(Intent.ACTION_DIAL);
case "sms": return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING);
case "clock": return new Intent(AlarmClock.ACTION_SHOW_ALARMS);
case "files": return new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
.addCategory(Intent.CATEGORY_OPENABLE);
case "store": return new Intent(Intent.ACTION_VIEW,Uri.parse("market://details?id=com.tencent.mm"));
default: return null;
}
}

/** 已装应用标签归一化模糊匹配：精确 > 去后缀精确 > 包含。返回包名或 null。 */
private static String fuzzyPackage(Context ctx,String target){
PackageManager pm=ctx.getPackageManager();
String nt=norm(target);
String stripped=norm(target.replaceAll("(极速版|青春版|Lite|lite|版|App|app)$",""));
List<String[]> cands=new ArrayList<>(); // {label, pkg}
try{
Intent main=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
for(ResolveInfo ri:pm.queryIntentActivities(main,0)){
if(ri.activityInfo!=null)
cands.add(new String[]{String.valueOf(ri.loadLabel(pm)),ri.activityInfo.packageName});
}
}catch(Exception ignored){}
try{
for(ApplicationInfo ai:pm.getInstalledApplications(0)){
CharSequence lab=pm.getApplicationLabel(ai);
if(lab!=null) cands.add(new String[]{lab.toString(),ai.packageName});
}
}catch(Exception ignored){}
String contains=null;
for(String[] c:cands){
String nl=norm(c[0]);
String nlStrip=norm(c[0].replaceAll("(极速版|青春版|Lite|lite|版|App|app)$",""));
if(nl.equals(nt)||nlStrip.equals(stripped)) return c[1];
if(contains==null&&(nl.contains(nt)||nt.contains(nl))&&nl.length()>=2) contains=c[1];
}
return contains;
}

/**
* 打开应用：别名表包名直达 → 特殊意图 → 已装模糊匹配 → 诚实说没装+下一步。
* rawName 可以是口语残留（如「我的淘宝」），内部先清理/规范化。
*/
public static String open(Context ctx,String rawName){
if(rawName==null||rawName.trim().isEmpty()) return "要打开哪个 App？比如说「打开微信」。";
String cleaned=cleanTarget(rawName);
String canon=canonical(cleaned);
String display=canon!=null?canon:cleaned;
PackageManager pm=ctx.getPackageManager();
Store store=new Store(ctx);
AppInfo info=canon!=null?APPS.get(canon):null;
// 1) 已知包名直达（卓易通查不到列表时也先试直达）
if(info!=null){
for(String pkg:info.pkgs){
try{
Intent launch=pm.getLaunchIntentForPackage(pkg);
if(launch!=null){
launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
ctx.startActivity(launch);
store.addAudit("打开App",display,"成功（包名直达 "+pkg+"）");
return "已打开"+display+"。里面的登录/付款/发送请主人自己确认，我只负责打开。";
}
}catch(Exception ignored){}
}
if(info.special!=null){
try{
Intent it=specialIntent(info.special);
if(it!=null){
it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
ctx.startActivity(it);
store.addAudit("打开App",display,"成功（系统意图）");
return "已打开"+display+"。";
}
}catch(Exception ignored){}
}
}
// 2) 直接当包名试
try{
Intent launch=pm.getLaunchIntentForPackage(cleaned);
if(launch!=null){
launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
ctx.startActivity(launch);
store.addAudit("打开App",cleaned,"成功（包名）");
return "已打开「"+cleaned+"」。";
}
}catch(Exception ignored){}
// 3) 已装应用模糊匹配
String pkg=fuzzyPackage(ctx,display);
if(pkg!=null){
try{
Intent launch=pm.getLaunchIntentForPackage(pkg);
if(launch!=null){
launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
ctx.startActivity(launch);
store.addAudit("打开App",display,"成功（模糊匹配 "+pkg+"）");
return "已打开"+display+"。里面的登录/付款/发送请主人自己确认，我只负责打开。";
}
}catch(Exception ignored){}
}
// 4) 真没装：明说听懂了、没装、给下一步
store.addAudit("打开App",display,"失败：未安装/不可见");
if(info!=null){
StringBuilder sb=new StringBuilder();
sb.append("听懂了，你想打开").append(display)
.append("。我查了这台手机，没装").append(display)
.append(" App（卓易通里也看不到它），所以打不开，不是没听懂。");
if(info.web!=null)
sb.append("要我打开").append(display).append("网页版吗？说「打开")
.append(display).append("网页版」就行；");
sb.append("想装 App 就去应用商店搜「").append(display).append("」。");
return sb.toString();
}
return "听懂了，你想打开「"+display+"」，但这台手机上没找到这个应用，可能没装。"
+"名字要是记混了，说全名我再找；想装就去应用商店搜「"+display+"」。";
}
}
