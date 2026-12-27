package com.justningjx.ningassistant;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;

/**
 * v0.7.18 无障碍服务骨架（借鉴 PokeClaw「读 UI 树 + 安全动作 + 观察-行动循环」的思路，原创实现，不抄代码）。
 * 必须由主人在系统设置里手动授权开启，小白不能自己打开。
 * 只做安全动作：读屏文字、打开 App、返回/主页/最近任务/通知栏、上下滑动、点普通文字按钮。
 * 铁律：付款/支付/转账/下单/登录/密码/验证码类文字一律不点、不输入；不自动发消息、不代登录。
 * 每一次动作都写进审计日志（小白管家 → 操作审计）。
 */
public class XiaobaiAccessibilityService extends AccessibilityService {
    private static volatile XiaobaiAccessibilityService instance;
    public static XiaobaiAccessibilityService get(){ return instance; }

    static final String[] NEVER_TAP = {
        "付款","支付","转账","下单","充值","提现","购买","结算","订单","红包","打赏",
        "登录","登陆","密码","验证码","授权","同意并","刷脸","指纹","发送","发表","发布","评论"
    };

    @Override protected void onServiceConnected(){ instance = this; }
    @Override public boolean onUnbind(Intent intent){ if(instance==this) instance=null; return super.onUnbind(intent); }
    @Override public void onDestroy(){ if(instance==this) instance=null; super.onDestroy(); }
    @Override public void onAccessibilityEvent(AccessibilityEvent event){ /* 只按需读屏，不常驻监听内容 */ }
    @Override public void onInterrupt(){}

