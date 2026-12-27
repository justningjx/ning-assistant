package main

const indexHTML = `<!DOCTYPE html>
<html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>小白</title>
<style>
*{box-sizing:border-box}body{margin:0;font-family:-apple-system,"PingFang SC","Microsoft YaHei",sans-serif;background:#f6f7fb;color:#222}
.wrap{max-width:760px;margin:0 auto;height:100vh;display:flex;flex-direction:column}
header{display:flex;align-items:center;gap:12px;padding:12px 16px;background:#fff;border-bottom:1px solid #e6e8f0}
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
#settings{display:none;background:#fff;border-bottom:1px solid #e6e8f0;padding:16px}
#settings label{display:block;font-size:14px;color:#555;margin:10px 0 4px}
#settings input[type=text],#settings input[type=password]{width:100%;padding:10px;border:1px solid #d8dce8;border-radius:8px;font-size:15px}
.note{color:#888;font-size:13px;line-height:1.6}
#openBtn{display:none}
</style></head><body>
<div class="wrap">
<header><img id="skinImg" src="/skin/xiaopang.png" alt="小胖"><div class="t"><b>小白</b><div id="status">本机模式（设置里填硅基流动 Key 可联网对话）</div></div>
<button class="ghost" id="setBtn">设置</button></header>
<div id="settings">
<label>硅基流动 API Key（免费注册 cloud.siliconflow.cn 获取，只存这台 Mac 本机，不上传）</label>
<input type="password" id="key" placeholder="已保存的 Key 不回显；留空 = 不改动">
<label>形象（默认小胖，可切换小白猫）</label>
<select id="skin" style="width:100%;padding:10px;border:1px solid #d8dce8;border-radius:8px;font-size:15px">
<option value="xiaopang">小胖（默认）</option><option value="xiaocat">小白猫</option></select>
<label>模型（默认免费模型，一般不用改）</label>
<input type="text" id="model">
<label><input type="checkbox" id="clearKey"> 清除已保存的 Key</label>
<p class="note">生成的文件直接存在「文稿/XiaobaiFiles」里。关掉浏览器页不会退出小白，要退出请在程序坞右键小白图标选「退出」。</p>
<button id="saveBtn">保存</button> <button class="ghost" id="cancelBtn">取消</button>
</div>
<div id="chat"></div>
<div class="bar">
<input id="input" placeholder="跟小白说点什么…（试试：现在几点 / 12*8+5 / 生成文件 / 你能干什么）">
<button class="ghost" id="openBtn">打开文件</button>
<button id="sendBtn">发送</button>
</div></div>
<script>
var TOKEN="__TOKEN__";
var chat=document.getElementById('chat'),input=document.getElementById('input'),
sendBtn=document.getElementById('sendBtn'),openBtn=document.getElementById('openBtn'),working=false;
function add(cls,text){var d=document.createElement('div');d.className='msg '+cls;d.textContent=text;chat.appendChild(d);chat.scrollTop=chat.scrollHeight;return d;}
function api(path,body){return fetch(path,{method:'POST',headers:{'Content-Type':'application/json','X-Xiaobai-Token':TOKEN},body:JSON.stringify(body||{})}).then(function(r){return r.json()});}
function refresh(){fetch('/api/status?t='+TOKEN).then(function(r){return r.json()}).then(function(s){
document.getElementById('status').textContent=s.has_key?'已连接硅基流动':'本机模式（设置里填硅基流动 Key 可联网对话）';
document.getElementById('model').value=s.model;
document.getElementById('skin').value=s.skin||'xiaopang';
document.getElementById('skinImg').src='/skin/'+(s.skin||'xiaopang')+'.png';});}
add('xb','你好，我是小白。可以直接跟我聊天；还没填 Key 的话，点右上角「设置」填硅基流动的免费 Key 就能联网。也可以先让我报时间、算数、生成文件，或者问我「你能干什么」。');
refresh();
function send(){if(working)return;var q=input.value.trim();if(!q)return;input.value='';add('me',q);
working=true;sendBtn.disabled=true;
var w=add('xb working','工作中');var dots=0;
var timer=setInterval(function(){dots=(dots+1)%4;w.textContent='工作中'+'...'.slice(0,dots);},400);
api('/api/chat',{q:q}).then(function(r){clearInterval(timer);w.className='msg xb';w.textContent=r.reply;
if(r.file)openBtn.style.display='block';chat.scrollTop=chat.scrollHeight;})
.catch(function(){clearInterval(timer);w.className='msg xb';w.textContent='小白这边出了点问题，稍后再试。';})
.then(function(){working=false;sendBtn.disabled=false;input.focus();});}
sendBtn.onclick=send;
input.addEventListener('keydown',function(e){if(e.key==='Enter')send();});
openBtn.onclick=function(){api('/api/open-file',{});};
document.getElementById('setBtn').onclick=function(){var s=document.getElementById('settings');s.style.display=s.style.display==='block'?'none':'block';};
document.getElementById('cancelBtn').onclick=function(){document.getElementById('settings').style.display='none';};
document.getElementById('saveBtn').onclick=function(){
var body={skin:document.getElementById('skin').value,model:document.getElementById('model').value};var kv=document.getElementById('key').value;if(kv)body.api_key=kv;else if(document.getElementById('clearKey').checked)body.api_key='';
api('/api/settings',body)
.then(function(){document.getElementById('settings').style.display='none';document.getElementById('key').value='';refresh();add('xb','设置保存好了。');});};
input.focus();
</script></body></html>`
