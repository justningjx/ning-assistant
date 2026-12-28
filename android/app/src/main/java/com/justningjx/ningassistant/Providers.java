package com.justningjx.ningassistant;


/** 免费模型服务商定义（小白的大脑，设置里选）。全部为 OpenAI 兼容接口，零第三方依赖。 */
public class Providers {
    public static class Provider {
        public String id, name, base, keyUrl, note; public String[] models; public boolean needsKey, vision;
        Provider(String id,String name,String base,String keyUrl,String note,boolean vision,String... models){
            this.id=id;this.name=name;this.base=base;this.keyUrl=keyUrl;this.note=note;this.vision=vision;this.models=models;
            this.needsKey=!id.equals("ollama") && !id.equals("mock") && !id.equals("local");
        }
    }
    public static final Provider[] ALL = {
        new Provider("gemini","Google Gemini（免费额度·需代理较慢）","https://generativelanguage.googleapis.com/v1beta/openai",
            "https://aistudio.google.com/apikey","AI Studio 免费申请 Key，Flash 免费层支持看图；大陆不可用，需可用地区",true,
            "gemini-2.0-flash","gemini-2.0-flash-lite","gemini-2.5-flash","gemini-2.5-flash-lite"),
        new Provider("groq","Groq（免费额度·极速·需代理）","https://api.groq.com/openai/v1",
            "https://console.groq.com/keys","注册即有免费额度，速度很快",false,
            "llama-3.3-70b-versatile","openai/gpt-oss-120b","openai/gpt-oss-20b","llama-3.1-8b-instant","qwen/qwen3-32b"),
        new Provider("openrouter","OpenRouter（免费+国外收费模型）","https://openrouter.ai/api/v1",
            "https://openrouter.ai/keys","带 :free 后缀免费；国外收费模型填同一个 Key 即可用，充值另有约5.5%手续费；大陆网络可能需自备网络",true,
            "openrouter/free","meta-llama/llama-3.3-70b-instruct:free","deepseek/deepseek-r1:free","deepseek/deepseek-r1-0528:free","google/gemma-3-27b-it:free","openai/gpt-oss-120b:free","qwen/qwen3-8b:free",
            "anthropic/claude-sonnet-5.6","anthropic/claude-opus-5.6","anthropic/claude-haiku-5.5","openai/gpt-6.2-sol","openai/gpt-6.1-terra","openai/gpt-6-luna","openai/gpt-6.3-astra","google/gemini-helium","google/gemini-3.8-flash","x-ai/grok-4.7","mistralai/mistral-5-nano"),
        new Provider("openai","OpenAI 直连（收费·国外）","https://api.openai.com/v1",
            "https://platform.openai.com/api-keys","填 OpenAI 官方 Key；大陆不可用，需自备网络与境外支付",true,
            "gpt-6.2-sol","gpt-6.1-terra","gpt-6-luna"),
        new Provider("anthropic","Anthropic Claude 直连（收费·国外）","https://api.anthropic.com/v1",
            "https://console.anthropic.com/settings/keys","填 Anthropic 官方 Key（OpenAI兼容端点）；大陆不可用，需自备网络与境外支付",true,
            "claude-sonnet-5.6","claude-opus-5.6","claude-haiku-5.5"),
        new Provider("xai","xAI Grok 直连（收费·国外）","https://api.x.ai/v1",
            "https://console.x.ai","填 xAI 官方 Key；大陆不可用，需自备网络与境外支付",true,
            "grok-4.7","grok-4.6"),
        new Provider("siliconflow","硅基流动（免费·国内直连·最快★推荐，首字通常1-3秒）","https://api.siliconflow.cn/v1",
            "https://cloud.siliconflow.cn/account/ak","小参数模型免费，国内可直连；新版pk-/旧版sk- Key都行；全功能见技能菜单",true,
            "Qwen/Qwen2.5-7B-Instruct","Qwen/Qwen3-8B","Qwen/Qwen3.5-4B","THUDM/glm-4-9b-chat","THUDM/GLM-4-9B-0414","THUDM/GLM-Z1-9B-0414","deepseek-ai/DeepSeek-R1-Distill-Qwen-7B","deepseek-ai/DeepSeek-R1-0528-Qwen3-8B","Qwen/Qwen2.5-Coder-7B-Instruct","internlm/internlm2_5-7b-chat","PaddlePaddle/PaddleOCR-VL-1.5","deepseek-ai/DeepSeek-OCR",
            "deepseek-ai/DeepSeek-V3.2","deepseek-ai/DeepSeek-V3","deepseek-ai/DeepSeek-R1","Qwen/Qwen3-30B-A3B-Instruct-2507","Qwen/Qwen3-32B","Qwen/Qwen2.5-72B-Instruct","Qwen/Qwen3-VL-30B-A3B-Instruct","Qwen/Qwen3-VL-32B-Instruct","Qwen/Qwen3-VL-8B-Instruct","THUDM/GLM-4.5-Air","moonshotai/Kimi-K2.6"),
        new Provider("zhipu","智谱 BigModel（免费·国内直连·快★推荐，首字通常1-3秒）","https://open.bigmodel.cn/api/paas/v4",
            "https://bigmodel.cn/usercenter/proj-mgmt/apikeys","GLM-4.7-Flash（文本200K）/GLM-4.6V-Flash（视觉，识图首选）等长期免费，需实名",true,
            "glm-4.7-flash","glm-4.6v-flash","glm-4.5-flash","glm-4-flash-250414"),
        new Provider("amd","AMD Token Factory（免费·国内直连）","https://developer.amd.com.cn/radeon/api/v1",
            "https://developer.amd.com.cn/radeon/tokenfactory","免费基础档每天1.0点、约20次/分钟、零点重置；千万别开积分兑换/翻倍档开关（开了当天首请求扣1积分）；新账号送100积分，建Key前只兑1分拿优惠码再到控制台兑换，其余保留；Beta服务禁止转售，模型以接口列表为准，可手动填模型名；不绑卡不付费。Key为rc-开头",true,
            "DeepSeek-V4-Flash","DeepSeek-V4.1-Flash","GLM-5.3-Flash","Qwen3.8-27B","Qwen3.8-Flash-Next","Qwen4-35B-A3B","Gemma-4-31B-IT","MiMo-V2.6-Flash","Hy4-flash","MiniCPM-V-4.7-35B-A3B","MiniCPM5-2B"),
        new Provider("modelscope","魔搭 ModelScope（免费额度·国内直连）","https://api-inference.modelscope.cn/v1",
            "https://modelscope.cn/my/myaccesstoken","注册用户每日免费调用额度（约2000次/天），需绑阿里云实名",false,
            "Qwen/Qwen3-8B","Qwen/Qwen3-32B","Qwen/Qwen3-Coder-480B-A35B-Instruct","Qwen/Qwen3-235B-A22B-Thinking-2507"),
        new Provider("dashscope","阿里云百炼（新人额度·国内直连）","https://dashscope.aliyuncs.com/compatible-mode/v1",
            "https://bailian.console.aliyun.com/","新人每模型约100万免费Token（90天，华北2北京）；额度用完会转付费，注意控制台余额/告警",true,
            "qwen-turbo","qwen-plus","qwen-max"),
        new Provider("ark","火山方舟·豆包（免费额度·国内直连）","https://ark.cn-beijing.volces.com/api/v3",
            "https://console.volcengine.com/ark/region:ark+cn-beijing/apiKey","每模型50万免费Token，需逐个开通模型；务必开「安心体验/用完即停」防转付费",true,
            "doubao-seed-2.0-lite","doubao-seed-2.0-mini","doubao-1-5-lite-32k-250115"),
        new Provider("qianfan","百度千帆·文心（免费模型·国内直连）","https://qianfan.baidubce.com/v2",
            "https://console.bce.baidu.com/qianfan/","ERNIE Speed/Lite 系列长期免费，需实名并开通服务",false,
            "ernie-speed-8k","ernie-speed-128k","ernie-lite-8k","ernie-lite-128k"),
        new Provider("hunyuan","腾讯混元（免费模型·国内直连）","https://api.hunyuan.cloud.tencent.com/v1",
            "https://cloud.tencent.com/product/hunyuan","hunyuan-lite 永久免费，需腾讯云实名并开通混元",false,
            "hunyuan-lite"),
        new Provider("ollama","Ollama 本地模型（完全免费）","http://10.0.2.2:11434/v1",
            "","电脑上运行 Ollama，手机填电脑局域网地址（设置里可改）",false,
            "llama3.2","qwen2.5:7b","qwen3:8b","deepseek-r1:7b","gemma3:4b"),
        new Provider("local","手机本机模型（离线·免费·没网没Key也能用）","",
            "","Qwen2.5 小模型下载到手机本地运行（设置→手机本机模型），工具调用弱于云端",false,
            "qwen2.5-1.5b","qwen2.5-0.5b"),
        new Provider("mock","演示模式（离线模拟）","","","不联网，先体验全部流程（含工具/记忆/选项按钮）",false,"demo"),
    };

