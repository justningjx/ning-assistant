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
            "https://aistudio.google.com/apikey","AI Studio 免费申请 Key，每日有免费额度，支持看图",true,
            "gemini-2.0-flash","gemini-2.0-flash-lite","gemini-2.5-flash","gemini-2.5-flash-lite"),
        new Provider("groq","Groq（免费额度·极速·需代理）","https://api.groq.com/openai/v1",
            "https://console.groq.com/keys","注册即有免费额度，速度很快",false,
            "llama-3.3-70b-versatile","openai/gpt-oss-120b","openai/gpt-oss-20b","llama-3.1-8b-instant","qwen/qwen3-32b"),
        new Provider("openrouter","OpenRouter（免费模型）","https://openrouter.ai/api/v1",
            "https://openrouter.ai/keys","带 :free 后缀的模型免费",true,
            "meta-llama/llama-3.3-70b-instruct:free","deepseek/deepseek-r1:free","deepseek/deepseek-r1-0528:free","google/gemma-3-27b-it:free","openai/gpt-oss-120b:free","qwen/qwen3-8b:free"),
        new Provider("siliconflow","硅基流动（免费·国内直连·最快★推荐，首字通常1-3秒）","https://api.siliconflow.cn/v1",
            "https://cloud.siliconflow.cn/account/ak","小参数模型免费，国内可直连；新版pk-/旧版sk- Key都行；全功能见技能菜单",true,
            "Qwen/Qwen2.5-7B-Instruct","Qwen/Qwen3-8B","THUDM/glm-4-9b-chat","THUDM/GLM-4-9B-0414","THUDM/GLM-Z1-9B-0414","deepseek-ai/DeepSeek-R1-Distill-Qwen-7B","deepseek-ai/DeepSeek-R1-0528-Qwen3-8B","Qwen/Qwen2.5-Coder-7B-Instruct","internlm/internlm2_5-7b-chat","Qwen/Qwen2-VL-7B-Instruct"),
        new Provider("zhipu","智谱 BigModel（免费·国内直连·快★推荐，首字通常1-3秒）","https://open.bigmodel.cn/api/paas/v4",
            "https://bigmodel.cn/usercenter/proj-mgmt/apikeys","GLM-4.7-Flash 等输入输出均免费，需实名，标准 API Key",true,
            "glm-4.7-flash","glm-4-flash-250414","glm-4.6v-flash"),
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
    public static Provider byId(String id){
        for(Provider p:ALL) if(p.id.equals(id)) return p;
        return ALL[0];
    }

}
