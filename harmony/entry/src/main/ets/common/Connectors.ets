/** 连接器 10 平台（与安卓 Connectors.java 同步）。
 *  鸿蒙直连方式：Want 深链打开对应鸿蒙原生 App（装了就跳 App），未装/失败则打开官方网页，
 *  用户在平台自己的页面登录（会话只存本地），不收集密码、不绕过登录/验证码，
 *  发布/下单/付款永远由用户在平台内确认。图标二进制传不了 GitHub，列表用品牌色块+首字，
 *  真机可换各平台真实图标（商标归权利方，仅作识别）。 */
export interface ConnectorService {
  id: string; name: string; desc: string; homeUrl: string; searchUrl: string;
  bundleName: string; color: string;
}
export const CONNECTORS: ConnectorService[] = [
  { id: 'wechat', name: '微信', desc: '打开微信、分享内容到微信', homeUrl: 'https://mp.weixin.qq.com/',
    searchUrl: 'https://mp.weixin.qq.com/', bundleName: 'com.tencent.wechat', color: '#07C160' },
  { id: 'taobao', name: '淘宝', desc: '搜商品、看订单（下单付款在淘宝内确认）', homeUrl: 'https://www.taobao.com/',
    searchUrl: 'https://s.taobao.com/search?q={q}', bundleName: 'com.taobao.taobao4hmos', color: '#FF6A00' },
  { id: 'jd', name: '京东', desc: '搜商品、比价、看订单', homeUrl: 'https://www.jd.com/',
    searchUrl: 'https://search.jd.com/Search?keyword={q}', bundleName: 'com.jd.hm.mall', color: '#E1251B' },
  { id: 'meituan', name: '美团', desc: '搜美食/外卖/团购', homeUrl: 'https://www.meituan.com/',
    searchUrl: 'https://www.meituan.com/s/{q}/', bundleName: 'com.sankuai.hmeituan', color: '#FFC300' },
  { id: 'alipay', name: '支付宝', desc: '打开支付宝（付款永远由你本人确认）', homeUrl: 'https://www.alipay.com/',
    searchUrl: 'https://www.alipay.com/', bundleName: 'com.alipay.mobile.client', color: '#1677FF' },
  { id: 'xiaohongshu', name: '小红书', desc: '看笔记、发笔记', homeUrl: 'https://www.xiaohongshu.com/',
    searchUrl: 'https://www.xiaohongshu.com/search_result?keyword={q}', bundleName: 'com.xingin.xhs_hos', color: '#FF2442' },
  { id: 'douyin', name: '抖音', desc: '看视频、搜内容', homeUrl: 'https://www.douyin.com/',
    searchUrl: 'https://www.douyin.com/search/{q}', bundleName: 'com.ss.hm.ugc.aweme', color: '#161823' },
  { id: 'kuaishou', name: '快手', desc: '看视频、搜内容', homeUrl: 'https://www.kuaishou.com/',
    searchUrl: 'https://www.kuaishou.com/search/video?searchKey={q}', bundleName: 'com.kuaishou.hmapp', color: '#FF4906' },
  { id: 'weibo', name: '微博', desc: '看热搜、发微博', homeUrl: 'https://weibo.com/',
    searchUrl: 'https://s.weibo.com/weibo?q={q}', bundleName: 'com.sina.weibo.stage', color: '#E6162D' },
  { id: 'qishui', name: '汽水音乐', desc: '听歌、搜歌', homeUrl: 'https://www.qishui.com/',
    searchUrl: 'https://www.qishui.com/search?keyword={q}', bundleName: 'com.luna.hmmusic', color: '#00C2A8' },
];
export function connectorByName(name: string): ConnectorService | null {
  for (const s of CONNECTORS) { if (s.name === name.trim() || s.id === name.trim()) { return s; } }
  return null;
}
export function searchLink(service: ConnectorService, query: string): string {
  return service.searchUrl.replace('{q}', encodeURIComponent(query));
}
