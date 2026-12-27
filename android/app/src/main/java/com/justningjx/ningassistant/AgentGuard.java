package com.justningjx.ningassistant;

import java.util.Locale;

/**
 * v0.7.18 审批守卫（借鉴 Rakazo Ask/Auto/Never + 黑白名单 + 花费上限的思路，原创实现）。
 * 三档审批模式：
 *   ask          问我：安全动作直接做，需谨慎/危险动作先弹窗问主人；
 *   auto_safe    自动安全：安全+需谨慎直接做，危险动作弹窗问；
 *   never_danger 禁止危险：危险动作一律不做（需谨慎弹窗问）。
 * 铁律（任何模式都不放行）：付款/支付/转账/下单/充值、代登录/输密码/验证码、
 * 花费超过主人设定的上限（默认 0 元，零花费）、命中主人黑名单的词/App。
 */
public class AgentGuard {
    public static final int SAFE = 0, CAUTION = 1, DANGER = 2;
    public static final int ALLOW = 0, ASK = 1, DENY = 2;

    public static class Decision {
        public int action; public int level; public String reason;
        Decision(int a, int l, String r){ action=a; level=l; reason=r; }
    }

    /** 任何模式都不自动做的词：钱与账号。 */
    static final String[] HARD_DENY = {
        "付款","支付","转账","下单","充值","提现","借款","贷款","红包","打赏",
        "密码","验证码","登录账号","代登录","刷脸","指纹支付","确认订单","提交订单","立即购买","去结算"
    };
    /** 危险：删数据、点屏幕上的东西等，至少要问。 */
    static final String[] DANGER_WORDS = {
        "删除","清空","清除","卸载","格式化","发送消息","发帖","发布","评论","点赞","关注","取关"
    };

    public static String modeLabel(String mode){
        if("auto_safe".equals(mode)) return "自动安全";
        if("never_danger".equals(mode)) return "禁止危险";
        return "问我";
    }

    /** 工具本身的风险等级（不看参数）。 */
    public static int toolLevel(String name){
        switch(name==null?"":name){
            case "delete_chat": return DANGER;
            case "ui_action": return CAUTION;      // 返回/主页/滑动安全，点击在参数层再升
            case "screen_read": return CAUTION;    // 读屏涉及隐私
            case "open_app": return CAUTION;
            case "connector_open": case "connector_search": return CAUTION;
            case "fetch": return CAUTION;          // 抓任意网址
            case "channel": return CAUTION;        // 向外部通道发送（参数层 send 再升危险）
            case "browser": return CAUTION;
            case "skill_manage": return CAUTION;   // 导入技能会注入系统提示
            case "siliconflow": return CAUTION;    // 云端调用（付费另有零花费拦截）
            default: return SAFE;
        }
    }

    /** 会真正动到外部 App/账号/钱的工具，铁律与黑名单只管这类；查资料/记笔记不受影响。 */
    static boolean isActionTool(String name){
        return "ui_action".equals(name)||"open_app".equals(name)
            ||"connector_open".equals(name)||"connector_search".equals(name)
            ||"delete_chat".equals(name)||"channel".equals(name)
            ||"skill_manage".equals(name)||"siliconflow".equals(name);
    }

    public static Decision decide(Store store, String toolName, String argsText){
        String args = argsText==null?"":argsText;
        String lower = args.toLowerCase(Locale.ROOT);
        boolean action = isActionTool(toolName);
        // 1) 铁律：钱与账号，任何模式都不自动做（只拦真正动手的工具，搜索/记笔记照常）
        if(action) for(String w:HARD_DENY)
            if(args.contains(w))
                return new Decision(DENY, DANGER, "涉及「"+w+"」，小白不代办，请主人自己在官方页面确认（零花费铁律）。");
        // 2) 主人黑名单（逗号/空格分隔的词或 App 名）
        if(action) for(String w:store.blacklistWords())
            if(!w.isEmpty() && (args.contains(w) || lower.contains(w.toLowerCase(Locale.ROOT))))
                return new Decision(DENY, DANGER, "命中主人黑名单「"+w+"」，已拦下。可在「小白管家 → 审批与安全」里改黑名单。");
        // 3) 花费上限（默认 0 元）：动手类工具参数里出现金额且超过上限就拦
        int cap = store.spendCapYuan();
        if(!action) cap = Integer.MAX_VALUE;
        java.util.regex.Matcher m = java.util.regex.Pattern
            .compile("(\\d+(?:\\.\\d+)?)\\s*(元|块钱|人民币|¥|￥)").matcher(args);
        while(m.find()){
            try{
                double amt = Double.parseDouble(m.group(1));
                if(amt > cap)
                    return new Decision(DENY, DANGER, "金额 "+m.group(0)+" 超过主人设定的花费上限 "+cap+" 元，已拦下。");
            }catch(Exception ignored){}
        }
        // 4) 风险等级：工具等级 + 参数危险词升级
        int level = toolLevel(toolName);
        if("ui_action".equals(toolName) && (args.contains("click")||args.contains("点击")||args.contains("tap")))
            level = DANGER;
        if(action) for(String w:DANGER_WORDS)
            if(args.contains(w) && level<CAUTION) level = CAUTION;
        if("delete_chat".equals(toolName)) level = DANGER;
        if("channel".equals(toolName) && args.contains("\"send\"")) level = DANGER; // 外发消息至少问主人
        if("skill_manage".equals(toolName) && args.contains("\"import\"")) level = DANGER;
        // 5) 按审批模式路由
        String mode = store.approvalMode();
        if(level==SAFE) return new Decision(ALLOW, level, "安全动作");
        if(level==DANGER){
            if("never_danger".equals(mode))
                return new Decision(DENY, level, "当前是「禁止危险」模式，这个动作不做。想做请在「小白管家 → 审批与安全」改模式，或主人自己操作。");
            return new Decision(ASK, level, "危险动作，需要主人点头");
        }
        // CAUTION
        if("auto_safe".equals(mode)) return new Decision(ALLOW, level, "自动安全模式放行");
        return new Decision(ASK, level, "需谨慎动作，先问主人");
    }

    public static String levelLabel(int level){
        return level==DANGER?"危险":level==CAUTION?"需谨慎":"安全";
    }
}
