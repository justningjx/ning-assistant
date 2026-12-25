package com.justningjx.ningassistant;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** OpenAI 兼容聊天客户端：支持 SSE 流式输出与图片（视觉模型）。 */
public class ChatClient {
    public interface OnToken { void token(String partial); }

    public static String systemPrompt(Providers.Partner p, Store store){
        return "你是"+p.name+"，角色是"+p.role+"。性格："+p.personality+"\n"
            +"你是一个能干活的个人 AI 助手，风格像一位靠谱的朋友：先把事情做完再汇报，"
            +"能自己查证的先查证，不编造事实；不确定就明说。用中文回答，简洁有用，适当用列表。\n\n"
            +"【工具】需要实时信息或执行动作时，输出一行工具调用（只能一行，不要加解释），格式：\n"
            +"[[TOOL: 工具名 {\"参数\":\"值\"}]]\n"
            +"可用工具：time（当前时间，无参数 {}）、calc（计算器 {\"expr\":\"1+2*3\"}）、"
            +"weather（天气 {\"city\":\"章丘\"}）、fetch（抓网页文本 {\"url\":\"https://...\"}）、"
            +"note（记笔记 {\"text\":\"...\"}）、notes（列出笔记 {}）、"
            +"remind（定时提醒 {\"minutes\":10,\"text\":\"...\"}）、"
            +"remember（记住用户信息 {\"text\":\"用户喜欢...\"}）、goal（新建目标 {\"title\":\"...\"}）。\n"
            +"工具结果会以【工具结果】返回，然后你再继续回答。一次只调用一个工具。\n\n"
            +"【选项按钮】当你需要用户在几个选项里选时，在回答最后单独一行写：[[OPTIONS: 选项一 | 选项二]]，"
            +"界面会变成可点按钮。不要滥用，只在真的需要选择时用。"
            + connectorBlock(store)
            + store.memoryBlock();
    }

    static String connectorBlock(Store store){
        String connected = store.connectedConnectorsText();
        if(connected.isEmpty()) return "";
        return "\n\n【已连接的平台】"+connected+"。用户想在这些平台搜东西/看内容时，"
            +"用 connector_search / connector_open 工具生成官方链接给用户点开；"
            +"发布、下单、付款等动作必须由用户本人在平台页面确认，你不要代办。";
    }

    /** messages: [role, content] 列表；imageBase64 可为 null。流式回调 partial 全文。 */
    public static String chat(Store store, Providers.Partner p, List<String[]> history,
                              String imageBase64, OnToken onToken) throws Exception {
        return chatCustom(store, p, systemPrompt(p, store), history, imageBase64, onToken);
    }

