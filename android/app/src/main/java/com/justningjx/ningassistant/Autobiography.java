package com.justningjx.ningassistant;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 人生大事记 / 自传回忆（v0.7.8，照大哥截图）：
 * 通话久不聊时小白主动问要不要写自传；话题童年/求学/工作/家人/转折；
 * 温和追问（先接住感受、再问年纪阶段、再问后来），不逼问、不评判；
 * 每段往事只存本机，最后按话题整理成书导出。
 * 纯本机规则，不走大模型也能聊；用户原话就是书稿素材，不编造。
 */
public class Autobiography {
    public static final String[] TOPICS = {"童年记忆","求学岁月","工作与选择","家人与朋友","人生的转折"};
    public static final String[] TOPIC_OPENERS = {
        "从童年说起吧。小时候，家里是什么模样？有没有一件到现在还记得很清楚的小事？",
        "聊聊求学岁月吧。那时的课堂与伙伴，还记得吗？哪位老师或同学让你印象最深？",
        "说说工作与选择吧。初入社会时，有哪些难忘的事？第一份工作是怎样开始的？",
        "聊聊家人与朋友吧。这一路走来，有哪些珍重的相遇？谁对你的影响最大？",
        "说说人生的转折吧。有没有一个决定或一次变故，让后来的路不一样了？"
    };
    /** 人生大事记时间线（照截图：从童年到100岁之后，点卡片翻阅往事）。 */
    public static final String[][] STAGES = {
        {"我的童年","小时候，家里是什么模样？"},
        {"10","那时的课堂与伙伴，还记得吗？"},
        {"20","初入社会时，有哪些难忘的事？"},
        {"30","三十岁之后，哪些经历仍记得？"},
        {"40","在陌生的城市，怎样安下了家？"},
        {"50","那时有哪些重要的转折？"},
        {"60","这些年，有哪些难忘的人和事？"},
        {"70","一路走来，有哪些珍重的相遇？"},
        {"80","有哪些故事，还想讲给家人听？"},
        {"90","这些年，什么让您最感欣慰？"},
        {"100","这一生，最想留下哪段回忆？"},
        {"未知年岁","用法说明：怎样留下人生…"}
    };
    /** 每个话题的追问角度（照截图下方小胶囊，点选继续聊）。 */
    public static final String[][] FOLLOWUPS = {
        {"小时候的家","那时的心情","这件事后来怎样了"},
        {"课堂与伙伴","一位难忘的老师","毕业后的去向"},
        {"第一份工作","做过的选择","最难的一段日子"},
        {"最亲近的人","一次珍重的相遇","没说出口的话"},
        {"那个决定","转折之后的变化","如今再看那件事"}
    };
    public static final String IDLE_PROMPT =
        "咱们就这样安安静静待着也挺好。要不，我陪你聊聊从前？把你的故事一段段讲给我听，"
        +"我帮你整理成一本属于你自己的自传。想从童年说起，还是先聊聊家人？不想聊也没关系，咱们接着随便说话。";
    public static final String INTRO =
        "从一段往事说起，或聊聊人生感悟，我来整理成书。\n"
        +"不用想好怎么说，想到哪儿说到哪儿就行；我会慢慢问，你慢慢讲。"
        +"每一段都只存在这台手机上，攒多了就能导出成一本书。";

    public static boolean wantsBio(String text){
        if(text==null) return false;
        String s=text.trim();
        return s.matches(".*(写自传|自传|人生大事记|回忆过往|讲讲我(的)?故事|整理成书|写一本书|人生故事).*");
    }
    public static boolean declines(String text){
        if(text==null) return false;
        String s=text.trim();
        return s.matches("^(不用了|不要|不想聊|先不聊|算了|别聊这个|换个话题|不写|没兴趣)[。！! ]*$")
            || s.contains("不想写自传") || s.contains("别问了");
    }
    public static boolean agrees(String text){
        if(text==null) return false;
        String s=text.trim();
        return s.matches("^(好|好啊|好呀|行|可以|嗯|嗯嗯|来吧|聊聊|写吧|好嘞|愿意|想写)[。！! ]*$")
            || topicOf(s)!=null;
    }
    public static boolean wantsBook(String text){
        if(text==null) return false;
        String s=text.trim();
        return s.matches(".*(整理成书|导出|先整理|看看书稿|成书).*");
    }
    public static String topicOf(String text){
        if(text==null) return null;
        String s=text.trim();
        for(String t:TOPICS) if(s.contains(t)) return t;
        if(s.matches(".*(童年|小时候|儿时).*")) return TOPICS[0];
        if(s.matches(".*(求学|上学|学校|老师|同学).*")) return TOPICS[1];
        if(s.matches(".*(工作|上班|职业|打工|创业).*")) return TOPICS[2];
        if(s.matches(".*(家人|朋友|父母|奶奶|爷爷|妈妈|爸爸).*")) return TOPICS[3];
        if(s.matches(".*(转折|决定|变故|后来的人生).*")) return TOPICS[4];
        return null;
    }
    public static int topicIndex(String topic){
        for(int i=0;i<TOPICS.length;i++) if(TOPICS[i].equals(topic)) return i;
        return 0;
    }
    public static String opener(String topic){ return TOPIC_OPENERS[topicIndex(topic)]; }