    /** 主人是否已在系统设置里开启小白的无障碍服务。 */
    public static boolean isEnabled(Context ctx){
        try{
            String enabled = Settings.Secure.getString(ctx.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if(enabled==null) return false;
            String me = new ComponentName(ctx, XiaobaiAccessibilityService.class).flattenToString();
            String meShort = ctx.getPackageName()+"/.XiaobaiAccessibilityService";
            return enabled.contains(me) || enabled.contains(meShort);
        }catch(Exception e){ return false; }
    }

    public static void openSettings(Context ctx){
        // 降级链：无障碍设置页 -> 系统设置首页（鸿蒙/卓易通设置页结构不同时兜底）
        String[] actions={Settings.ACTION_ACCESSIBILITY_SETTINGS, Settings.ACTION_SETTINGS};
        for(String a:actions){
            try{ ctx.startActivity(new Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; }
            catch(Exception ignored){}
        }
    }
    /** 当前环境提示：华为/荣耀/鸿蒙卓易通下无障碍入口可能不同或不可用。 */
    public static String environmentNote(){
        String m=(android.os.Build.MANUFACTURER+" "+android.os.Build.BRAND).toLowerCase(java.util.Locale.ROOT);
        if(m.contains("huawei")||m.contains("honor"))
            return "检测到华为/荣耀设备：若在卓易通/鸿蒙里找不到「小白读屏与操作」或开不了，是系统限制，"
                +"小白会自动降级——任务/例行/记忆/审批/审计/打开应用等本机功能照常，只是不能读屏点按。";
        return "若系统设置里找不到「小白读屏与操作」，是当前系统限制，小白会自动降级为不用读屏的本机功能。";
    }

    private void audit(String action, String detail, String result){
        try{ new Store(this).addAudit("无障碍·"+action, detail, result); }catch(Exception ignored){}
    }

    /** 观察：读当前屏幕可见文字（去重、限量），供小白判断下一步。 */
    public String readScreenText(){
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if(root==null){ audit("读屏","","失败：拿不到当前窗口"); return "读不到当前屏幕（可能在锁屏或系统页面）。"; }
        List<String> out = new ArrayList<>();
        collect(root, out, 0);
        StringBuilder sb = new StringBuilder();
        for(String s:out){ if(sb.length()>0) sb.append("\n"); sb.append("· ").append(s); if(sb.length()>1800) break; }
        audit("读屏", root.getPackageName()==null?"":root.getPackageName().toString(), "读到 "+out.size()+" 条文字");
        return out.isEmpty() ? "当前屏幕上没读到文字。" : "当前屏幕文字：\n"+sb;
    }
    private void collect(AccessibilityNodeInfo node, List<String> out, int depth){
        if(node==null || depth>14 || out.size()>=80) return;
        CharSequence t = node.getText();
        if(t==null || t.toString().trim().isEmpty()) t = node.getContentDescription();
        if(t!=null){
            String s = t.toString().trim();
            if(!s.isEmpty() && s.length()<=80 && !out.contains(s)) out.add(s);
        }
        for(int i=0;i<node.getChildCount();i++){
            AccessibilityNodeInfo child = node.getChild(i);
            collect(child, out, depth+1);
            if(child!=null) child.recycle();
        }
    }

    /** 行动：全局安全动作。action = back/home/recents/notifications */
    public String globalAction(String action){
        int code; String label;
        switch(action==null?"":action){
            case "back": case "返回": code=GLOBAL_ACTION_BACK; label="返回"; break;
            case "home": case "主页": case "桌面": code=GLOBAL_ACTION_HOME; label="回主页"; break;
            case "recents": case "最近任务": code=GLOBAL_ACTION_RECENTS; label="最近任务"; break;
            case "notifications": case "通知栏": code=GLOBAL_ACTION_NOTIFICATIONS; label="打开通知栏"; break;
            default: return "不支持的动作："+action+"（只支持 返回/主页/最近任务/通知栏/上滑/下滑/点击文字）";
        }
        boolean ok = performGlobalAction(code);
        audit(label, "", ok?"成功":"失败");
        return ok ? "已"+label+"。" : label+"没成功，可能被系统拦了。";
    }

    /** 行动：上下滑动当前可滚动区域。 */
    public String scroll(boolean forward){
        AccessibilityNodeInfo root = getRootInActiveWindow();
        AccessibilityNodeInfo target = findScrollable(root, 0);
        if(target==null){ audit(forward?"下滑":"上滑","","失败：没有可滚动区域"); return "当前页面滑不动（没找到可滚动区域）。"; }
        boolean ok = target.performAction(forward
            ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
        audit(forward?"下滑":"上滑","", ok?"成功":"失败");
        return ok ? "已"+(forward?"往下":"往上")+"滑了一屏。" : "滑动没成功。";
    }
    private AccessibilityNodeInfo findScrollable(AccessibilityNodeInfo node, int depth){
        if(node==null || depth>12) return null;
        if(node.isScrollable()) return node;
        for(int i=0;i<node.getChildCount();i++){
            AccessibilityNodeInfo r = findScrollable(node.getChild(i), depth+1);
            if(r!=null) return r;
        }
        return null;
    }

    /** 行动：按文字点击。付款/登录/发送类文字铁律不点。 */
    public String clickText(String text){
        if(text==null || text.trim().isEmpty()) return "要点的文字是空的。";
        String target = text.trim();
        for(String w:NEVER_TAP)
            if(target.contains(w)){
                audit("点击", target, "拒绝：命中铁律词「"+w+"」");
                return "「"+target+"」涉及付款/登录/发送，小白不代点，请主人自己确认。";
            }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if(root==null) return "读不到当前屏幕，没法点。";
        List<AccessibilityNodeInfo> hits = root.findAccessibilityNodeInfosByText(target);
        if(hits==null || hits.isEmpty()){
            audit("点击", target, "失败：屏幕上没找到");
            return "屏幕上没找到「"+target+"」，先读一下屏看看有什么。";
        }
        for(AccessibilityNodeInfo hit:hits){
            AccessibilityNodeInfo node = hit;
            for(int up=0; up<5 && node!=null; up++){
                if(node.isClickable()){
                    boolean ok = node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    audit("点击", target, ok?"成功":"失败");
                    return ok ? "已点「"+target+"」。" : "点「"+target+"」没成功。";
                }
                node = node.getParent();
            }
        }
        audit("点击", target, "失败：找到文字但点不动");
        return "找到「"+target+"」了，但它点不动。";
    }

    /** 行动：截图（Android 9+ 无障碍全局动作）。 */
    public String screenshot(){
        if(android.os.Build.VERSION.SDK_INT<28) return "这台手机系统太旧，无障碍截图用不了。可以用电源键+音量下键手动截。";
        boolean ok=performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT);
        audit("截图","",ok?"成功":"失败");
        return ok?"截图好了，去相册里看。":"截图没成功，可能当前页面不让截（比如付款/隐私页面）。";
    }

    /** 行动：按 App 名字或包名打开应用（只打开，不登录、不操作里面）。v0.7.23 起委托 AppLauncher。 */
    public static String openApp(Context ctx, String nameOrPkg){
        return AppLauncher.open(ctx,nameOrPkg);
    }
}
