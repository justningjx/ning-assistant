package com.justningjx.ningassistant;


/** 免费模型服务商定义（小白的大脑，设置里选）。全部为 OpenAI 兼容接口，零第三方依赖。 */
public class Providers {
    public static class Provider {
        public String id, name, base, keyUrl, note; public String[] models; public boolean needsKey, vision;
        Provider(String id,String name,String base,String keyUrl,String note,boolean vision,String... models){
            this.id=id;this.name=name;this.base=base;this.keyUrl=keyUrl;this.note=note;this.vision=vision;this.models=models;
            this.needsKey=!id.equals("ollama") && !id.equals("mock");
        }
    }
    public static final Provider[] ALL = {
        new Provider("gemini","Google Gemini（免费额度）","https://generativelanguage.googleapis.com/v1beta/openai",
            "https://aistudio.google.com/apikey","AI Studio 免费申请 Key，每日有免费额度，支持看图",true,
            "gemini-2.0-flash","gemini-2.0-flash-lite","gemini-2.5-flash","gemini-2.5-flash-lite"),
        new Provider("groq","Groq（免费额度·极速）","https://api.groq.com/openai/v1",
            "https://console.groq.com/keys","注册即有免费额度，速度很快",false,
            "llama-3.3-70b-versatile","openai/gpt-oss-120b","openai/gpt-oss-20b","llama-3.1-8b-instant","qwen/qwen3-32b"),
        new Provider("openrouter","OpenRouter（免费模型）","https://openrouter.ai/api/v1",
            "https://openrouter.ai/keys","带 :free 后缀的模型免费",true,
            "meta-llama/llama-3.3-70b-instruct:free","deepseek/deepseek-r1:free","deepseek/deepseek-r1-0528:free","google/gemma-3-27b-it:free","openai/gpt-oss-120b:free","qwen/qwen3-8b:free"),
        new Provider("siliconflow","硅基流动（免费模型·国内直连）","https://api.siliconflow.cn/v1",
            "https://cloud.siliconflow.cn/account/ak","小参数模型免费，国内可直连",false,
            "Qwen/Qwen2.5-7B-Instruct","Qwen/Qwen3-8B","THUDM/glm-4-9b-chat","THUDM/GLM-4-9B-0414","THUDM/GLM-Z1-9B-0414","deepseek-ai/DeepSeek-R1-Distill-Qwen-7B","deepseek-ai/DeepSeek-R1-0528-Qwen3-8B","Qwen/Qwen2.5-Coder-7B-Instruct","internlm/internlm2_5-7b-chat"),
        new Provider("ollama","Ollama 本地模型（完全免费）","http://10.0.2.2:11434/v1",
            "","电脑上运行 Ollama，手机填电脑局域网地址（设置里可改）",false,
            "llama3.2","qwen2.5:7b","qwen3:8b","deepseek-r1:7b","gemma3:4b"),
        new Provider("mock","演示模式（离线模拟）","","","不联网，先体验全部流程（含工具/记忆/选项按钮）",false,"demo"),
    };
    public static Provider byId(String id){
        for(Provider p:ALL) if(p.id.equals(id)) return p;
        return ALL[0];
    }

}