    /**
     * 温和追问（照截图哲予思的聊法）：先谢谢愿意讲、接住这段的感受，
     * 再问一个具体问题（年纪阶段/后来怎样/如今再看），一次只问一个，不逼问。
     * turn 是本话题已聊轮次，轮换追问角度。
     */
    public static String gentleReply(String topic,String story,int turn){
        String s=story==null?"":story.trim();
        String head;
        if(turn<=0) head="谢谢你愿意把这一段讲给我听。";
        else if(turn==1) head="嗯，我听着呢，这一段我记下来了。";
        else head="这一段也记好了，慢慢说，不着急。";
        String q;
        switch(turn%4){
            case 0: q="我想先问一句：这段大概是你多大年纪、什么阶段的事？是还没上学，还是上学时候的？"; break;
            case 1: q="后来呢？这件事之后，家里人有没有再提起过，还是就这么过去了，只有你自己一直记着？"; break;
            case 2: q="那时候你心里是什么感受？现在再想起这一段，想法和当年一样吗？"; break;
            default: q="这一段里，有没有哪句话、哪个人，到现在还留在你心里？"; break;
        }
        if(s.length()<=6) // 只说了个开头，轻轻引他展开
            return head+"你慢慢说，那时候是什么情景？身边都有谁？";
        return head+q;
    }
    public static String[] chips(String topic){
        String[] f=FOLLOWUPS[topicIndex(topic)];
        return new String[]{f[0],f[1],f[2],"换个话题","先整理成书"};
    }

    // ---- 判定习惯：不想被打扰绝不话唠，喜欢聊才主动 ----
    /** 明确不想被打扰：别打扰/不要主动/安静点/话太多了。命中即长期静默，直到用户自己改口。 */
    public static boolean wantsNoDisturb(String text){
        if(text==null) return false;
        return text.trim().matches(".*(别打扰|不要打扰|不想被打扰|不要主动|别主动|安静点|安静一点|话太多了|太话唠|别话唠|少说话).*");
    }
    /** 明确喜欢聊：喜欢聊天/多陪我聊聊/主动找我聊。 */
    public static boolean wantsChatty(String text){
        if(text==null) return false;
        return text.trim().matches(".*(喜欢聊天|多陪我聊|陪我聊聊|主动找我聊|可以主动|多跟我说话|爱聊天).*");
    }
    /**
     * 习惯分：正=喜欢聊，负=不想被打扰。信号来自真实行为，不猜：
     * 历史用户消息多/长、通话久、愿意讲往事 -> 加分；拒绝、短答、通话很快挂断 -> 减分。
     * 只有分数达到喜欢聊门槛（>=2）才允许通话闲置时主动开口问自传；
     * 未知/偏安静一律不主动，绝不话唠。拒绝过一次长期冷却（30天），明确别打扰则永久静默。
     */
    public static boolean canPromptIdle(boolean noDisturb,int habitScore,long lastPromptTs,long now){
        if(noDisturb) return false;
        if(habitScore<2) return false;
        if(lastPromptTs>0 && now-lastPromptTs<3L*24*3600*1000) return false; // 3天内问过不再问
        return true;
    }
    /** 从已有聊天历史估习惯：聊得多、说得长，多半喜欢聊；几乎没聊过则未知（不主动）。 */
    public static int habitFromHistory(int userMsgCount,int userTotalChars){
        if(userMsgCount>=20 || userTotalChars>=1500) return 3;
        if(userMsgCount>=8 || userTotalChars>=500) return 2;
        if(userMsgCount>=3) return 1;
        return 0;
    }
    /** 单轮回应信号：长讲述+1，极短敷衍-1，普通0。 */
    public static int turnSignal(String text){
        if(text==null) return 0;
        int n=text.trim().length();
        if(n>=30) return 1;
        if(n<=2) return -1;
        return 0;
    }

    /** 整理成书：按话题分章，用户原话成段，附时间线；不添油加醋编造。 */
    public static String bookText(List<Store.LifeStory> stories){
        StringBuilder sb=new StringBuilder();
        sb.append("# 人生大事记\n\n");
        sb.append("——一段段往事，慢慢讲，慢慢记。\n\n");
        sb.append("整理于 ").append(new SimpleDateFormat("yyyy年M月d日",Locale.CHINA).format(new Date()))
          .append("，共 ").append(stories.size()).append(" 段往事。\n");
        if(stories.isEmpty()){
            sb.append("\n（还没有记下往事。和小白聊聊童年、求学、工作、家人或人生的转折，这里就会慢慢长成一本书。）\n");
            return sb.toString();
        }
        for(String topic:TOPICS){
            List<Store.LifeStory> in=new ArrayList<>();
            for(Store.LifeStory st:stories) if(topic.equals(st.topic)) in.add(st);
            if(in.isEmpty()) continue;
            sb.append("\n## ").append(topic).append("\n");
            for(Store.LifeStory st:in){
                sb.append("\n");
                if(st.stage!=null && !st.stage.isEmpty())
                    sb.append("**").append(st.stage).append("**\n\n");
                sb.append(st.text.trim()).append("\n");
            }
        }
        // 未归类话题兜底
        List<Store.LifeStory> other=new ArrayList<>();
        for(Store.LifeStory st:stories){
            boolean known=false; for(String t:TOPICS) if(t.equals(st.topic)) known=true;
            if(!known) other.add(st);
        }
        if(!other.isEmpty()){
            sb.append("\n## 其他往事\n");
            for(Store.LifeStory st:other) sb.append("\n").append(st.text.trim()).append("\n");
        }
        sb.append("\n---\n（由小白陪聊整理，故事只存在你的手机上。）\n");
        return sb.toString();
    }
}
