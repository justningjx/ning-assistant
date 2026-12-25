/** 宽容工具解析（与安卓 v0.4.8 同步）：认 [[TOOL:...]]、裸一行 weather {...}、<tool_call>、
 *  json 围栏、{"tool":...}、函数式 weather("章丘")；strip 保证工具语法永不显示。 */
export interface ToolCall { name: string; argsJson: string; }
const KNOWN: string[] = ['time', 'calc', 'weather', 'search', 'fetch', 'note', 'notes',
  'remember', 'recall', 'connector_search', 'connector_open'];
const ALIAS: Record<string, string> = {
  'get_weather': 'weather', 'get_time': 'time', 'calculator': 'calc',
  'web_search': 'search', 'open_connector': 'connector_open'
};
function normName(raw: string): string {
  const n: string = raw.trim().toLowerCase();
  return ALIAS[n] !== undefined ? ALIAS[n] : n;
}
function fixJson(raw: string): string {
  let s: string = raw.trim();
  if (s.length === 0) { return '{}'; }
  s = s.replace(/'/g, '"');
  s = s.replace(/([{,]\s*)([A-Za-z_][A-Za-z0-9_]*)\s*:/g, '$1"$2":');
  try { JSON.parse(s); return s; } catch (e) { return '{}'; }
}
export function parseTool(text: string): ToolCall | null {
  if (!text) { return null; }
  let m: RegExpExecArray | null = /\[\[TOOL:\s*([A-Za-z_]+)\s*(\{[\s\S]*?\})?\s*\]\]/.exec(text);
  if (m) { return { name: normName(m[1]), argsJson: fixJson(m[2] ?? '{}') }; }
  m = /<tool_call>\s*([A-Za-z_]+)\s*(\{[\s\S]*?\})?\s*<\/tool_call>/.exec(text);
  if (m) { return { name: normName(m[1]), argsJson: fixJson(m[2] ?? '{}') }; }
  m = /\{\s*"tool"\s*:\s*"([A-Za-z_]+)"[\s\S]*?"(?:args|arguments|parameters)"\s*:\s*(\{[\s\S]*?\})\s*\}/.exec(text);
  if (m) { return { name: normName(m[1]), argsJson: fixJson(m[2]) }; }
  const lines: string[] = text.split('\n');
  for (const line of lines) {
    const t: string = line.trim().replace(/^```(?:json)?/, '').replace(/```$/, '').trim();
    const bare: RegExpExecArray | null = /^([A-Za-z_]+)\s*(\{[\s\S]*\})$/.exec(t);
    if (bare && KNOWN.indexOf(normName(bare[1])) >= 0) {
      return { name: normName(bare[1]), argsJson: fixJson(bare[2]) };
    }
    const fn: RegExpExecArray | null = /^([A-Za-z_]+)\(\s*"([^"]*)"\s*\)$/.exec(t);
    if (fn && KNOWN.indexOf(normName(fn[1])) >= 0) {
      const key: string = normName(fn[1]) === 'weather' ? 'city' :
        (normName(fn[1]) === 'search' ? 'query' : 'text');
      return { name: normName(fn[1]), argsJson: JSON.stringify({ [key]: fn[2] }) };
    }
  }
  return null;
}
export function looksLikeToolCall(text: string): boolean {
  return /\[\[TOOL:|<tool_call>|"tool"\s*:/.test(text) ||
    /^\s*[A-Za-z_]+\s*\{[\s\S]*\}\s*$/m.test(text);
}
export function stripToolSyntax(text: string): string {
  let s: string = text.replace(/\[\[TOOL:[^\]]*\]\]/g, '');
  s = s.replace(/<tool_call>[\s\S]*?<\/tool_call>/g, '');
  const kept: string[] = [];
  for (const line of s.split('\n')) {
    const t: string = line.trim();
    const bare: RegExpExecArray | null = /^([A-Za-z_]+)\s*\{[\s\S]*\}$/.exec(t);
    if (bare && KNOWN.indexOf(normName(bare[1])) >= 0) { continue; }
    kept.push(line);
  }
  return kept.join('\n').trim();
}
export function parseOptions(text: string): string[] {
  const m: RegExpExecArray | null = /\[\[OPTIONS:\s*([^\]]+)\]\]/.exec(text);
  if (!m) { return []; }
  return m[1].split('|').map((s: string) => s.trim()).filter((s: string) => s.length > 0);
}
