/** 免费模型服务商（与安卓 Providers.java / iOS 同步）。全部 OpenAI 兼容接口。 */
export interface Provider {
  id: string; name: string; base: string; keyUrl: string; note: string;
  models: string[]; needsKey: boolean;
}
function p(id: string, name: string, base: string, keyUrl: string, note: string, models: string[]): Provider {
  return { id: id, name: name, base: base, keyUrl: keyUrl, note: note, models: models,
    needsKey: id !== 'ollama' && id !== 'mock' };
}
export const PROVIDERS: Provider[] = [
  p('zhipu', '智谱 BigModel（免费·国内直连）', 'https://open.bigmodel.cn/api/paas/v4',
    'https://bigmodel.cn/usercenter/proj-mgmt/apikeys', 'GLM-4.7-Flash 等免费，需实名。速度推荐：国内直连首字快',
    ['glm-4.7-flash', 'glm-4-flash-250414', 'glm-4.6v-flash']),
  p('modelscope', '魔搭 ModelScope（免费额度·国内直连）', 'https://api-inference.modelscope.cn/v1',
    'https://modelscope.cn/my/myaccesstoken', '每日免费调用额度（约2000次/天）',
    ['Qwen/Qwen3-8B', 'Qwen/Qwen3-32B', 'Qwen/Qwen3-Coder-480B-A35B-Instruct']),
  p('dashscope', '阿里云百炼（新人额度·国内直连）', 'https://dashscope.aliyuncs.com/compatible-mode/v1',
    'https://bailian.console.aliyun.com/', '新人每模型约100万免费Token（90天），用完注意防转付费',
    ['qwen-turbo', 'qwen-plus', 'qwen-max']),
  p('ark', '火山方舟·豆包（免费额度·国内直连）', 'https://ark.cn-beijing.volces.com/api/v3',
    'https://console.volcengine.com/ark/region:ark+cn-beijing/apiKey', '每模型50万免费Token，务必开用完即停',
    ['doubao-seed-2.0-lite', 'doubao-seed-2.0-mini', 'doubao-1-5-lite-32k-250115']),
  p('qianfan', '百度千帆·文心（免费·国内直连）', 'https://qianfan.baidubce.com/v2',
    'https://console.bce.baidu.com/qianfan/', 'ERNIE Speed/Lite 长期免费',
    ['ernie-speed-8k', 'ernie-speed-128k', 'ernie-lite-8k', 'ernie-lite-128k']),
  p('hunyuan', '腾讯混元（免费·国内直连）', 'https://api.hunyuan.cloud.tencent.com/v1',
    'https://cloud.tencent.com/product/hunyuan', 'hunyuan-lite 永久免费', ['hunyuan-lite']),
  p('siliconflow', '硅基流动（免费·国内直连）', 'https://api.siliconflow.cn/v1',
    'https://cloud.siliconflow.cn/account/ak', '小参数模型免费，国内直连。速度推荐：Qwen2.5-7B 首字最快',
    ['Qwen/Qwen2.5-7B-Instruct', 'Qwen/Qwen3-8B', 'THUDM/GLM-4-9B-0414',
     'deepseek-ai/DeepSeek-R1-Distill-Qwen-7B', 'Qwen/Qwen2.5-Coder-7B-Instruct']),
  p('gemini', 'Google Gemini（免费额度）', 'https://generativelanguage.googleapis.com/v1beta/openai',
    'https://aistudio.google.com/apikey', 'AI Studio 免费 Key，每日免费额度',
    ['gemini-2.0-flash', 'gemini-2.0-flash-lite', 'gemini-2.5-flash', 'gemini-2.5-flash-lite']),
  p('groq', 'Groq（免费额度·极速）', 'https://api.groq.com/openai/v1',
    'https://console.groq.com/keys', '注册即有免费额度。速度推荐：极速，适合闲聊',
    ['llama-3.3-70b-versatile', 'openai/gpt-oss-120b', 'llama-3.1-8b-instant', 'qwen/qwen3-32b']),
  p('openrouter', 'OpenRouter（免费模型）', 'https://openrouter.ai/api/v1',
    'https://openrouter.ai/keys', '带 :free 后缀的模型免费',
    ['meta-llama/llama-3.3-70b-instruct:free', 'deepseek/deepseek-r1:free',
     'google/gemma-3-27b-it:free', 'qwen/qwen3-8b:free']),
  p('ollama', 'Ollama 本地模型（完全免费）', 'http://192.168.1.2:11434/v1', '',
    '电脑运行 Ollama，改成电脑局域网地址', ['llama3.2', 'qwen2.5:7b', 'qwen3:8b', 'deepseek-r1:7b']),
  p('mock', '演示模式（离线模拟）', '', '', '不联网，先体验聊天/工具/选项全流程', ['demo']),
];
export function providerById(id: string): Provider {
  for (const item of PROVIDERS) { if (item.id === id) { return item; } }
  return PROVIDERS[0];
}
