/** JSON 字符串安全提取：缺失 / JSON null / 字面 "null" 一律空串（防 null 刷屏，与安卓 JsonText 同步）。 */
export function jsonText(value: Object | null | undefined): string {
  if (value === null || value === undefined) { return ''; }
  if (typeof value === 'string') {
    const s: string = value as string;
    return (s === 'null' || s === 'undefined') ? '' : s;
  }
  if (typeof value === 'number' || typeof value === 'boolean') { return `${value}`; }
  return '';
}
export function cleanNullSpam(text: string): string {
  let s: string = text.replace(/(null\s*){3,}/gi, '');
  s = s.replace(/^\s*(null|undefined)\s*$/gim, '');
  s = s.replace(/\bundefined\b/gi, '');
  return s.replace(/\n{3,}/g, '\n\n').trim();
}
/** 显示/朗读前守卫：清掉残留工具语法与协议痕迹，永不泄漏。 */
export function guardOutput(text: string): string {
  let s: string = text;
  s = s.replace(/【\s*(工具结果|系统|内部)\s*】\s*[:：]?\s*/g, '');
  s = s.replace(/^(工具结果|tool_result)\s*[:：]\s*/gm, '');
  s = s.replace(/（已查到：/g, '').replace(/请用大白话告诉用户。?/g, '');
  s = s.replace(/\[\[TOOL:[^\]]*\]\]/g, '');
  s = s.replace(/\[\[OPTIONS:[^\]]*\]\]/g, '');
  s = s.replace(/<tool_call>[\s\S]*?<\/tool_call>/g, '');
  s = s.replace(/（调用[^）]*\{[^）]*）/g, '');
  s = s.replace(/`[^`]*\{[^`]*`/g, '');
  s = s.replace(/^\s*\{[^\n]*\}\s*$/gm, '');
  return cleanNullSpam(s);
}
