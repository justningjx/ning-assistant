"""多伙伴协作办公：流水线模式。
任务依次交给伙伴们（各自用自己的模型）：策划拆解 -> 执行产出 -> 审校完善，
最后由第一位伙伴汇总成最终成果。每一步的产出都会传给下一步。
"""
from __future__ import annotations

def collaborate(task, partners, api_keys=None, on_step=None):
    if not partners: raise ValueError("至少选一位伙伴")
    steps, context = [], f"任务：{task}"
    for i, p in enumerate(partners):
        if i == 0:
            prompt = f"{context}\n\n请以你的角色完成你负责的部分，给出可直接使用的成果。"
        else:
            prompt = (f"{context}\n\n前面伙伴的成果：\n{steps[-1]['output']}\n\n"
                      "请在它的基础上以你的角色继续完善/审查，输出改进后的完整成果。")
        out = p.reply([{"role":"user","content":prompt}], api_keys)
        step = {"partner": p.name, "emoji": p.emoji, "model": f"{p.provider}/{p.model}", "output": out}
        steps.append(step)
        if on_step: on_step(step)
    if len(partners) > 1:
        lead = partners[0]
        final = lead.reply([{"role":"user","content":
            f"任务：{task}\n\n团队最终成果如下，请整理成一份干净、可直接交付的最终版（不要提过程）：\n{steps[-1]['output']}"}], api_keys)
    else:
        final = steps[0]["output"]
    return {"task": task, "steps": steps, "final": final}

def roundtable(topic, partners, rounds=1, api_keys=None, on_step=None):
    """圆桌讨论：伙伴们轮流发言，最后汇总共识。"""
    transcript = []
    for _ in range(rounds):
        for p in partners:
            said = "\n".join(f"{s['partner']}：{s['output']}" for s in transcript) or "（尚无人发言）"
            out = p.reply([{"role":"user","content":
                f"议题：{topic}\n\n已有发言：\n{said}\n\n请以你的角色发表看法，补充新角度，不要重复。"}], api_keys)
            step = {"partner":p.name,"emoji":p.emoji,"model":f"{p.provider}/{p.model}","output":out}
            transcript.append(step)
            if on_step: on_step(step)
    lead = partners[0]
    final = lead.reply([{"role":"user","content":
        f"议题：{topic}\n\n讨论记录：\n" + "\n".join(f"{s['partner']}：{s['output']}" for s in transcript)
        + "\n\n请汇总成结论与行动清单。"}], api_keys)
    return {"task": topic, "steps": transcript, "final": final}