    // ===== v0.7.45 模型目录：能力标签+价格备注（核实2026-12-28，价格以服务商官网为准）=====
    // 收费模型绝不自动切换/默认选中；手动选时界面弹确认；花费上限默认0时调用被拦截。
    static final java.util.Map<String,String> CATALOG=new java.util.HashMap<>();
    static {
        // 智谱免费推荐
        CATALOG.put("zhipu/glm-4.7-flash","★免费推荐·文本200K·免费");
        CATALOG.put("zhipu/glm-4.6v-flash","★免费推荐·视觉·免费（识图首选）");
        CATALOG.put("zhipu/glm-4.5-flash","免费·文本·免费");
        CATALOG.put("zhipu/glm-4-flash-250414","免费·文本·免费");
        // 硅基免费
        CATALOG.put("siliconflow/Qwen/Qwen3-8B","★免费推荐·文本·免费");
        CATALOG.put("siliconflow/Qwen/Qwen3.5-4B","免费·文本·免费");
        CATALOG.put("siliconflow/Qwen/Qwen2.5-7B-Instruct","免费·文本·免费");
        CATALOG.put("siliconflow/THUDM/GLM-4-9B-0414","免费·文本·免费");
        CATALOG.put("siliconflow/THUDM/GLM-Z1-9B-0414","免费·推理·免费");
        CATALOG.put("siliconflow/deepseek-ai/DeepSeek-R1-0528-Qwen3-8B","免费·推理·免费");
        CATALOG.put("siliconflow/PaddlePaddle/PaddleOCR-VL-1.5","免费·认字OCR·免费");
        CATALOG.put("siliconflow/deepseek-ai/DeepSeek-OCR","免费·认字OCR·免费");
        // 硅基收费（$/百万token 输入/输出，2026-12-27核实口径，以官网为准）
        CATALOG.put("siliconflow/deepseek-ai/DeepSeek-V3.2","收费·文本·$0.598/$0.897");
        CATALOG.put("siliconflow/deepseek-ai/DeepSeek-V3","收费·文本·$0.299/$1.196");
        CATALOG.put("siliconflow/deepseek-ai/DeepSeek-R1","收费·推理·$0.598/$2.391");
        CATALOG.put("siliconflow/Qwen/Qwen3-30B-A3B-Instruct-2507","收费·文本·$0.105/$0.418");
        CATALOG.put("siliconflow/Qwen/Qwen3-32B","收费·文本·$0.149/$0.598");
        CATALOG.put("siliconflow/Qwen/Qwen2.5-72B-Instruct","收费·文本·$0.617/$0.617");
        CATALOG.put("siliconflow/Qwen/Qwen3-VL-30B-A3B-Instruct","收费·视觉·$0.105/$0.418");
        CATALOG.put("siliconflow/Qwen/Qwen3-VL-32B-Instruct","收费·视觉·$0.149/$0.598");
        CATALOG.put("siliconflow/Qwen/Qwen3-VL-8B-Instruct","收费·视觉·$0.075/$0.299");
        CATALOG.put("siliconflow/THUDM/GLM-4.5-Air","收费·文本·$0.149/$0.897");
        CATALOG.put("siliconflow/moonshotai/Kimi-K2.6","收费·文本/代码·约$0.97/$4.04");
        // AMD Token Factory 免费（2026-12-28查证，模型以 GET /v1/models 为准）
        CATALOG.put("amd/DeepSeek-V4-Flash","★免费推荐·文本·免费（每天1.0点）");
        CATALOG.put("amd/GLM-5.3-Flash","★免费推荐·文本·免费（每天1.0点）");
        CATALOG.put("amd/Qwen3.8-27B","免费·文本·免费");
        CATALOG.put("amd/Gemma-4-31B-IT","免费·视觉·免费");
        CATALOG.put("amd/MiniCPM-V-4.7-35B-A3B","免费·视觉·免费");
        // OpenRouter / Gemini
        CATALOG.put("openrouter/openrouter/free","★免费推荐·文本·免费路由器（每日50次）");
        CATALOG.put("openrouter/google/gemma-3-27b-it:free","免费·视觉·免费");
        CATALOG.put("gemini/gemini-2.0-flash","免费·视觉·免费层（大陆不可用）");
        CATALOG.put("gemini/gemini-2.5-flash","免费·视觉·免费层（大陆不可用）");
        // v0.7.46 国外收费（OpenRouter官方models API 2026-12-28核实，$/百万token 输入/输出，以官网为准；充值另有约5.5%手续费）
        CATALOG.put("openrouter/anthropic/claude-sonnet-5.6","收费·国外·视觉/文本·$2/$10");
        CATALOG.put("openrouter/anthropic/claude-opus-5.6","收费·国外·视觉/文本·$4/$20");
        CATALOG.put("openrouter/anthropic/claude-haiku-5.5","收费·国外·视觉/文本·$0.10/$0.50");
        CATALOG.put("openrouter/openai/gpt-6.2-sol","收费·国外·视觉/文本·$2/$10");
        CATALOG.put("openrouter/openai/gpt-6.1-terra","收费·国外·视觉/文本·$1/$5");
        CATALOG.put("openrouter/openai/gpt-6-luna","收费·国外·视觉/文本·$0.10/$0.50");
        CATALOG.put("openrouter/openai/gpt-6.3-astra","收费·国外·视觉/文本·$8/$40");
        CATALOG.put("openrouter/google/gemini-helium","收费·国外·视觉/文本·$1.50/$7.50");
        CATALOG.put("openrouter/google/gemini-3.8-flash","收费·国外·视觉/文本·$0.825/$4.125");
        CATALOG.put("openrouter/x-ai/grok-4.7","收费·国外·视觉/文本·$2/$6");
        CATALOG.put("openrouter/mistralai/mistral-5-nano","收费·国外·视觉/文本·$0.042/$0.12");
        // 直连（价格参考同档官方价，2026-12-28核实口径，以各官网为准）
        CATALOG.put("openai/gpt-6.2-sol","收费·国外直连·视觉/文本·$2/$10");
        CATALOG.put("openai/gpt-6.1-terra","收费·国外直连·视觉/文本·$1/$5");
        CATALOG.put("openai/gpt-6-luna","收费·国外直连·视觉/文本·$0.10/$0.50");
        CATALOG.put("anthropic/claude-sonnet-5.6","收费·国外直连·视觉/文本·$2/$10");
        CATALOG.put("anthropic/claude-opus-5.6","收费·国外直连·视觉/文本·$4/$20");
        CATALOG.put("anthropic/claude-haiku-5.5","收费·国外直连·视觉/文本·$0.10/$0.50");
        CATALOG.put("xai/grok-4.7","收费·国外直连·视觉/文本·$2/$6");
        CATALOG.put("xai/grok-4.6","收费·国外直连·视觉/文本·$2/$6");

    }
    public static String catalogNote(String provId,String model){
        String n=CATALOG.get(provId+"/"+model);
        if(n!=null) return n;
        if("amd".equals(provId)) return "免费·文本·免费（模型以接口列表为准）";
        if(model!=null&&model.endsWith(":free")) return "免费·文本·免费";
        if("ollama".equals(provId)||"local".equals(provId)||"mock".equals(provId)) return "免费·本机·免费";
        return "免费额度/以官网为准";
    }
    public static boolean isPaid(String provId,String model){
        String n=CATALOG.get(provId+"/"+model);
        return n!=null&&n.startsWith("收费");
    }
    public static String modelLabel(String provId,String model){
        return model+"  ["+catalogNote(provId,model)+"]";
    }
    /** 分组只分两组（主人2026-12-28定版，简洁）：0免费 1收费（国外收费并入收费组，备注标国外） */
    public static int groupOf(String provId,String model){
        return catalogNote(provId,model).startsWith("收费")?1:0;
    }
    public static boolean isRecommended(String provId,String model){
        return catalogNote(provId,model).contains("推荐");
    }
    public static Provider byId(String id){
        for(Provider p:ALL) if(p.id.equals(id)) return p;
        return ALL[0];
    }

}