    /** 自定义系统提示版：伙伴互联群聊 / 协作项目用（伙伴之间互相沟通）。 */
    public static String chatCustom(Store store, Providers.Partner p, String system,
                              List<String[]> history, String imageBase64, OnToken onToken) throws Exception {
        Providers.Provider prov = Providers.byId(p.providerId);
        if(prov.id.equals("mock")) return mockCustom(p, history, onToken);
        String key = store.apiKey(prov.id);
        if(!prov.id.equals("ollama") && key.isEmpty())
            throw new Exception("还没填 "+prov.name+" 的 Key。去「设置」页免费申请并填入，或把伙伴模型改成演示模式。");
        String base = prov.id.equals("ollama") ? store.prefs.getString("ollama_base", prov.base) : prov.base;
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role","system").put("content", system));
        for(int i=0;i<history.size();i++){
            String[] m = history.get(i);
            boolean lastUser = i==history.size()-1 && m[0].equals("user") && imageBase64!=null;
            if(lastUser && prov.vision){
                JSONArray content = new JSONArray();
                content.put(new JSONObject().put("type","text").put("text", m[1]));
                content.put(new JSONObject().put("type","image_url")
                    .put("image_url", new JSONObject().put("url","data:image/jpeg;base64,"+imageBase64)));
                msgs.put(new JSONObject().put("role","user").put("content", content));
            } else {
                String text = m[1];
                if(lastUser && !prov.vision) text += "\n（用户附了一张图片，但当前模型不支持看图，请说明并请用户描述图片内容。）";
                msgs.put(new JSONObject().put("role",m[0]).put("content", text));
            }
        }
        JSONObject body = new JSONObject().put("model",p.model).put("messages",msgs).put("stream",true);
        HttpURLConnection c = (HttpURLConnection)new URL(base+"/chat/completions").openConnection();
        c.setRequestMethod("POST"); c.setConnectTimeout(20000); c.setReadTimeout(180000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type","application/json");
        c.setRequestProperty("Authorization","Bearer "+(key.isEmpty()?"ollama":key));
        try(OutputStream os=c.getOutputStream()){ os.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        int code = c.getResponseCode();
        if(code>=400){
            String resp = new String(readAll(c.getErrorStream()), StandardCharsets.UTF_8);
            throw new Exception(prov.name+" 请求失败 HTTP "+code+"："+resp.substring(0,Math.min(300,resp.length())));
        }
        String type = c.getContentType()==null?"":c.getContentType();
        if(!type.contains("text/event-stream")){
            String resp = new String(readAll(c.getInputStream()), StandardCharsets.UTF_8);
            String out = new JSONObject(resp).getJSONArray("choices").getJSONObject(0)
                            .getJSONObject("message").getString("content");
            if(onToken!=null) onToken.token(out);
            return out;
        }
        StringBuilder full = new StringBuilder();
        BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
        String line;
        while((line=br.readLine())!=null){
            if(!line.startsWith("data:")) continue;
            String data = line.substring(5).trim();
            if(data.equals("[DONE]")) break;
            try{
                JSONArray choices = new JSONObject(data).optJSONArray("choices");
                if(choices==null || choices.length()==0) continue;
                JSONObject delta = choices.getJSONObject(0).optJSONObject("delta");
                if(delta==null) continue;
                String piece = delta.optString("content","");
                if(!piece.isEmpty()){
                    full.append(piece);
                    if(onToken!=null) onToken.token(full.toString());
                }
            }catch(Exception ignored){}
        }
        return full.toString();
    }


    static String mockCustom(Providers.Partner p, List<String[]> history, OnToken onToken) throws Exception {
        String last = history.isEmpty()?"":history.get(history.size()-1)[1];
        String topic = last.length()>120 ? last.substring(0,120)+"…" : last;
        String out = "（演示模式）我是"+p.name+"（"+p.role+"）。关于「"+topic+"」，"
            +"我先从"+p.role+"的角度说：先把目标和约束说清楚，再分工推进，最后汇总检查。"
            +"填入免费 Key 后，我会用 "+p.model+" 真正思考，并和其他伙伴互相讨论补充。";
        if(onToken!=null){
            StringBuilder sb=new StringBuilder();
            for(int i=0;i<out.length();i+=4){
                sb.append(out.substring(i,Math.min(out.length(),i+4)));
                onToken.token(sb.toString());
                Thread.sleep(10);
            }
        }
        return out;
    }

    static String mockReply(List<String[]> history, OnToken onToken) throws Exception {
        String last = history.isEmpty()?"":history.get(history.size()-1)[1];
        String out;
        if(last.contains("【工具结果】")){
            String result = last.substring(last.indexOf("【工具结果】")+6).trim();
            out = "查到了："+result+"\n\n（演示模式）填入免费 Key 后，我会用真正的大模型思考回答。\n[[OPTIONS: 再查一个 | 换个话题]]";
        } else if(last.contains("几点") || last.contains("时间") || last.contains("日期")){
            out = "[[TOOL: time {}]]";
        } else if(last.matches(".*[0-9]+\\s*[-+*/x×]\\s*[0-9]+.*")){
            String expr = last.replaceAll("[^0-9+\\-*/(). ]","").trim();
            out = "[[TOOL: calc {\"expr\":\""+expr+"\"}]]";
        } else if(last.contains("天气")){
            String city = last.replaceAll(".*?(北京|上海|广州|深圳|济南|章丘|杭州|成都|西安|武汉).*","$1");
            if(city.equals(last)) city="北京";
            out = "[[TOOL: weather {\"city\":\""+city+"\"}]]";
        } else if(last.contains("提醒我")){
            out = "[[TOOL: remind {\"minutes\":1,\"text\":\"演示提醒：你让我提醒你的事\"}]]";
        } else {
            out = "（演示回复）已收到：「"+last.substring(0,Math.min(80,last.length()))+"」。\n"
                +"我是演示模式，可以试试问我「现在几点」「123*456 等于多少」「章丘天气怎么样」，"
                +"或说「记住我喜欢喝茶」。去「设置」填入免费 Key 后，我就能真正思考了。\n"
                +"[[OPTIONS: 现在几点 | 章丘天气怎么样]]";
        }
        // 模拟流式打字
        if(onToken!=null){
            StringBuilder sb=new StringBuilder();
            for(int i=0;i<out.length();i+=4){
                sb.append(out.substring(i,Math.min(out.length(),i+4)));
                onToken.token(sb.toString());
                Thread.sleep(12);
            }
        }
        return out;
    }

    static byte[] readAll(InputStream is) throws Exception {
        if(is==null) return new byte[0];
        ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] buf=new byte[8192]; int n;
        while((n=is.read(buf))>0) o.write(buf,0,n);
        return o.toByteArray();
    }
}
