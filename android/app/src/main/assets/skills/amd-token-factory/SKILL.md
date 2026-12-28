---
name: AMD免费额度使用须知
description: AMD 中国站 Token Factory 免费模型额度的领取与使用注意事项；用户问 AMD、Token Factory、免费额度、rc- Key 时按此回答并提醒。
---

# AMD Token Factory 免费额度使用须知

AMD 中国站 Radeon Cloud 的 Token Factory 提供热门开源模型免费调用，兼容 OpenAI 和 Anthropic 接口，可接小白、Claude Code 等工具。入口：developer.amd.com.cn/radeon/tokenfactory；接口：https://developer.amd.com.cn/radeon/api/v1；Key 以 rc- 开头，一把 Key 通用，不绑卡不付费。

## 必须提醒用户的注意事项

1. **只用免费基础档**：每天 1.0 点（pts）额度、约 20 次/分钟，北京时间零点重置。额度按账号而异，以控制台显示为准。
2. **千万不要打开「积分兑换 / 翻倍档」开关**：开了当天第一次请求会扣 1 个云平台积分。不开也能正常用基础档。
3. **新账号送 100 开发者积分**：第一次建 Key 前先兑一次——中文站兑算力时只换 1 分拿优惠码，再到 Radeon Cloud 控制台「积分与用量」兑换入账，只兑 1 分，其余积分保留，不要一次兑完。
4. **Beta 服务**：不适合生产环境，禁止转售，无可用性承诺；免费池可能满载，优先挑空闲模型，长生成开流式。
5. **模型以接口列表为准**：可用模型以 GET /v1/models 返回为准（常见有 DeepSeek-V4-Flash、GLM-5.3-Flash、Qwen3.8-27B、Gemma-4-31B-IT 等），列表会变，模型名填错就查接口列表或手动改名。
6. **不绑卡不付费**：全程不需要绑卡，任何要付款的步骤都停下来，不要操作。

## 在小白里使用

设置 → 模型配置 → 服务商选「AMD Token Factory（免费）」，粘贴 rc- 开头的 Key，选免费组模型即可。默认免费，绝不自动切换到收费模型。
