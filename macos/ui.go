package main

const indexHTML = `<!DOCTYPE html>
<html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>小白</title>
<style>
*{box-sizing:border-box}body{margin:0;font-family:-apple-system,"PingFang SC","Microsoft YaHei",sans-serif;background:radial-gradient(600px 400px at 15% 0%,rgba(142,197,255,.55),transparent 60%),radial-gradient(500px 380px at 90% 30%,rgba(255,199,214,.5),transparent 60%),linear-gradient(135deg,#e3f0ff,#f7faff 55%,#fff0f3);color:#222}
.wrap{max-width:760px;margin:0 auto;height:100vh;display:flex;flex-direction:column}
header{display:flex;align-items:center;gap:12px;padding:12px 16px;background:rgba(255,255,255,.72);backdrop-filter:blur(14px);border-bottom:1px solid #e6e8f0}
header img{width:52px;height:60px;object-fit:contain}
header .t{flex:1}header .t b{font-size:20px}header .t div{color:#888;font-size:13px;margin-top:2px}
button{border:0;border-radius:10px;padding:10px 16px;background:#4f7cff;color:#fff;font-size:15px;cursor:pointer}
button.ghost{background:#eef1f8;color:#333}button:disabled{opacity:.5;cursor:default}
#chat{flex:1;overflow-y:auto;padding:16px}
.msg{max-width:82%;padding:10px 14px;border-radius:16px;margin:8px 0;white-space:pre-wrap;line-height:1.55;clear:both}
.me{background:#4f7cff;color:#fff;float:right;border-bottom-right-radius:4px}
.xb{background:#fff;float:left;border-bottom-left-radius:4px;box-shadow:0 1px 3px rgba(0,0,0,.06)}
.working{color:#888}
.bar{display:flex;gap:8px;padding:12px;background:#fff;border-top:1px solid #e6e8f0}
.bar input{flex:1;padding:12px;border:1px solid #d8dce8;border-radius:10px;font-size:16px;outline:none}
#settings{display:none;background:#f6f7fb;border-bottom:1px solid #e6e8f0;padding:16px}
#settings label{display:block;font-size:14px;color:#555;margin:10px 0 4px}
#settings input[type=text],#settings input[type=password]{width:100%;padding:10px;border:1px solid #d8dce8;border-radius:8px;font-size:15px}
/* v0.7.50 设置折叠分组统一风格（与安卓一致）：白卡片+左侧图标+标题/灰说明+右箭头 */
.card{background:rgba(255,255,255,.82);backdrop-filter:blur(14px);border:1px solid #e6e8f0;border-radius:20px;margin:0 0 14px;overflow:hidden}
.foldrow{display:flex;align-items:center;gap:14px;width:100%;background:#fff;color:#222;text-align:left;padding:15px 18px;border-radius:0}
.foldrow .fic{display:flex;align-items:center;color:#222}
.foldrow .ft{flex:1}
.foldrow .ft b{display:block;font-size:17px;font-weight:500}
.foldrow .ft span{color:#888;font-size:13px}
.foldrow .chev{color:#999;font-size:20px;line-height:1;transition:transform .2s}
.card.open .chev{transform:rotate(90deg)}
.cardbody{display:none;padding:2px 18px 16px;border-top:1px solid #eef0f5}
.card.open .cardbody{display:block}
.note{color:#888;font-size:13px;line-height:1.6}
#openBtn{display:none}
#preview{display:none;padding:8px 12px 0;background:#fff}
#preview .thumb{position:relative;display:inline-block}
#preview img{width:72px;height:72px;object-fit:cover;border-radius:12px;display:block}
#preview .x{position:absolute;top:-8px;right:-8px;width:24px;height:24px;border-radius:50%;background:#333;color:#fff;padding:0;font-size:14px;line-height:24px}
</style></head><body>
<div class="wrap">
<header><img id="skinImg" src="/skin/xiaopang.png" alt="小胖"><div class="t"><b>小白</b><div id="status">本机模式（设置里填硅基流动 Key 可联网对话）</div></div>
<button class="ghost" id="setBtn">设置</button></header>
<div id="settings">
<div class="card open">
<button class="foldrow" type="button"><span class="fic"><svg width="25" height="25" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><line x1="4" y1="7" x2="20" y2="7"/><circle cx="9" cy="7" r="2.2" fill="#fff"/><line x1="4" y1="12" x2="20" y2="12"/><circle cx="15" cy="12" r="2.2" fill="#fff"/><line x1="4" y1="17" x2="20" y2="17"/><circle cx="7" cy="17" r="2.2" fill="#fff"/></svg></span><span class="ft"><b>模型配置</b><span>小白的大脑：硅基流动 Key / 模型</span></span><span class="chev">›</span></button>
<div class="cardbody">
<label>硅基流动 API Key（免费注册 cloud.siliconflow.cn 获取，只存这台 Mac 本机，不上传）</label>
<input type="password" id="key" placeholder="已保存的 Key 不回显；留空 = 不改动">
<label>模型（默认免费模型，一般不用改）</label>
<input type="text" id="model">
<label><input type="checkbox" id="clearKey"> 清除已保存的 Key</label>
</div></div>
<div class="card">
<button class="foldrow" type="button"><span class="fic"><svg width="25" height="25" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="12" cy="12" r="4"/><line x1="12" y1="2.5" x2="12" y2="5"/><line x1="12" y1="19" x2="12" y2="21.5"/><line x1="2.5" y1="12" x2="5" y2="12"/><line x1="19" y1="12" x2="21.5" y2="12"/><line x1="5.2" y1="5.2" x2="7" y2="7"/><line x1="17" y1="17" x2="18.8" y2="18.8"/><line x1="18.8" y1="5.2" x2="17" y2="7"/><line x1="7" y1="17" x2="5.2" y2="18.8"/></svg></span><span class="ft"><b>形象</b><span>小胖（默认）/ 小白猫 / 小羊切换</span></span><span class="chev">›</span></button>
<div class="cardbody">
<label>形象（默认小胖，可切换小白猫）</label>
<select id="skin" style="width:100%;padding:10px;border:1px solid #d8dce8;border-radius:8px;font-size:15px">
<option value="xiaopang">小胖（默认）</option><option value="xiaocat">小白猫</option><option value="xiaosheep">小羊</option></select>
</div></div>
<div class="card">
<button class="foldrow" type="button"><span class="fic"><svg width="25" height="25" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="12" cy="8" r="4"/><path d="M4 21c0-4 3.6-6 8-6s8 2 8 6"/></svg></span><span class="ft"><b>我的账户</b><span>本地版 · 数据只存在这台 Mac 上</span></span><span class="chev">›</span></button>
<div class="cardbody">
<p class="note">小白本地版 · 数据只存在这台 Mac 上，没有云端账户。生成的文件直接存在「文稿/XiaobaiFiles」里。关掉浏览器页不会退出小白，要退出请在程序坞右键小白图标选「退出」。</p>
</div></div>
<p class="note" id="verNote"></p>
<button id="saveBtn">保存</button> <button class="ghost" id="cancelBtn">取消</button>
</div>
<div id="chat"></div>
<div id="preview"><span class="thumb"><img id="previewImg" alt=""><button class="x" id="previewX" type="button">×</button></span></div>
<div class="bar">
<button class="ghost" id="imgBtn" type="button" title="发图片">＋</button>
<input type="file" id="fileInput" accept="image/*" style="display:none">
<input id="input" placeholder="跟小白说点什么…（试试：现在几点 / 12*8+5 / 生成文件 / 你能干什么）">
<button class="ghost" id="openBtn">打开文件</button>
<button id="sendBtn">发送</button>
</div></div>
<script>
var TOKEN="__TOKEN__";
var chat=document.getElementById('chat'),input=document.getElementById('input'),
sendBtn=document.getElementById('sendBtn'),openBtn=document.getElementById('openBtn'),working=false,pendingImage=null;
function add(cls,text){var d=document.createElement('div');d.className='msg '+cls;d.textContent=text;chat.appendChild(d);chat.scrollTop=chat.scrollHeight;return d;}
function api(path,body){return fetch(path,{method:'POST',headers:{'Content-Type':'application/json','X-Xiaobai-Token':TOKEN},body:JSON.stringify(body||{})}).then(function(r){return r.json()});}
function refresh(){fetch('/api/status?t='+TOKEN).then(function(r){return r.json()}).then(function(s){
document.getElementById('status').textContent=s.has_key?'已连接硅基流动':'本机模式（设置里填硅基流动 Key 可联网对话）';
document.getElementById('model').value=s.model;
document.getElementById('skin').value=s.skin||'xiaopang';
document.getElementById('skinImg').src='/skin/'+(s.skin||'xiaopang')+'.png';if(s.version)document.getElementById('verNote').textContent='小白 v'+s.version+' · macOS · 小胖形象（默认，可换小白猫）';});}
add('xb','你好，我是小白。可以直接跟我聊天；还没填 Key 的话，点右上角「设置」填硅基流动的免费 Key 就能联网。也可以先让我报时间、算数、生成文件，或者问我「你能干什么」。');
refresh();
document.getElementById('imgBtn').onclick=function(){document.getElementById('fileInput').click();};
document.getElementById('fileInput').onchange=function(e){var f=e.target.files[0];if(!f)return;
var r=new FileReader();r.onload=function(){var url=r.result;pendingImage={b64:url.split(',')[1],mime:f.type||'image/jpeg',url:url};
document.getElementById('previewImg').src=url;document.getElementById('preview').style.display='block';};r.readAsDataURL(f);e.target.value='';};
document.getElementById('previewX').onclick=function(){pendingImage=null;document.getElementById('preview').style.display='none';};
function send(){if(working)return;var q=input.value.trim();if(!q&&!pendingImage)return;input.value='';
var img=pendingImage;pendingImage=null;document.getElementById('preview').style.display='none';
var bubble=add('me',q||'看看这张图');
if(img){var im=document.createElement('img');im.src=img.url;im.style.cssText='max-width:220px;border-radius:12px;display:block;margin-bottom:6px';bubble.insertBefore(im,bubble.firstChild);}
working=true;sendBtn.disabled=true;
var w=add('xb working','工作中');var dots=0;
var timer=setInterval(function(){dots=(dots+1)%4;w.textContent='工作中'+'...'.slice(0,dots);},400);
api('/api/chat',img?{q:q,image_b64:img.b64,image_mime:img.mime}:{q:q}).then(function(r){clearInterval(timer);w.className='msg xb';w.textContent=r.reply;
if(r.file)openBtn.style.display='block';chat.scrollTop=chat.scrollHeight;})
.catch(function(){clearInterval(timer);w.className='msg xb';w.textContent='小白这边出了点问题，稍后再试。';})
.then(function(){working=false;sendBtn.disabled=false;input.focus();});}
sendBtn.onclick=send;
input.addEventListener('keydown',function(e){if(e.key==='Enter')send();});
openBtn.onclick=function(){api('/api/open-file',{});};
document.getElementById('setBtn').onclick=function(){var s=document.getElementById('settings');s.style.display=s.style.display==='block'?'none':'block';};
document.querySelectorAll('.foldrow').forEach(function(r){r.onclick=function(){r.parentNode.classList.toggle('open');};});
document.getElementById('cancelBtn').onclick=function(){document.getElementById('settings').style.display='none';};
document.getElementById('saveBtn').onclick=function(){
var body={skin:document.getElementById('skin').value,model:document.getElementById('model').value};var kv=document.getElementById('key').value;if(kv)body.api_key=kv;else if(document.getElementById('clearKey').checked)body.api_key='';
api('/api/settings',body)
.then(function(){document.getElementById('settings').style.display='none';document.getElementById('key').value='';refresh();add('xb','设置保存好了。');});};
input.focus();
</script></body></html>`
