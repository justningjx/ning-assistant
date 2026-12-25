import { http } from '@kit.NetworkKit';
import { abilityAccessCtrl, common, Permissions } from '@kit.AbilityKit';
import { calendarManager } from '@kit.CalendarKit';
import { contact } from '@kit.ContactsKit';
import { store, BirthdayItem, ReminderItem } from './Store';
import { connectorByName, searchLink, ConnectorService } from './Connectors';
import { jsonText } from './JsonText';

/** 工具执行（与安卓 Tools.java 对齐子集）：时间/计算/天气(默认章丘)/联网搜索/记忆/笔记/连接器。 */
export type OpenLinkFn = (url: string, bundleName: string) => Promise<boolean>;

async function httpGet(url: string): Promise<string> {
  const req: http.HttpRequest = http.createHttp();
  try {
    const resp: http.HttpResponse = await req.request(url, {
      method: http.RequestMethod.GET, expectDataType: http.HttpDataType.STRING,
      connectTimeout: 10000, readTimeout: 15000,
      header: { 'User-Agent': 'Mozilla/5.0 (HarmonyOS) Xiaobai/0.6.9' }
    });
    return typeof resp.result === 'string' ? resp.result as string : '';
  } finally { req.destroy(); }
}
/** 安全四则运算（递归下降，不用 eval）。 */
export function calcExpr(expr: string): string {
  const s: string = expr.replace(/\s+/g, '').replace(/×/g, '*').replace(/÷/g, '/');
  let pos: number = 0;
  function parseExpr(): number {
    let v: number = parseTerm();
    while (s[pos] === '+' || s[pos] === '-') { const op: string = s[pos++]; const r: number = parseTerm(); v = op === '+' ? v + r : v - r; }
    return v;
  }
  function parseTerm(): number {
    let v: number = parseFactor();
    while (s[pos] === '*' || s[pos] === '/' || s[pos] === '%') {
      const op: string = s[pos++]; const r: number = parseFactor();
      v = op === '*' ? v * r : (op === '/' ? v / r : v % r);
    }
    return v;
  }
  function parseFactor(): number {
    if (s[pos] === '(') { pos++; const v: number = parseExpr(); if (s[pos] === ')') { pos++; } return v; }
    if (s[pos] === '-') { pos++; return -parseFactor(); }
    const start: number = pos;
    while (pos < s.length && /[0-9.]/.test(s[pos])) { pos++; }
    return parseFloat(s.substring(start, pos));
  }
  const result: number = parseExpr();
  if (pos !== s.length || isNaN(result) || !isFinite(result)) { return '这个算式我没算明白，换个写法试试？'; }
  const rounded: number = Math.round(result * 100000000) / 100000000;
  return `${expr} = ${rounded}`;
}
async function weather(city: string): Promise<string> {
  const name: string = city.length > 0 ? city : '章丘';
  try {
    // v0.7.1 选城校验：同查「城市/城市市」，市级名+人口优先（海口≠云南海口镇）
    let best: ESObject | null = null; let bestScore: number = -1;
    const queries: string[] = (name.endsWith('市') || name.endsWith('区')) ? [name] : [name, name + '市'];
    for (const q of queries) {
      const geoRaw: string = await httpGet(
        `https://geocoding-api.open-meteo.com/v1/search?name=${encodeURIComponent(q)}&count=10&language=zh`);
      const geo: ESObject = JSON.parse(geoRaw) as ESObject;
      const results: ESObject[] = (geo['results'] ?? []) as ESObject[];
      for (const r of results) {
        const rn: string = r['name'] as string;
        if (rn !== name && rn !== name + '市') { continue; }
        let score: number = Math.log10(((r['population'] as number) ?? 0) + 1);
        if (rn === name + '市') { score += 100; }
        if ((r['country'] as string) === '中国') { score += 10; }
        if (score > bestScore) { bestScore = score; best = r; }
      }
    }
    if (best === null) { return `没找到「${name}」这个地方，换个城市名试试？`; }
    const lat: number = best['latitude'] as number;
    const lon: number = best['longitude'] as number;
    const raw: string = await httpGet(
      `https://api.open-meteo.com/v1/forecast?latitude=${lat}&longitude=${lon}` +
      '&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m' +
      '&daily=temperature_2m_max,temperature_2m_min&timezone=Asia%2FShanghai&forecast_days=1');
    const data: ESObject = JSON.parse(raw) as ESObject;
    const cur: ESObject = data['current'] as ESObject;
    const daily: ESObject = data['daily'] as ESObject;
    const maxArr: number[] = daily['temperature_2m_max'] as number[];
    const minArr: number[] = daily['temperature_2m_min'] as number[];
    const text: string = `${name}现在 ${cur['temperature_2m']}°C，湿度 ${cur['relative_humidity_2m']}%，` +
      `风速 ${cur['wind_speed_10m']} km/h；今天最高 ${maxArr[0]}°C、最低 ${minArr[0]}°C。`;
    // v0.6.9 天气缓存：30 分钟内再问同城，本机小脑直接答，不联网
    await store.setWeatherCache(name + '|v2', `${Date.now()}|${text}`);
    return text;
  } catch (e) {
    return '天气没查成，可能是网络不稳，稍后再让我查一次。';
  }
}
async function webSearch(query: string): Promise<string> {
  try {
    const html: string = await httpGet(
      `https://html.duckduckgo.com/html/?q=${encodeURIComponent(query)}`);
    const titles: string[] = [];
    const re: RegExp = /class="result__a"[^>]*>([^<]+)</g;
    let m: RegExpExecArray | null = re.exec(html);
    while (m && titles.length < 5) { titles.push(m[1].trim()); m = re.exec(html); }
    if (titles.length === 0) { return `搜了「${query}」，暂时没拿到结果，换个说法再试试。`; }
    return `关于「${query}」搜到这些：\n` + titles.map((t: string, i: number) => `${i + 1}. ${t}`).join('\n');
  } catch (e) {
    return '搜索没成，可能是网络问题，稍后再试。';
  }
}
export async function runTool(name: string, argsJson: string, openLink: OpenLinkFn): Promise<string> {
  let args: ESObject = {};
  try { args = JSON.parse(argsJson) as ESObject; } catch (e) { args = {}; }
  const arg = (key: string): string => jsonText(args[key] as Object);
  switch (name) {
    case 'time': {
      const now: Date = new Date();
      const weekdays: string[] = ['日', '一', '二', '三', '四', '五', '六'];
      return `现在是${now.getMonth() + 1}月${now.getDate()}日星期${weekdays[now.getDay()]} ` +
        `${now.getHours()}点${now.getMinutes() < 10 ? '0' : ''}${now.getMinutes()}分。`; // v0.7.1 一句
    }
    case 'calc': return calcExpr(arg('expr'));
    case 'weather': return weather(arg('city'));
    case 'search': return webSearch(arg('query'));
    case 'remember': await store.addMemory(arg('text')); return `好，记下了：${arg('text')}`;
    case 'recall': {
      const facts: string[] = store.memoryFacts();
      return facts.length > 0 ? '我记得这些：\n' + facts.map((f: string) => `- ${f}`).join('\n') : '我还没记住什么，你说「记住……」我就会记下来。';
    }
    case 'note': await store.addNote(arg('text')); return '记到笔记里了。';
    case 'goal': await store.addGoal(arg('title') || arg('text'));
      return `已创建目标：${arg('title') || arg('text')}`;
    case 'remind': {
      const mins: number = parseFloat(arg('minutes'));
      if (mins > 0 && arg('text').length > 0) {
        await store.addReminder(arg('text'), Date.now() + mins * 60000);
        return `好，${mins}分钟后提醒你${arg('text')}（已存在本机）。`;
      }
      return '提醒没设成，告诉我几分钟后提醒你什么。';
    }
    case 'notes': {
      const list: string[] = store.notes();
      return list.length > 0 ? list.map((n: string, i: number) => `${i + 1}. ${n}`).join('\n') : '笔记还是空的。';
    }
    case 'connector_open': {
      const svc: ConnectorService | null = connectorByName(arg('service'));
      if (!svc) { return '这个平台我还不支持直连。'; }
      const ok: boolean = await openLink(svc.homeUrl, svc.bundleName);
      return ok ? `已经帮你打开${svc.name}了。` : `${svc.name}没打开成，你手动点连接器页里的图标试试。`;
    }
    case 'connector_search': {
      const svc2: ConnectorService | null = connectorByName(arg('service'));
      if (!svc2) { return '这个平台我还不支持直连。'; }
      const ok2: boolean = await openLink(searchLink(svc2, arg('query')), '');
      return ok2 ? `已经在${svc2.name}里帮你搜「${arg('query')}」了。` : '搜索页没打开成，稍后再试。';
    }
    default: return '这个事我暂时还不会做。';
  }
}
/**
 * v0.7.5 通话回应人性化：问时间/闲聊/普通提问直接答，不机械应「好嘞」；
 * 问天气应查天气；明确办事才先应一句。空串表示直接回复。
 */
