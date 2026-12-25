import { http } from '@kit.NetworkKit';
import { store } from './Store';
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
      header: { 'User-Agent': 'Mozilla/5.0 (HarmonyOS) Xiaobai/0.6.0' }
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
    const geoRaw: string = await httpGet(
      `https://geocoding-api.open-meteo.com/v1/search?name=${encodeURIComponent(name)}&count=1&language=zh`);
    const geo: ESObject = JSON.parse(geoRaw) as ESObject;
    const results: ESObject[] = (geo['results'] ?? []) as ESObject[];
    if (results.length === 0) { return `没找到「${name}」这个地方，换个城市名试试？`; }
    const lat: number = results[0]['latitude'] as number;
    const lon: number = results[0]['longitude'] as number;
    const raw: string = await httpGet(
      `https://api.open-meteo.com/v1/forecast?latitude=${lat}&longitude=${lon}` +
      '&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m' +
      '&daily=temperature_2m_max,temperature_2m_min&timezone=Asia%2FShanghai&forecast_days=1');
    const data: ESObject = JSON.parse(raw) as ESObject;
    const cur: ESObject = data['current'] as ESObject;
    const daily: ESObject = data['daily'] as ESObject;
    const maxArr: number[] = daily['temperature_2m_max'] as number[];
    const minArr: number[] = daily['temperature_2m_min'] as number[];
    return `${name}现在 ${cur['temperature_2m']}°C，湿度 ${cur['relative_humidity_2m']}%，` +
      `风速 ${cur['wind_speed_10m']} km/h；今天最高 ${maxArr[0]}°C、最低 ${minArr[0]}°C。`;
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
      return `现在是 ${now.getFullYear()}年${now.getMonth() + 1}月${now.getDate()}日 ` +
        `${now.getHours()}:${now.getMinutes() < 10 ? '0' : ''}${now.getMinutes()}，星期${weekdays[now.getDay()]}。`;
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
export function toolStepLabel(name: string): string {
  switch (name) {
    case 'weather': return '正在查天气';
    case 'search': return '正在联网搜索';
    case 'calc': return '正在计算';
    case 'connector_open': case 'connector_search': return '正在打开连接器';
    default: return '正在办事';
  }
}
