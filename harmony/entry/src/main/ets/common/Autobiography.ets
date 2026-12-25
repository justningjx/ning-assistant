/**
 * 人生大事记 / 自传回忆（v0.7.8，照截图，与安卓同步）：
 * 通话久不聊且判定喜欢聊才主动问要不要写自传；不想被打扰绝不话唠；
 * 话题童年/求学/工作/家人/转折，温和追问，往事只存本机，整理成书导出；
 * 想聊其他话题也陪聊，不困在自传里。
 */
export const BIO_TOPICS: string[] = ['童年记忆', '求学岁月', '工作与选择', '家人与朋友', '人生的转折'];
export const BIO_OPENERS: string[] = [
  '从童年说起吧。小时候，家里是什么模样？有没有一件到现在还记得很清楚的小事？',
  '聊聊求学岁月吧。那时的课堂与伙伴，还记得吗？哪位老师或同学让你印象最深？',
  '说说工作与选择吧。初入社会时，有哪些难忘的事？第一份工作是怎样开始的？',
  '聊聊家人与朋友吧。这一路走来，有哪些珍重的相遇？谁对你的影响最大？',
  '说说人生的转折吧。有没有一个决定或一次变故，让后来的路不一样了？'
];
export interface BioStage { age: string; question: string; }
export const BIO_STAGES: BioStage[] = [
  { age: '我的童年', question: '小时候，家里是什么模样？' },
  { age: '10', question: '那时的课堂与伙伴，还记得吗？' },
  { age: '20', question: '初入社会时，有哪些难忘的事？' },
  { age: '30', question: '三十岁之后，哪些经历仍记得？' },
  { age: '40', question: '在陌生的城市，怎样安下了家？' },
  { age: '50', question: '那时有哪些重要的转折？' },
  { age: '60', question: '这些年，有哪些难忘的人和事？' },
  { age: '70', question: '一路走来，有哪些珍重的相遇？' },
  { age: '80', question: '有哪些故事，还想讲给家人听？' },
  { age: '90', question: '这些年，什么让您最感欣慰？' },
  { age: '100', question: '这一生，最想留下哪段回忆？' },
  { age: '未知年岁', question: '用法说明：怎样留下人生…' }
];
export const BIO_IDLE_PROMPT: string =
  '咱们就这样安安静静待着也挺好。要不，我陪你聊聊从前？把你的故事一段段讲给我听，' +
  '我帮你整理成一本属于你自己的自传。想从童年说起，还是先聊聊家人？不想聊也没关系，咱们接着随便说话。';
export const BIO_INTRO: string =
  '从一段往事说起，或聊聊人生感悟，我们整理成书。\n' +
  '不用想好怎么说，想到哪儿说到哪儿就行；我会慢慢问，你慢慢讲。每一段都只存在这台手机上，攒多了就能导出成一本书。';

export function bioWantsBio(s: string): boolean {
  return s.indexOf('自传') >= 0 || s.indexOf('人生大事记') >= 0 ||
    s.indexOf('回忆过往') >= 0 || s.indexOf('整理成书') >= 0;
}
export function bioDeclines(s: string): boolean {
  return s === '不用了' || s === '不想聊' || s === '先不聊' || s === '算了' || s === '不写';
}
export function bioWantsNoDisturb(s: string): boolean {
  return s.indexOf('别打扰') >= 0 || s.indexOf('不要打扰') >= 0 ||
    s.indexOf('不想被打扰') >= 0 || s.indexOf('安静点') >= 0 || s.indexOf('话太多了') >= 0;
}
export function bioWantsChatty(s: string): boolean {
  return s.indexOf('喜欢聊天') >= 0 || s.indexOf('多陪我聊') >= 0 ||
    s.indexOf('陪我聊聊') >= 0 || s.indexOf('主动找我聊') >= 0;
}
export function bioTopicOf(s: string): string {
  for (const t of BIO_TOPICS) { if (s.indexOf(t) >= 0) { return t; } }
  if (s.indexOf('童年') >= 0 || s.indexOf('小时候') >= 0) { return BIO_TOPICS[0]; }
  if (s.indexOf('求学') >= 0 || s.indexOf('上学') >= 0 || s.indexOf('老师') >= 0) { return BIO_TOPICS[1]; }
  if (s.indexOf('工作') >= 0 || s.indexOf('上班') >= 0) { return BIO_TOPICS[2]; }
  if (s.indexOf('家人') >= 0 || s.indexOf('朋友') >= 0 || s.indexOf('奶奶') >= 0) { return BIO_TOPICS[3]; }
  if (s.indexOf('转折') >= 0 || s.indexOf('决定') >= 0) { return BIO_TOPICS[4]; }
  return '';
}
export function bioOpener(topic: string): string {
  const i: number = BIO_TOPICS.indexOf(topic);
  return BIO_OPENERS[i >= 0 ? i : 0];
}
export function bioGentleReply(turn: number, story: string): string {
  const head: string = turn <= 0 ? '谢谢你愿意把这一段讲给我听。' : '嗯，我听着呢，这一段我记下来了。';
  if (story.length <= 6) { return head + '你慢慢说，那时候是什么情景？身边都有谁？'; }
  const qs: string[] = [
    '我想先问一句：这段大概是你多大年纪、什么阶段的事？',
    '后来呢？这件事之后，家里人有没有再提起过，还是就这么过去了，只有你自己一直记着？',
    '那时候你心里是什么感受？现在再想起这一段，想法和当年一样吗？',
    '这一段里，有没有哪句话、哪个人，到现在还留在你心里？'
  ];
  return head + qs[turn % qs.length];
}
/** 判定习惯：喜欢聊（分>=2）才主动；不想被打扰/未知/冷却期绝不话唠。 */
export function bioCanPromptIdle(noDisturb: boolean, score: number,
  lastPrompt: number, now: number): boolean {
  return !noDisturb && score >= 2 && (lastPrompt === 0 || now - lastPrompt >= 3 * 24 * 3600 * 1000);
}
export function bioBookText(stories: string[]): string {
  let sb: string = `# 人生大事记\n\n——一段段往事，慢慢讲，慢慢记。\n\n共 ${stories.length} 段往事。\n`;
  if (stories.length === 0) {
    return sb + '\n（还没有记下往事。和小白聊聊童年、求学、工作、家人或人生的转折，这里就会慢慢长成一本书。）\n';
  }
  for (const topic of BIO_TOPICS) {
    const inTopic: string[] = stories.filter((x: string) => x.startsWith(topic + '|'));
    if (inTopic.length === 0) { continue; }
    sb += `\n## ${topic}\n`;
    for (const raw of inTopic) {
      const parts: string[] = raw.split('|');
      sb += '\n' + (parts.length > 2 ? parts.slice(2).join('|') : raw) + '\n';
    }
  }
  return sb + '\n---\n（由小白陪聊整理，故事只存在你的手机上。）\n';
}