export function callAckFor(text: string): string {
  const s: string = text.trim();
  if (s.length === 0) { return ''; }
  if (/几点|几号|星期几|什么日期|算一下|计算|等于多少/.test(s)) { return ''; }
  if (s.length <= 12 && s.indexOf('天气') < 0 && /你好|谢谢|再见|拜拜|笑话|你是谁|在吗|聊聊|陪我/.test(s)) { return ''; }
  if (s.indexOf('天气') >= 0) { return '好，我看看天气。'; }
  if (/新闻|搜索|查一下|查查|搜一下|联网|帮我查/.test(s)) { return '好，我查一下。'; }
  if (/提醒|闹钟|记一下|记笔记|记住|定个|叫我起床/.test(s)) { return '好嘞，我这就办。'; }
  if (/打开|淘宝|京东|微信|美团|支付宝|抖音|快手|小红书|微博/.test(s)) { return '好嘞，我这就打开。'; }
  if (/帮我(写|做|生成|整理|翻译)|写一篇|写一个|生成/.test(s)) { return '好，我来弄。'; }
  return '';
}
export function toolStepLabel(name: string): string {
  switch (name) {
    case 'weather': return '正在查天气';
    case 'search': return '正在联网搜索';
    case 'calc': return '正在计算';
    case 'connector_open': case 'connector_search': return '正在打开连接器';
    default: return '正在办事';
  }
}

/**
 * 本机小脑 LocalBrain（v0.6.9）：短句明确意图本地直答，不绕云端模型。
 * 覆盖：闲聊问候 / 身份 / 时间日期 / 计算 / 单位换算 / 提醒闹钟 / 笔记 /
 * 记忆 / 目标 / 生日（记住+当天问候+提前一天提醒）/ 天气缓存 / 记忆搜索 /
 * 同步生日（按需申请联系人/日历权限）/ 今天日程。
 * 防误答：只认短句明确意图，匹配不上返回空串走云端。与 Python
 * core/ning/local_brain.py、iOS Tools.swift LocalBrain 同规则同步。
 */
const LB_WEEK: string[] = ['日', '一', '二', '三', '四', '五', '六'];
interface LbUpcoming { b: BirthdayItem; add: number; }
interface LbScheduleItem { title: string; start: number; allDay: boolean; }
function lbMatch(re: RegExp, s: string): string[] | null {
  const m: RegExpExecArray | null = re.exec(s);
  if (!m || m[0] !== s) { return null; }
  const out: string[] = [];
  for (let i: number = 0; i < m.length; i++) { out.push(m[i] ?? ''); }
  return out;
}
function lbFmt(v: number): string {
  if (!isFinite(v) || isNaN(v)) { return ''; }
  const r: number = Math.round(v * 100000000) / 100000000;
  if (r === Math.round(r) && Math.abs(r) < 1e15) { return `${Math.round(r)}`; }
  return r.toFixed(8).replace(/0+$/, '').replace(/\.$/, '');
}
function lbCnNumber(s: string): number {
  const direct: number = parseInt(s);
  if (!isNaN(direct) && /^[0-9]+$/.test(s)) { return direct; }
  const digits: Record<string, number> = {
    '零': 0, '一': 1, '二': 2, '两': 2, '三': 3, '四': 4, '五': 5,
    '六': 6, '七': 7, '八': 8, '九': 9
  };
  const units: Record<string, number> = { '十': 10, '百': 100, '千': 1000 };
  let section: number = 0;
  let num: number = -1;
  for (const ch of s) {
    if (digits[ch] !== undefined) { num = digits[ch]; }
    else if (units[ch] !== undefined) {
      section += (num < 0 ? 1 : num) * units[ch]; num = -1;
    } else { return -1; }
  }
  const total: number = section + (num < 0 ? 0 : num);
  return total > 0 ? total : -1;
}
interface LbCalc { ok: boolean; div0: boolean; value: number; }
function lbEval(expr: string): LbCalc {
  const s: string = expr;
  let pos: number = 0;
  let div0: boolean = false;
  function parseExpr(): number {
    let v: number = parseTerm();
    while (s[pos] === '+' || s[pos] === '-') {
      const op: string = s[pos++]; const r: number = parseTerm();
      v = op === '+' ? v + r : v - r;
    }
    return v;
  }
  function parseTerm(): number {
    let v: number = parseFactor();
    while (s[pos] === '*' || s[pos] === '/' || s[pos] === '%') {
      const op: string = s[pos++]; const r: number = parseFactor();
      if (op === '*') { v = v * r; }
      else if (r === 0) { div0 = true; v = NaN; }
      else { v = op === '/' ? v / r : v % r; }
    }
    return v;
  }
  function parseFactor(): number {
    let v: number = parseUnary();
    if (s[pos] === '^') {
      pos++;
      const e: number = parseFactor();
      if (Math.abs(e) > 64 || Math.abs(v) > 1e6) { return NaN; }
      v = Math.pow(v, e);
    }
    return v;
  }
  function parseUnary(): number {
    if (s[pos] === '-') { pos++; return -parseUnary(); }
    if (s[pos] === '+') { pos++; return parseUnary(); }
    return parsePostfix();
  }
  function parsePostfix(): number {
    let v: number = parseAtom();
    while (s[pos] === '%') { pos++; v = v / 100; }
    return v;
  }
  function parseAtom(): number {
    if (s[pos] === '(') {
      pos++;
      const v: number = parseExpr();
      if (s[pos] === ')') { pos++; } else { return NaN; }
      return v;
    }
    const start: number = pos;
    while (pos < s.length && /[0-9.]/.test(s[pos])) { pos++; }
    if (start === pos) { return NaN; }
    return parseFloat(s.substring(start, pos));
  }
  const value: number = parseExpr();
  return { ok: pos === s.length && !isNaN(value) && isFinite(value), div0: div0, value: value };
}
function lbCalcReply(compact: string): string {
  let m: string[] | null = lbMatch(/^(\d+(?:\.\d+)?)的百分之(\d+(?:\.\d+)?)(?:是多少)?$/, compact);
  if (m) { return `${m[1]}的百分之${m[2]}是${lbFmt(parseFloat(m[1]) * parseFloat(m[2]) / 100)}`; }
  m = lbMatch(/^(\d+(?:\.\d+)?)的(平方|立方)(?:是多少)?$/, compact);
  if (m) {
    return `${m[1]}的${m[2]}是${lbFmt(Math.pow(parseFloat(m[1]), m[2] === '平方' ? 2 : 3))}`;
  }
  let expr: string = '';
  m = lbMatch(/^(?:帮我)?(?:算一下|算算|计算)[:：]?(.+)$/, compact);
  if (m) { expr = m[1]; }
  else {
    m = lbMatch(/^(.+?)(?:等于多少|是多少|等于几)$/, compact);
    if (m) { expr = m[1]; }
    else if (/^[0-9.+\-*/()×÷%^]+$/.test(compact) && /[+\-*/×÷^%]/.test(compact) &&
      /[0-9]/.test(compact)) { expr = compact; }
  }
  if (expr.length === 0) { return ''; }
  const e: string = expr.replace(/乘以/g, '*').replace(/除以/g, '/')
    .replace(/加上/g, '+').replace(/减去/g, '-')
    .replace(/乘/g, '*').replace(/除/g, '/')
    .replace(/加/g, '+').replace(/减/g, '-')
    .replace(/×/g, '*').replace(/÷/g, '/');
  if (!/^[0-9.+\-*/()%^]+$/.test(e) || !/[0-9]/.test(e) ||
    !/[+\-*/^%]/.test(e.substring(1)) || /^\d{4}-\d{1,2}-\d{1,2}$/.test(e)) { return ''; }
  const r: LbCalc = lbEval(e);
  if (!r.ok) { return r.div0 ? '除数不能是 0 哦，换个数我再帮你算。' : ''; }
  const pretty: string = e.replace(/\*/g, ' × ').replace(/\//g, ' ÷ ')
    .replace(/\+/g, ' + ').replace(/-/g, ' - ').trim();
  return `${pretty} = ${lbFmt(r.value)}`;
}
interface LbUnit { cat: string; factor: number; }
const LB_UNITS: Record<string, LbUnit> = {
  '公里': { cat: 'length', factor: 1000 }, '千米': { cat: 'length', factor: 1000 },
  'km': { cat: 'length', factor: 1000 }, '米': { cat: 'length', factor: 1 },
  'm': { cat: 'length', factor: 1 }, '厘米': { cat: 'length', factor: 0.01 },
  'cm': { cat: 'length', factor: 0.01 }, '毫米': { cat: 'length', factor: 0.001 },
  'mm': { cat: 'length', factor: 0.001 }, '英里': { cat: 'length', factor: 1609.344 },
  '英尺': { cat: 'length', factor: 0.3048 }, '英寸': { cat: 'length', factor: 0.0254 },
  '丈': { cat: 'length', factor: 10 / 3 }, '尺': { cat: 'length', factor: 1 / 3 },
  '寸': { cat: 'length', factor: 1 / 30 },
  '公斤': { cat: 'weight', factor: 1 }, '千克': { cat: 'weight', factor: 1 },
  'kg': { cat: 'weight', factor: 1 }, '克': { cat: 'weight', factor: 0.001 },
  'g': { cat: 'weight', factor: 0.001 }, '斤': { cat: 'weight', factor: 0.5 },
  '两': { cat: 'weight', factor: 0.05 }, '磅': { cat: 'weight', factor: 0.45359237 },
  '吨': { cat: 'weight', factor: 1000 }, 't': { cat: 'weight', factor: 1000 },
  '升': { cat: 'volume', factor: 1 }, 'l': { cat: 'volume', factor: 1 },
  '毫升': { cat: 'volume', factor: 0.001 }, 'ml': { cat: 'volume', factor: 0.001 },
  '立方米': { cat: 'volume', factor: 1000 },
  '平方米': { cat: 'area', factor: 1 }, '平方公里': { cat: 'area', factor: 1e6 },
  '平方千米': { cat: 'area', factor: 1e6 }, '亩': { cat: 'area', factor: 2000 / 3 },
  '公顷': { cat: 'area', factor: 10000 }, '平方厘米': { cat: 'area', factor: 0.0001 },
  '小时': { cat: 'time', factor: 3600 }, 'h': { cat: 'time', factor: 3600 },
  '分钟': { cat: 'time', factor: 60 }, 'min': { cat: 'time', factor: 60 },
  '秒': { cat: 'time', factor: 1 }, 's': { cat: 'time', factor: 1 },
  '天': { cat: 'time', factor: 86400 }
};
function lbConvert(compact: string): string {
  const alt: string = Object.keys(LB_UNITS)
    .sort((a: string, b: string) => b.length - a.length).join('|');
  const re: RegExp = new RegExp(
    `^(?:把)?(-?\\d+(?:\\.\\d+)?|[一二两三四五六七八九十百]+)(${alt})` +
    `(?:等于|是|换算成|换成|转成|合)?(?:多少)?(${alt})(?:呢)?$`);
  const m: string[] | null = lbMatch(re, compact);
  if (m) {
    const amount: number = /^[0-9.-]+$/.test(m[1]) ? parseFloat(m[1]) : lbCnNumber(m[1]);
    const src: LbUnit | undefined = LB_UNITS[m[2]];
    const dst: LbUnit | undefined = LB_UNITS[m[3]];
    if (amount >= 0 && src && dst && src.cat === dst.cat) {
      return `${lbFmt(amount)}${m[2]} = ${lbFmt(amount * src.factor / dst.factor)}${m[3]}`;
    }
    return '';
  }
  const t: string[] | null = lbMatch(
    /^(-?\d+(?:\.\d+)?)(摄氏度|华氏度|℃|℉)(?:等于|是|换算成|换成)?(?:多少)?(摄氏度|华氏度|℃|℉)(?:呢)?$/,
    compact);
  if (t) {
    const a: number = parseFloat(t[1]);
    const srcC: boolean = t[2] === '摄氏度' || t[2] === '℃';
    const dstC: boolean = t[3] === '摄氏度' || t[3] === '℃';
    if (srcC === dstC) { return ''; }
    return `${lbFmt(a)}${t[2]} = ${lbFmt(srcC ? a * 9 / 5 + 32 : (a - 32) * 5 / 9)}${t[3]}`;
  }
  return '';
}
function lbGreeting(compact: string, now: Date): string {
  const fixed: Record<string, string> = {
    '在吗': '在呢，我是小白，有什么事交给我？',
    '在不在': '在呢，我是小白，有什么事交给我？',
    '你在吗': '在呢，我是小白，有什么事交给我？',
    '谢谢': '不客气，应该的。还有什么想让我做的？',
    '谢谢你': '不客气，应该的。还有什么想让我做的？',
    '多谢': '不客气，应该的。还有什么想让我做的？',
    '辛苦了': '不辛苦，能帮上你就好。',
    '再见': '再见啦，想我了随时喊我。',
    '拜拜': '拜拜，回头见。',
    '回头见': '好，回头见。',
    '晚安': '晚安，好好休息，明天见。',
    '你好吗': '我挺好的，谢谢你惦记。你呢，今天怎么样？',
    '最近怎么样': '我挺好的，天天陪着你。你最近怎么样？',
    '吃了吗': '我不用吃饭，倒是你，吃了没？别饿着。',
    '你吃饭了吗': '我不用吃饭，倒是你，吃了没？别饿着。',
    '哈哈': '哈哈，什么事这么开心，说来听听？',
    '哈哈哈': '哈哈，什么事这么开心，说来听听？',
    '好的': '嗯，我在。还有什么事交给我？',
    '知道了': '嗯，我在。还有什么事交给我？',
    '嗯嗯': '嗯，我在。还有什么事交给我？',
    'ok': '嗯，我在。还有什么事交给我？',
    '你是谁': '我是小白，你的个人 AI 助手。能陪你聊天、查天气、算数、记事、设提醒、记目标，填上免费模型 Key 后还能聊得更聪明。',
    '你叫什么': '我叫小白。',
    '你叫什么名字': '我叫小白。',
    '你是什么': '我是小白，你的个人 AI 助手，住在你这台设备里。',
    '介绍一下你自己': '我是小白，你的个人 AI 助手。能陪你聊天、查天气、算数、记事、设提醒、记目标，填上免费模型 Key 后还能聊得更聪明。',
    '自我介绍一下': '我是小白，你的个人 AI 助手。能陪你聊天、查天气、算数、记事、设提醒、记目标，填上免费模型 Key 后还能聊得更聪明。',
    '你是小白吗': '对呀，我就是小白。',
    '你是机器人吗': '我是小白，一个 AI 助手，算半个机器人吧，不过我更想当你的朋友。',
    '你是ai吗': '对，我是 AI 助手小白，不过聊天办事都尽量像朋友一样自然。',
    '你多大了': '我刚出生没多久，还是个小宝宝，不过干活不含糊。',
    '你住在哪': '我就住在你这台设备里，你喊我我就出来。',
    '你住在哪里': '我就住在你这台设备里，你喊我我就出来。',
    '你能干什么': '我能陪你聊天、查天气、联网搜索、算数和单位换算、记笔记、设提醒和闹钟、记住你说的话和生日、帮你记目标，还能打开微信淘宝这些 App。你直接说事就行。',
    '你会什么': '我能陪你聊天、查天气、联网搜索、算数和单位换算、记笔记、设提醒和闹钟、记住你说的话和生日、帮你记目标，还能打开微信淘宝这些 App。你直接说事就行。',
    '你有什么功能': '我能陪你聊天、查天气、联网搜索、算数和单位换算、记笔记、设提醒和闹钟、记住你说的话和生日、帮你记目标，还能打开微信淘宝这些 App。你直接说事就行。',
    '你能做什么': '我能陪你聊天、查天气、联网搜索、算数和单位换算、记笔记、设提醒和闹钟、记住你说的话和生日、帮你记目标，还能打开微信淘宝这些 App。你直接说事就行。',
    '你会干什么': '我能陪你聊天、查天气、联网搜索、算数和单位换算、记笔记、设提醒和闹钟、记住你说的话和生日、帮你记目标，还能打开微信淘宝这些 App。你直接说事就行。'
  };
  if (fixed[compact]) { return fixed[compact]; }
  if (['你好', '您好', '你好呀', '你好啊', 'hi', 'hello', 'hey', '嗨', '哈喽'].indexOf(compact) >= 0) {
    const h: number = now.getHours();
    const when: string = h >= 5 && h < 11 ? '早上好' : h < 14 ? '中午好' :
      h < 18 ? '下午好' : h < 23 ? '晚上好' : '夜深了';
    return `${when}，我是小白。有什么事交给我？`;
  }
  if (['早上好', '上午好', '中午好', '下午好', '晚上好'].indexOf(compact) >= 0) {
    return `${compact}，我是小白。有什么事交给我？`;
  }
  return '';
}
function lbDateText(d: Date): string {
  return `${d.getFullYear()}年${d.getMonth() + 1}月${d.getDate()}日，星期${LB_WEEK[d.getDay()]}`;
}
function lbTimeReply(compact: string, now: Date): string {
  if (['现在几点', '几点了', '现在几点了', '现在几点钟', '几点钟', '现在什么时间',
    '现在的时间', '告诉我时间', '请问现在几点', '现在是几点'].indexOf(compact) >= 0) {
    const min: string = now.getMinutes() < 10 ? `0${now.getMinutes()}` : `${now.getMinutes()}`;
    return `现在是${now.getHours()}点${min}分，${lbDateText(now)}。`;
  }
  const m: string[] | null =
    lbMatch(/^(今天|明天|后天|昨天)(?:是)?(几号|几月几号|星期几|周几|礼拜几|日期)$/, compact);
  if (m) {
    const offset: number = m[1] === '明天' ? 1 : m[1] === '后天' ? 2 : m[1] === '昨天' ? -1 : 0;
    const d: Date = new Date(now.getTime() + offset * 86400000);
    if (m[2] === '星期几' || m[2] === '周几' || m[2] === '礼拜几') {
      return `${m[1]}是星期${LB_WEEK[d.getDay()]}（${d.getMonth() + 1}月${d.getDate()}日）。`;
    }
    return `${m[1]}是${lbDateText(d)}。`;
  }
  return '';
}
function lbWeatherCache(compact: string): string {
  let city: string = '';
  if (['天气怎么样', '今天天气怎么样', '天气如何'].indexOf(compact) >= 0) { city = '章丘'; }
  else {
    const m: string[] | null = lbMatch(/^([\u4e00-\u9fa5]{2,6})(?:的)?天气(?:怎么样|如何)?$/, compact);
    if (m) { city = m[1]; }
  }
  if (city.length === 0) { return ''; }
  const raw: string = store.weatherCache(city + '|v2'); // v0.7.1
  const idx: number = raw.indexOf('|');
  if (idx < 0) { return ''; }
  const age: number = Date.now() - parseFloat(raw.substring(0, idx));
  if (!(age >= 0 && age < 1800000)) { return ''; }
  return raw.substring(idx + 1) + `（${Math.max(1, Math.floor(age / 60000))}分钟前刚查过）`;
}
async function lbReminder(compact: string, now: Date): Promise<string> {
  let due: number = 0;
  let content: string = '';
  let m: string[] | null =
    lbMatch(/^(\d+|[一二两三四五六七八九十百]+)(分钟|小时|秒)后提醒我(.+)$/, compact) ??
    lbMatch(/^提醒我(\d+|[一二两三四五六七八九十百]+)(分钟|小时|秒)后(.+)$/, compact);
  if (m) {
    const n: number = lbCnNumber(m[1]);
    if (n <= 0) { return ''; }
    const secs: number = n * (m[2] === '秒' ? 1 : m[2] === '分钟' ? 60 : 3600);
    if (secs > 7 * 86400) { return ''; }
    due = now.getTime() + secs * 1000;
    content = m[3];
  } else {
    const pat: string = '(今天|明天|后天)?(早上|上午|中午|下午|晚上)?(\\d{1,2})点(?:(\\d{1,2})分?|(半))?';
    m = lbMatch(new RegExp(`^${pat}提醒我(.+)$`), compact) ??
      lbMatch(new RegExp(`^提醒我${pat}(.+)$`), compact) ??
      lbMatch(new RegExp(`^${pat}叫(?:我|醒我)(.*)$`), compact);
    if (!m) {
      const alarm: string[] | null =
        lbMatch(new RegExp(`^(?:定个|设个|定|设)?闹钟(?:定在|设在)?${pat}$`), compact);
      if (alarm) { m = alarm.concat(['起床']); }
    }
    if (!m) { return ''; }
    let hour: number = parseInt(m[3]);
    const minute: number = m[5] === '半' ? 30 : parseInt(m[4] || '0');
    content = m[6].length > 0 ? m[6] : '起床';
    if (hour > 23 || minute > 59) { return ''; }
    if ((m[2] === '下午' || m[2] === '晚上') && hour < 12) { hour += 12; }
    if (m[2] === '中午' && hour < 11) { hour += 12; }
    const offset: number = m[1] === '明天' ? 1 : m[1] === '后天' ? 2 : 0;
    const d: Date = new Date(now.getFullYear(), now.getMonth(), now.getDate() + offset,
      hour, minute, 0);
    if (d.getTime() <= now.getTime()) {
      if (m[1].length > 0) { return '这个时间已经过了，你是说明天这个点吗？'; }
      d.setDate(d.getDate() + 1);
    }
    due = d.getTime();
  }
  content = content.replace(/^[：:，, ]+/, '').trim();
  if (content.length === 0 || content.length > 60) { return ''; }
  await store.addReminder(content, due);
  const d: Date = new Date(due);
  const min: string = d.getMinutes() < 10 ? `0${d.getMinutes()}` : `${d.getMinutes()}`;
  const sameDay: boolean = d.getDate() === now.getDate() && d.getMonth() === now.getMonth();
  const when: string = sameDay ? `今天${d.getHours()}点${min}分` :
    `${d.getMonth() + 1}月${d.getDate()}日${d.getHours()}点${min}分`;
  return `好，记下了：${when}提醒你${content}（已存在本机）。`;
}
async function lbStoreCommands(text: string, compact: string): Promise<string> {
  if (['我的笔记', '查看笔记', '看一下笔记', '看看我的笔记', '笔记列表',
    '我记了什么笔记'].indexOf(compact) >= 0) {
    const ns: string[] = store.notes();
    if (ns.length === 0) { return '笔记还是空的。你说「记一下……」我就会记下来。'; }
    return '你的笔记：\n' + ns.slice(-10)
      .map((n: string, i: number) => `${i + 1}. ${n}`).join('\n');
  }
  if (['你记得什么', '你记住了什么', '我让你记过什么', '查看记忆', '我的记忆',
    '你都记得什么'].indexOf(compact) >= 0) {
    const facts: string[] = store.memoryFacts();
    if (facts.length === 0) { return '我还没记住什么。你说「记住……」我就会记下来。'; }
    return '我记得这些：\n' + facts.slice(-10).map((f: string) => `- ${f}`).join('\n');
  }
  if (['我的目标', '我的目标是什么', '查看目标', '看看我的目标', '我有什么目标',
    '目标列表'].indexOf(compact) >= 0) {
    const goals: string[] = store.goals();
    if (goals.length === 0) { return '还没定目标。你说「新建目标……」我就帮你记下来盯着。'; }
    return '你的目标：\n' + goals.map((g: string) => `- ${g}`).join('\n');
  }
  if (['我的提醒', '查看提醒', '看看我的提醒', '提醒列表',
    '我设了什么提醒'].indexOf(compact) >= 0) {
    const rs: ReminderItem[] = store.reminders()
      .filter((r: ReminderItem) => r.due > Date.now() - 60000)
      .sort((a: ReminderItem, b: ReminderItem) => a.due - b.due);
    if (rs.length === 0) { return '现在没有待提醒的事。你说「10分钟后提醒我……」就行。'; }
    return '待提醒：\n' + rs.map((r: ReminderItem) => {
      const d: Date = new Date(r.due);
      const min: string = d.getMinutes() < 10 ? `0${d.getMinutes()}` : `${d.getMinutes()}`;
      return `- ${d.getMonth() + 1}月${d.getDate()}日${d.getHours()}点${min}分：${r.text}`;
    }).join('\n');
  }
  // 记忆搜索（本机搜记忆/笔记/目标，不联网）
  const search: string[] | null =
    lbMatch(/^(?:搜一下|找一下|查一下)(?:我的)?(?:记忆|笔记)(?:里)?(?:关于)?(.+)$/, compact) ??
    lbMatch(/^我记过关于(.+)的吗$/, compact);
  if (search && search[1].length >= 1 && search[1].length <= 20) {
    const kw: string = search[1];
    const hits: string[] = store.memoryFacts().concat(store.notes()).concat(store.goals())
      .filter((x: string) => x.indexOf(kw) >= 0);
    if (hits.length === 0) { return `我翻了翻本机记忆，没找到和「${kw}」有关的。`; }
    return '找到了：\n' + hits.slice(0, 10).map((h: string) => `- ${h}`).join('\n');
  }
  if (compact.endsWith('吗') || compact.endsWith('么') || compact.indexOf('刚才') >= 0) {
    return '';
  }
  let m: string[] | null = lbMatch(/^(?:请|帮我)?记住[:：，,]?\s*(.+)$/, text);
  if (m && m[1].trim().length > 0) {
    await store.addMemory(m[1].trim());
    return `好，记下了：${m[1].trim()}。以后聊到这事，我会想起来的。`;
  }
  m = lbMatch(/^(?:帮我)?(?:记一下|记个笔记|记笔记|写个笔记)[:：，,]?\s*(.+)$/, text);
  if (m && m[1].trim().length > 0) {
    await store.addNote(m[1].trim());
    return `记到笔记里了：${m[1].trim()}`;
  }
  m = lbMatch(/^(?:新建目标|设定目标|定个目标|我的目标是)[:：，,]?\s*(.+)$/, text);
  if (m && m[1].trim().length > 0 && m[1].indexOf('什么') < 0) {
    await store.addGoal(m[1].trim());
    return `好，目标记下了：${m[1].trim()}。我会陪你盯着进展。`;
  }
  return '';
}
/** 生日存本机 + 排下一次提前一天/当天提醒（打开 App 时也会主动问候）。 */
async function lbSaveBirthday(b: BirthdayItem): Promise<void> {
  await store.saveBirthday(b);
  const now: Date = new Date();
  for (const offset of [-1, 0]) {
    let d: Date = new Date(now.getFullYear(), b.month - 1, b.day + offset, 9, 0, 0);
    if (d.getTime() <= now.getTime()) {
      d = new Date(now.getFullYear() + 1, b.month - 1, b.day + offset, 9, 0, 0);
    }
    const text: string = offset === -1
      ? (b.name === '我' ? '明天是你的生日，别忘了犒劳自己。' :
        `明天是${b.name}的生日，记得送上祝福。`)
      : (b.name === '我' ? '生日快乐！今天是你的生日。' :
        `今天是${b.name}的生日，别忘了祝福一下。`);
    await store.addReminder(text, d.getTime());
  }
}
async function lbBirthdayCommand(compact: string, now: Date): Promise<string> {
  const m: string[] | null = lbMatch(/^(?:记住)?(.{1,6}?)的?生日是(\d{1,2})月(\d{1,2})[日号]$/, compact);
  if (m) {
    let name: string = m[1];
    const month: number = parseInt(m[2]);
    const day: number = parseInt(m[3]);
    if (name.startsWith('记住')) { name = name.substring(2); }
    if (name === '我' || name === '我的' || name.length === 0) { name = '我'; }
    if (name.indexOf('谁') >= 0 || name.indexOf('什么') >= 0 ||
      month < 1 || month > 12 || day < 1 || day > 31) { return ''; }
    await lbSaveBirthday({ name: name, month: month, day: day, source: 'manual' });
    return name === '我'
      ? `记住了，你的生日是${month}月${day}日。当天我会主动向你问候，提前一天也会提醒你。`
      : `记住了，${name}的生日是${month}月${day}日。我会提前一天提醒你，当天也会再提醒一次。`;
  }
  const all: BirthdayItem[] = store.birthdays();
  if (['我的生日是什么时候', '我生日几号', '我的生日是几号',
    '我生日是什么时候'].indexOf(compact) >= 0) {
    for (const b of all) {
      if (b.name === '我') { return `你的生日是${b.month}月${b.day}日，我记着呢。`; }
    }
    return '你还没告诉我你的生日。说「记住我的生日是X月X日」我就记下来，当天向你问候。';
  }
  const onDay = (offset: number): BirthdayItem[] => {
    const d: Date = new Date(now.getTime() + offset * 86400000);
    return all.filter((b: BirthdayItem) =>
      b.month === d.getMonth() + 1 && b.day === d.getDate());
  };
  if (['今天谁生日', '谁今天过生日', '今天谁过生日'].indexOf(compact) >= 0) {
    const list: BirthdayItem[] = onDay(0);
    if (list.length === 0) { return '今天没有人生日。'; }
    return '今天过生日的是：' + list.map((b: BirthdayItem) =>
      b.name === '我' ? '你自己，生日快乐！' : b.name).join('、') + '。';
  }
  if (['明天谁生日', '谁明天过生日', '明天谁过生日'].indexOf(compact) >= 0) {
    const list: BirthdayItem[] = onDay(1);
    if (list.length === 0) { return '明天没有人生日。'; }
    return '明天过生日的是：' + list.map((b: BirthdayItem) =>
      b.name === '我' ? '你自己' : b.name).join('、') + '，记得提前准备祝福。';
  }
  if (['最近谁过生日', '谁快过生日了', '最近谁生日'].indexOf(compact) >= 0) {
    const upcoming: LbUpcoming[] = [];
    for (const b of all) {
      for (let add: number = 0; add <= 30; add++) {
        const d: Date = new Date(now.getTime() + add * 86400000);
        if (b.month === d.getMonth() + 1 && b.day === d.getDate()) {
          upcoming.push({ b: b, add: add });
          break;
        }
      }
    }
    if (upcoming.length === 0) { return '最近一个月没有人生日。'; }
    upcoming.sort((x: LbUpcoming, y: LbUpcoming) => x.add - y.add);
    return '最近的生日：\n' + upcoming.map((u: LbUpcoming) =>
      `- ${u.b.name === '我' ? '你' : u.b.name}：${u.b.month}月${u.b.day}日` +
      (u.add === 0 ? '（就是今天）' : `（还有${u.add}天）`)).join('\n');
  }
  return '';
}
/** 打开聊天时主动问候：今天生日问候 + 明天生日提前提醒（每天一次，本机判断）。 */
export async function todayBirthdayGreeting(): Promise<string> {
  const now: Date = new Date();
  const stamp: string = `${now.getFullYear()}-${now.getMonth() + 1}-${now.getDate()}`;
  if (store.lastBirthdayGreet() === stamp) { return ''; }
  const all: BirthdayItem[] = store.birthdays();
  const today: BirthdayItem[] = all.filter((b: BirthdayItem) =>
    b.month === now.getMonth() + 1 && b.day === now.getDate());
  const tmr: Date = new Date(now.getTime() + 86400000);
  const tomorrow: BirthdayItem[] = all.filter((b: BirthdayItem) =>
    b.month === tmr.getMonth() + 1 && b.day === tmr.getDate());
  if (today.length === 0 && tomorrow.length === 0) { return ''; }
  await store.setLastBirthdayGreet(stamp);
  const parts: string[] = [];
  for (const b of today) {
    parts.push(b.name === '我'
      ? '生日快乐！今天是你的生日，愿你新的一岁顺顺利利，有什么愿望说给我听。'
      : `今天是${b.name}的生日，别忘了送上祝福。`);
  }
  for (const b of tomorrow) {
    parts.push(b.name === '我' ? '提醒一下，明天是你的生日。' :
      `提醒一下，明天是${b.name}的生日，记得提前准备祝福。`);
  }
  return parts.join('\n');
}
async function lbRequestPermissions(context: common.UIAbilityContext,
                                    perms: Permissions[]): Promise<boolean[]> {
  try {
    const atManager: abilityAccessCtrl.AtManager = abilityAccessCtrl.createAtManager();
    const result: abilityAccessCtrl.PermissionRequestResult =
      await atManager.requestPermissionsFromUser(context, perms);
    return result.authResults.map((v: number) => v === 0);
  } catch (e) {
    return perms.map(() => false);
  }
}
/** 按需申请权限后读联系人 + 日历生日，存本机并排提前一天提醒。不走云端。 */
async function lbSyncBirthdays(context: common.UIAbilityContext): Promise<string> {
  const granted: boolean[] = await lbRequestPermissions(context,
    ['ohos.permission.READ_CONTACTS', 'ohos.permission.READ_CALENDAR']);
  const found: BirthdayItem[] = [];
  const notes: string[] = [];
  if (granted[0]) {
    try {
      const contacts: contact.Contact[] = await contact.queryContacts(context);
      for (const c of contacts) {
        const name: string = (c.name && c.name.fullName) ? c.name.fullName : '';
        if (name.length === 0) { continue; }
        for (const ev of (c.events ?? [])) {
          // labelId 3 = EVENT_BIRTHDAY；eventDate 形如 1995-06-15
          if (ev.labelId !== 3 || !ev.eventDate) { continue; }
          const dm: RegExpExecArray | null =
            /(\d{1,2})[-/](\d{1,2})$/.exec(ev.eventDate.trim());
          if (dm) {
            found.push({ name: name, month: parseInt(dm[1]),
              day: parseInt(dm[2]), source: 'contact' });
          }
        }
      }
    } catch (e) { notes.push('联系人没读成'); }
  } else { notes.push('联系人权限没开'); }
  if (granted[1]) {
    try {
      const mgr: calendarManager.CalendarManager =
        calendarManager.getCalendarManager(context);
      const calendars: calendarManager.Calendar[] = await mgr.getAllCalendars();
      for (const cal of calendars) {
        const events: calendarManager.Event[] = await cal.getEvents();
        for (const ev of events) {
          const title: string = ev.title ?? '';
          if (title.indexOf('生日') < 0 || !ev.startTime) { continue; }
          let name: string = title.replace('的生日', '').replace('生日', '').trim();
          if (name.length === 0) { name = '家人'; }
          const d: Date = new Date(ev.startTime);
          found.push({ name: name, month: d.getMonth() + 1,
            day: d.getDate(), source: 'calendar' });
        }
      }
    } catch (e) { notes.push('日历没读成'); }
  } else { notes.push('日历权限没开'); }
  const seen: string[] = [];
  let saved: number = 0;
  for (const b of found) {
    const key: string = `${b.name}|${b.month}|${b.day}`;
    if (seen.indexOf(key) >= 0) { continue; }
    seen.push(key);
    await lbSaveBirthday(b);
    saved++;
  }
  if (saved === 0) {
    return '没读到生日' + (notes.length === 0
      ? '。联系人或日历里先填上生日，或者直接说「记住妈妈的生日是X月X日」。'
      : `（${notes.join('、')}）。去系统设置里允许小白读取，或者直接说「记住妈妈的生日是X月X日」。`);
  }
  return `同步好了，从手机里读到${saved}个生日，已存本机。我会提前一天提醒你，当天也会再提醒一次。` +
    (notes.length === 0 ? '' : `（${notes.join('、')}，那部分没读到。）`);
}
/** 按需申请日历权限，读今天日程本机直答。 */
async function lbTodaySchedule(context: common.UIAbilityContext): Promise<string> {
  const granted: boolean[] = await lbRequestPermissions(context,
    ['ohos.permission.READ_CALENDAR']);
  if (!granted[0]) {
    return '日历权限没开，我看不到你的日程。去系统设置里允许小白读取日历，我就能帮你盯着安排了。';
  }
  try {
    const mgr: calendarManager.CalendarManager =
      calendarManager.getCalendarManager(context);
    const calendars: calendarManager.Calendar[] = await mgr.getAllCalendars();
    const now: Date = new Date();
    const start: number = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
    const end: number = start + 86400000;
    const items: LbScheduleItem[] = [];
    for (const cal of calendars) {
      const events: calendarManager.Event[] = await cal.getEvents();
      for (const ev of events) {
        if (ev.startTime && ev.startTime >= start && ev.startTime < end) {
          items.push({ title: ev.title ?? '日程', start: ev.startTime,
            allDay: ev.isAllDay ?? false });
        }
      }
    }
    if (items.length === 0) { return '今天日历上没有安排，可以轻松一点。'; }
    items.sort((a: LbScheduleItem, b: LbScheduleItem) => a.start - b.start);
    return '今天的安排：\n' + items.map((it: LbScheduleItem) => {
      if (it.allDay) { return `- 全天：${it.title}`; }
      const d: Date = new Date(it.start);
      const min: string = d.getMinutes() < 10 ? `0${d.getMinutes()}` : `${d.getMinutes()}`;
      return `- ${d.getHours()}:${min} ${it.title}`;
    }).join('\n');
  } catch (e) {
    return '日历没读成，稍后再让我看一次。';
  }
}
/** 本机快答入口：命中返回回复；匹配不上返回空串（走云端）。 */
export async function localBrainReply(rawText: string,
                                      context: common.UIAbilityContext | null): Promise<string> {
  const raw: string = rawText.trim();
  if (raw.length === 0 || raw.indexOf('\n') >= 0) { return ''; }
  const stripped: string = raw.replace(/[。！？!?~～… ]+$/, '');
  const compact: string = stripped.replace(/\s+/g, '').toLowerCase();
  if (compact.length === 0 || compact.length > 120) { return ''; }
  const now: Date = new Date();
  // 按需权限的本机命令（需要 context 弹权限窗）
  if (context && ['同步生日', '读取联系人生日', '读取日历生日', '开启生日提醒',
    '同步联系人生日', '同步日历生日', '导入生日'].indexOf(compact) >= 0) {
    return lbSyncBirthdays(context);
  }
  if (context && ['今天有什么安排', '看看今天的日历', '今天的日程', '查看今天日程',
    '我今天有什么事'].indexOf(compact) >= 0) {
    return lbTodaySchedule(context);
  }
  let reply: string = await lbBirthdayCommand(compact, now);
  if (reply.length > 0) { return reply; }
  reply = await lbStoreCommands(stripped, compact);
  if (reply.length > 0) { return reply; }
  reply = await lbReminder(compact, now);
  if (reply.length > 0) { return reply; }
  if (compact.length > 40) { return ''; }
  reply = lbWeatherCache(compact);
  if (reply.length > 0) { return reply; }
  const complex: string[] = ['为什么', '怎么', '如何', '帮我写', '写一', '分析', '解释',
    '推荐', '天气', '新闻', '搜索', '查一下', '讲个', '故事', '笑话', '翻译', '评价', '觉得'];
  for (const kw of complex) {
    if (compact.indexOf(kw) >= 0) { return ''; }
  }
  return lbGreeting(compact, now) || lbTimeReply(compact, now) ||
    lbConvert(compact) || lbCalcReply(compact);
}
