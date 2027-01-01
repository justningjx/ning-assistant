// 小白 Windows 版 (Win7/Win11) - 原生 Win32, 静态链接
#define WIN32_LEAN_AND_MEAN
#define _WIN32_WINNT 0x0601
#include <winsock2.h>
#include <ws2tcpip.h>
#include <windows.h>
#include <bcrypt.h>
#include <winhttp.h>
#include <commctrl.h>
#include <shlobj.h>
#include <shellapi.h>
#include <gdiplus.h>
#include <string>
#include <vector>
#include <cmath>
#include <ctime>
#include <commdlg.h>
using namespace Gdiplus;

#define IDC_CHAT 101
#define IDC_INPUT 102
#define IDC_SEND 103
#define IDC_SETTINGS 104
#define IDC_STATUS 105
#define IDC_PROGRESS 106
#define IDC_OPENFILE 107
#define IDC_SKIN 108
#define IDC_IMAGE 109
#define WM_APP_REPLY (WM_APP+1)
#define WM_APP_DONE (WM_APP+2)

static HWND g_hwnd=NULL,g_chat=NULL,g_input=NULL,g_status=NULL,g_prog=NULL,g_openBtn=NULL,g_imgBtn=NULL;
static const wchar_t* kVersion=L"0.7.50";
static std::string g_pendingImageB64; // 待发送图片（base64），发完清空
static std::wstring g_pendingImageName;
static HINSTANCE g_inst=NULL;
static ULONG_PTR g_gdiplus=0;
static Image* g_cat=NULL;
static Image* g_sheep=NULL;   // 第二形象：小白猫
static Image* g_pang=NULL;  // 默认形象：小胖（纯白绒毛、原脸粉腮红）
static std::wstring g_skin=L"xiaopang"; // xiaopang（默认）/ xiaocat，设置里可切换
static std::wstring g_apiKey,g_model=L"Qwen/Qwen2.5-7B-Instruct";
static std::wstring g_lastFile;
static int g_dots=0;
static bool g_working=false;

static std::string ToUtf8(const std::wstring& w){
    if(w.empty()) return "";
    int n=WideCharToMultiByte(CP_UTF8,0,w.c_str(),-1,NULL,0,NULL,NULL);
    std::string s(n-1,0);
    WideCharToMultiByte(CP_UTF8,0,w.c_str(),-1,&s[0],n,NULL,NULL);
    return s;
}
static std::wstring FromUtf8(const std::string& s){
    if(s.empty()) return L"";
    int n=MultiByteToWideChar(CP_UTF8,0,s.c_str(),-1,NULL,0);
    std::wstring w(n-1,0);
    MultiByteToWideChar(CP_UTF8,0,s.c_str(),-1,&w[0],n);
    return w;
}
static std::wstring AppDataDir(){
    wchar_t path[MAX_PATH]={0};
    SHGetFolderPathW(NULL,CSIDL_APPDATA,NULL,0,path);
    std::wstring d=std::wstring(path)+L"\\Xiaobai";
    CreateDirectoryW(d.c_str(),NULL);
    return d;
}
static std::wstring ConfigPath(){ return AppDataDir()+L"\\config.ini"; }
static void LoadConfig(){
    wchar_t buf[1024]={0};
    GetPrivateProfileStringW(L"model",L"api_key",L"",buf,1024,ConfigPath().c_str());
    g_apiKey=buf;
    GetPrivateProfileStringW(L"model",L"model",L"Qwen/Qwen2.5-7B-Instruct",buf,1024,ConfigPath().c_str());
    g_model=buf;
    GetPrivateProfileStringW(L"ui",L"skin",L"xiaopang",buf,1024,ConfigPath().c_str());
    g_skin=(std::wstring(buf)==L"xiaocat")?L"xiaocat":(std::wstring(buf)==L"xiaosheep"?L"xiaosheep":L"xiaopang");
}
static void SaveConfig(){
    WritePrivateProfileStringW(L"model",L"api_key",g_apiKey.c_str(),ConfigPath().c_str());
    WritePrivateProfileStringW(L"model",L"model",g_model.c_str(),ConfigPath().c_str());
    WritePrivateProfileStringW(L"ui",L"skin",g_skin.c_str(),ConfigPath().c_str());
}

// ---------- 匿名报到（主人定版：无开关、无按钮） ----------
// 首次启动自动报到一次：本机 %APPDATA%\Xiaobai\config.ini [stats] 持久保存
// 随机匿名机器标识，发出的是其哈希；报到成功后记账，同一机器只报到一次
// （失败下次启动再试，直到成功一次）。内容与安卓一致：主题
// xiaobai/v1/stats-heartbeat，JSON 只有 id_hash+os+ver+ts，另以保留消息
// 发子主题 xiaobai/v1/stats-heartbeat/<id_hash>。极简 MQTT 3.1.1 QoS0。
static std::string HexOf(const unsigned char* b,int n){
    static const char* H="0123456789abcdef"; std::string o;
    for(int i=0;i<n;i++){ o+=H[b[i]>>4]; o+=H[b[i]&15]; } return o;
}
static bool Sha256(const std::string& in,unsigned char out[32]){
    BCRYPT_ALG_HANDLE alg=NULL; BCRYPT_HASH_HANDLE h=NULL;
    DWORD objLen=0,cb=0; std::vector<unsigned char> obj; bool ok=false;
    if(BCryptOpenAlgorithmProvider(&alg,BCRYPT_SHA256_ALGORITHM,NULL,0)!=0) return false;
    if(BCryptGetProperty(alg,BCRYPT_OBJECT_LENGTH,(PUCHAR)&objLen,sizeof(DWORD),&cb,0)==0){
        obj.resize(objLen);
        if(BCryptCreateHash(alg,&h,obj.data(),objLen,NULL,0,0)==0){
            ok=BCryptHashData(h,(PUCHAR)in.data(),(ULONG)in.size(),0)==0
               &&BCryptFinishHash(h,out,32,0)==0;
            BCryptDestroyHash(h);
        }
    }
    BCryptCloseAlgorithmProvider(alg,0);
    return ok;
}
static void MqttLen(std::string& o,int n){
    do{ unsigned char b=(unsigned char)(n%128); n/=128; if(n>0)b|=0x80; o+=(char)b; }while(n>0);
}
static void MqttUtf(std::string& o,const std::string& s){
    o+=(char)((s.size()>>8)&0xff); o+=(char)(s.size()&0xff); o+=s;
}
static bool MqttSendAll(SOCKET sk,const std::string& d){
    size_t sent=0;
    while(sent<d.size()){ int n=send(sk,d.data()+sent,(int)(d.size()-sent),0);
        if(n<=0) return false; sent+=(size_t)n; }
    return true;
}
static bool MqttPublish(SOCKET sk,const std::string& topic,const std::string& payload,bool retained){
    std::string body; MqttUtf(body,topic); body+=payload;
    std::string pkt; pkt+=(char)(retained?0x31:0x30); MqttLen(pkt,(int)body.size()); pkt+=body;
    return MqttSendAll(sk,pkt);
}
static bool MqttReport(const char* host,const std::string& idHash,const std::string& payload){
    addrinfo hints={0},*res=NULL; hints.ai_family=AF_UNSPEC; hints.ai_socktype=SOCK_STREAM;
    if(getaddrinfo(host,"1883",&hints,&res)!=0) return false;
    SOCKET sk=INVALID_SOCKET;
    for(addrinfo* ai=res;ai;ai=ai->ai_next){
        sk=socket(ai->ai_family,ai->ai_socktype,ai->ai_protocol);
        if(sk==INVALID_SOCKET) continue;
        DWORD tmo=8000;
        setsockopt(sk,SOL_SOCKET,SO_RCVTIMEO,(const char*)&tmo,sizeof(tmo));
        setsockopt(sk,SOL_SOCKET,SO_SNDTIMEO,(const char*)&tmo,sizeof(tmo));
        if(connect(sk,ai->ai_addr,(int)ai->ai_addrlen)==0) break;
        closesocket(sk); sk=INVALID_SOCKET;
    }
    freeaddrinfo(res);
    if(sk==INVALID_SOCKET) return false;
    bool ok=false;
    std::string body; MqttUtf(body,"MQTT");
    body+=(char)4; body+=(char)2; body+=(char)0; body+=(char)60; // 3.1.1 clean session
    MqttUtf(body,"xiaobai-windows-"+idHash.substr(0,8));
    std::string pkt; pkt+=(char)0x10; MqttLen(pkt,(int)body.size()); pkt+=body;
    if(MqttSendAll(sk,pkt)){
        unsigned char ack[4]={0}; int got=0;
        while(got<4){ int n=recv(sk,(char*)ack+got,4-got,0); if(n<=0) break; got+=n; }
        if(got==4&&ack[0]==0x20&&ack[3]==0){
            ok=MqttPublish(sk,"xiaobai/v1/stats-heartbeat",payload,false)
               &&MqttPublish(sk,"xiaobai/v1/stats-heartbeat/"+idHash,payload,true);
            if(ok){ Sleep(300); std::string bye; bye+=(char)0xE0; bye+=(char)0; MqttSendAll(sk,bye); }
        }
    }
    closesocket(sk);
    return ok;
}
static DWORD WINAPI ReportThread(LPVOID){
    wchar_t buf[256]={0};
    GetPrivateProfileStringW(L"stats",L"reported",L"0",buf,256,ConfigPath().c_str());
    if(std::wstring(buf)==L"1") return 0; // 同一机器只报到一次
    GetPrivateProfileStringW(L"stats",L"anon_id",L"",buf,256,ConfigPath().c_str());
    std::wstring anonW=buf;
    if(anonW.empty()){
        unsigned char rnd[16]={0};
        if(BCryptGenRandom(NULL,rnd,16,BCRYPT_USE_SYSTEM_PREFERRED_RNG)!=0) return 0;
        anonW=FromUtf8(HexOf(rnd,16));
        WritePrivateProfileStringW(L"stats",L"anon_id",anonW.c_str(),ConfigPath().c_str());
    }
    unsigned char hash[32]={0};
    if(!Sha256("xiaobai-stats-v1|"+ToUtf8(anonW),hash)) return 0;
    std::string idHash=HexOf(hash,16); // 32 位十六进制，与安卓一致
    FILETIME ft; GetSystemTimeAsFileTime(&ft);
    unsigned long long ms=(((unsigned long long)ft.dwHighDateTime<<32)|ft.dwLowDateTime)/10000ULL
                          -11644473600000ULL;
    char payload[256];
    snprintf(payload,sizeof(payload),
        "{\"id_hash\":\"%s\",\"os\":\"windows\",\"ver\":\"%s\",\"ts\":%llu}",
        idHash.c_str(),ToUtf8(kVersion).c_str(),ms);
    WSADATA wsa;
    if(WSAStartup(MAKEWORD(2,2),&wsa)!=0) return 0;
    const char* hosts[]={"broker.emqx.io","test.mosquitto.org","broker.hivemq.com"};
    for(int i=0;i<3;i++){
        if(MqttReport(hosts[i],idHash,payload)){
            WritePrivateProfileStringW(L"stats",L"reported",L"1",ConfigPath().c_str());
            break;
        }
    }
    WSACleanup();
    return 0;
}

static void AppendChat(const std::wstring& who,const std::wstring& text){
    std::wstring line=who+L"："+text+L"\r\n\r\n";
    int len=GetWindowTextLengthW(g_chat);
    SendMessageW(g_chat,EM_SETSEL,len,len);
    SendMessageW(g_chat,EM_REPLACESEL,FALSE,(LPARAM)line.c_str());
    SendMessageW(g_chat,EM_SCROLLCARET,0,0);
}
static void SetWorking(bool on){
    g_working=on;
    ShowWindow(g_prog,on?SW_SHOW:SW_HIDE);
    if(on){ SendMessageW(g_prog,PBM_SETMARQUEE,TRUE,30); SetTimer(g_hwnd,1,400,NULL); }
    else { SendMessageW(g_prog,PBM_SETMARQUEE,FALSE,0); KillTimer(g_hwnd,1);
           SetWindowTextW(g_status,g_apiKey.empty()?L"本机模式（设置里填硅基流动 Key 可联网对话）":L"已连接硅基流动"); }
}
// ---------- 本机能力 ----------
static bool Contains(const std::wstring& s,const wchar_t* k){ return s.find(k)!=std::wstring::npos; }
struct Calc{ const wchar_t* p; bool ok;
    double expr(){ double v=term(); while(ok&&(*p==L'+'||*p==L'-')){ wchar_t op=*p++; double r=term(); v=(op==L'+')?v+r:v-r; } return v; }
    double term(){ double v=factor(); while(ok&&(*p==L'*'||*p==L'/'||*p==L'x'||*p==L'X')){ wchar_t op=*p++; double r=factor(); if(op==L'/'){ if(r==0){ok=false;return 0;} v/=r; } else v*=r; } return v; }
    double factor(){ while(*p==L' ')p++; if(*p==L'('){p++; double v=expr(); if(*p==L')')p++; else ok=false; return v;}
        if(*p==L'-'){p++; return -factor();}
        wchar_t* end=NULL; double v=wcstod(p,&end); if(end==p){ok=false;return 0;} p=end; return v; }
};
static std::wstring DocsDir(){
    wchar_t path[MAX_PATH]={0};
    SHGetFolderPathW(NULL,CSIDL_PERSONAL,NULL,0,path);
    std::wstring d=std::wstring(path)+L"\\XiaobaiFiles";
    CreateDirectoryW(d.c_str(),NULL);
    return d;
}
static bool LocalHandle(const std::wstring& q,std::wstring& reply){
    if(Contains(q,L"几点")||Contains(q,L"时间")||Contains(q,L"日期")||Contains(q,L"几号")||Contains(q,L"星期")){
        SYSTEMTIME st; GetLocalTime(&st);
        const wchar_t* wk[]={L"日",L"一",L"二",L"三",L"四",L"五",L"六"};
        wchar_t buf[256];
        swprintf(buf,256,L"现在是 %d年%d月%d日 星期%s %02d:%02d。",st.wYear,st.wMonth,st.wDay,wk[st.wDayOfWeek],st.wHour,st.wMinute);
        reply=buf; return true;
    }
    if(Contains(q,L"生成文件")||Contains(q,L"写个文件")||Contains(q,L"做个文件")||Contains(q,L"导出")){
        bool md=Contains(q,L"md")||Contains(q,L"Markdown")||Contains(q,L"markdown");
        SYSTEMTIME st; GetLocalTime(&st);
        wchar_t name[128];
        swprintf(name,128,L"小白文件-%04d%02d%02d-%02d%02d%02d.%s",st.wYear,st.wMonth,st.wDay,st.wHour,st.wMinute,st.wSecond,md?L"md":L"txt");
        std::wstring path=DocsDir()+L"\\"+name;
        std::wstring content=(md?L"# 小白生成的文件\r\n\r\n":L"小白生成的文件\r\n\r\n")+q+L"\r\n";
        HANDLE h=CreateFileW(path.c_str(),GENERIC_WRITE,0,NULL,CREATE_ALWAYS,FILE_ATTRIBUTE_NORMAL,NULL);
        if(h!=INVALID_HANDLE_VALUE){
            std::string u8=ToUtf8(content); DWORD wr=0;
            WriteFile(h,u8.c_str(),(DWORD)u8.size(),&wr,NULL); CloseHandle(h);
            g_lastFile=path; EnableWindow(g_openBtn,TRUE);
            reply=std::wstring(L"文件做好了：")+name+L"（在「文档\\XiaobaiFiles」里，点下面的「打开文件」就能看）";
        } else reply=L"文件没写成，检查一下文档目录能不能写。";
        return true;
    }
    // 计算：提取算式
    std::wstring expr;
    for(size_t i=0;i<q.size();i++){ wchar_t c=q[i];
        if((c>=L'0'&&c<=L'9')||c==L'+'||c==L'-'||c==L'*'||c==L'/'||c==L'.'||c==L'('||c==L')'||c==L'x'||c==L'X') expr+=c;
        else if(!expr.empty()&&c==L' ') expr+=c;
    }
    if(expr.size()>=3&&(expr.find(L'+')!=std::wstring::npos||expr.find(L'-')!=std::wstring::npos||expr.find(L'*')!=std::wstring::npos||expr.find(L'/')!=std::wstring::npos)){
        Calc c{expr.c_str(),true}; double v=c.expr();
        if(c.ok){ wchar_t buf[256]; swprintf(buf,256,L"%s = %g",expr.c_str(),v); reply=buf; return true; }
    }
    if(Contains(q,L"你能干什么")||Contains(q,L"你会什么")||Contains(q,L"自检")){
        reply=L"我能聊天（配硅基流动 Key 后联网）、报时间日期、算数、生成 txt/md 文件到文档目录。点右上角「设置」填 Key 就能联网对话。";
        return true;
    }
    return false;
}
// ---------- 发图（v0.7.42 对齐安卓：自动切视觉模型，不改用户保存的模型） ----------
static std::string Base64Encode(const unsigned char* data,size_t len){
    static const char* T="ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    std::string o;
    for(size_t i=0;i<len;i+=3){
        unsigned v=data[i]<<16;
        if(i+1<len)v|=data[i+1]<<8;
        if(i+2<len)v|=data[i+2];
        o+=T[(v>>18)&63]; o+=T[(v>>12)&63];
        o+=(i+1<len)?T[(v>>6)&63]:'=';
        o+=(i+2<len)?T[v&63]:'=';
    }
    return o;
}
static bool PickImage(){
    wchar_t file[MAX_PATH]={0};
    OPENFILENAMEW ofn={0};
    ofn.lStructSize=sizeof(ofn); ofn.hwndOwner=g_hwnd;
    ofn.lpstrFilter=L"图片\0*.png;*.jpg;*.jpeg;*.webp;*.gif;*.bmp\0所有文件\0*.*\0";
    ofn.lpstrFile=file; ofn.nMaxFile=MAX_PATH;
    ofn.Flags=OFN_FILEMUSTEXIST|OFN_PATHMUSTEXIST;
    if(!GetOpenFileNameW(&ofn)) return false;
    HANDLE h=CreateFileW(file,GENERIC_READ,FILE_SHARE_READ,NULL,OPEN_EXISTING,FILE_ATTRIBUTE_NORMAL,NULL);
    if(h==INVALID_HANDLE_VALUE){ AppendChat(L"小白",L"这张图我没打开，换一张试试。"); return false; }
    DWORD size=GetFileSize(h,NULL);
    if(size==INVALID_FILE_SIZE||size>8*1024*1024){ CloseHandle(h); AppendChat(L"小白",L"这张图太大了，换一张小一点的发我。"); return false; }
    std::vector<unsigned char> buf(size); DWORD read=0;
    BOOL ok=ReadFile(h,buf.data(),size,&read,NULL); CloseHandle(h);
    if(!ok||read!=size){ AppendChat(L"小白",L"这张图没读全，重新选一次吧。"); return false; }
    g_pendingImageB64=Base64Encode(buf.data(),buf.size());
    const wchar_t* base=wcsrchr(file,L'\\');
    g_pendingImageName=base?base+1:file;
    // 只显示缩略信息（文件名），不加「已添加」类注解
    SetWindowTextW(g_status,(L"待发送图片："+g_pendingImageName).c_str());
    return true;
}
// ---------- 云端对话 (WinHTTP) ----------
static std::string JsonEscape(const std::string& s){
    std::string o;
    for(char c:s){ if(c=='"')o+="\\\""; else if(c=='\\')o+="\\\\"; else if(c=='\n')o+="\\n"; else if(c=='\r')o+="\\r"; else if(c=='\t')o+="\\t"; else o+=c; }
    return o;
}
static std::wstring JsonContent(const std::string& json){
    size_t p=json.find("\"content\"");
    if(p==std::string::npos) return L"";
    p=json.find('"',json.find(':',p)+1);
    if(p==std::string::npos) return L"";
    std::string out;
    for(size_t i=p+1;i<json.size();i++){
        char c=json[i];
        if(c=='\\'&&i+1<json.size()){
            char n=json[++i];
            if(n=='n')out+='\n'; else if(n=='t')out+='\t'; else if(n=='r')out+='\r';
            else if(n=='u'&&i+4<json.size()){
                unsigned code=strtoul(json.substr(i+1,4).c_str(),NULL,16); i+=4;
                wchar_t wc=(wchar_t)code; out+=ToUtf8(std::wstring(1,wc));
            } else out+=n;
        } else if(c=='"') break;
        else out+=c;
    }
    return FromUtf8(out);
}
struct AskParam{ std::wstring q; std::string imageB64; };
static DWORD WINAPI AskThread(LPVOID lp){
    AskParam* ap=(AskParam*)lp;
    std::wstring reply;
    bool hasImage=!ap->imageB64.empty();
    // 发图当次切视觉模型，不改用户保存的模型选择
    std::wstring useModel=hasImage?L"PaddlePaddle/PaddleOCR-VL-1.5":g_model;
    std::string sys="你是小白，用户的个人 AI 助手，也是能聊天的朋友。用中文像朋友说话一样自然回复，简洁不端着；不要批注式回应，不要说教，不要把错误码、JSON 或技术细节写给用户；出错就用大白话说清卡在哪、给一个能立刻照做的下一步。";
    std::string body;
    if(hasImage){
        body="{\"model\":\""+JsonEscape(ToUtf8(useModel))+"\",\"messages\":[{\"role\":\"system\",\"content\":\""+JsonEscape(sys)+"\"},{\"role\":\"user\",\"content\":[{\"type\":\"image_url\",\"image_url\":{\"url\":\"data:image/jpeg;base64,"+ap->imageB64+"\"}},{\"type\":\"text\",\"text\":\""+JsonEscape(ToUtf8(ap->q))+"\"}]}]}";
    }else{
        body="{\"model\":\""+JsonEscape(ToUtf8(useModel))+"\",\"messages\":[{\"role\":\"system\",\"content\":\""+JsonEscape(sys)+"\"},{\"role\":\"user\",\"content\":\""+JsonEscape(ToUtf8(ap->q))+"\"}]}";
    }
    HINTERNET ses=WinHttpOpen((std::wstring(L"Xiaobai/")+kVersion).c_str(),WINHTTP_ACCESS_TYPE_DEFAULT_PROXY,WINHTTP_NO_PROXY_NAME,WINHTTP_NO_PROXY_BYPASS,0);
    HINTERNET con=ses?WinHttpConnect(ses,L"api.siliconflow.cn",INTERNET_DEFAULT_HTTPS_PORT,0):NULL;
    HINTERNET req=con?WinHttpOpenRequest(con,L"POST",L"/v1/chat/completions",NULL,WINHTTP_NO_REFERER,WINHTTP_DEFAULT_ACCEPT_TYPES,WINHTTP_FLAG_SECURE):NULL;
    if(req){
        std::wstring hdr=L"Content-Type: application/json\r\nAuthorization: Bearer "+g_apiKey;
        if(WinHttpSendRequest(req,hdr.c_str(),(DWORD)hdr.size(),(LPVOID)body.c_str(),(DWORD)body.size(),(DWORD)body.size(),0)
           &&WinHttpReceiveResponse(req,NULL)){
            std::string resp; DWORD avail=0;
            while(WinHttpQueryDataAvailable(req,&avail)&&avail>0){
                std::string chunk(avail,0); DWORD read=0;
                if(!WinHttpReadData(req,&chunk[0],avail,&read)||read==0) break;
                resp.append(chunk.c_str(),read);
            }
            DWORD statusCode=0, scSize=sizeof(statusCode);
            WinHttpQueryHeaders(req,WINHTTP_QUERY_STATUS_CODE|WINHTTP_QUERY_FLAG_NUMBER,
                                WINHTTP_HEADER_NAME_BY_INDEX,&statusCode,&scSize,WINHTTP_NO_HEADER_INDEX);
            reply=JsonContent(resp);
            if(reply.empty()){
                if(statusCode==401||statusCode==403) reply=L"Key 好像不对，去设置里重新粘一遍 Key 再试。";
                else if(statusCode==404) reply=L"这个模型找不到，去设置里换一个模型试试。";
                else if(statusCode==429) reply=L"问得太快被限流了，稍等一会儿再发。";
                else if(statusCode>=500) reply=L"服务器那边出问题了，不是你的问题，过一会儿再发一次。";
                else if(hasImage) reply=L"这张图我这次没看成，可能是图片格式或模型的问题，换一张图或稍后再发。";
                else reply=L"模型没回话，稍等一下再发一次，还不行去设置里检查 Key。";
            }
        } else reply=L"连不上硅基流动，检查一下网络，或者稍后再试。本机功能（时间、计算、生成文件）不受影响。";
    } else reply=L"连不上硅基流动，检查一下网络。本机功能不受影响。";
    if(req)WinHttpCloseHandle(req); if(con)WinHttpCloseHandle(con); if(ses)WinHttpCloseHandle(ses);
    delete ap;
    PostMessageW(g_hwnd,WM_APP_REPLY,0,(LPARAM)new std::wstring(reply));
    return 0;
}
// ---------- 设置对话框 ----------
// v0.7.50 设置折叠分组统一风格（与安卓一致）：白卡片+左侧图标+标题/灰说明+右箭头，
// 点分组行折叠/展开。Windows 版没有官方公告/管理员功能（安卓独有），
// 「我的账户」只放本地账户说明，不造假入口。
struct SettingsGroup{ const wchar_t* icon; const wchar_t* title; const wchar_t* desc; bool open; int bodyH; };
static SettingsGroup g_setGroups[3]={
    {L"模",L"模型配置",L"小白的大脑：硅基流动 Key / 模型",true,132},
    {L"形",L"形象",L"小胖（默认）/ 小白猫 / 小羊切换",false,52},
    {L"账",L"我的账户",L"本地版 · 数据只存在这台电脑上",false,58},
};
static const int kSetCardX=14,kSetCardW=486,kSetHeadH=56;
static HWND g_setKeyLabel=NULL,g_setKeyEdit=NULL,g_setModelLabel=NULL,g_setModelEdit=NULL,
            g_setSkinBox=NULL,g_setAcctText=NULL,g_setSaveBtn=NULL,g_setCancelBtn=NULL;
static RECT g_setHeadRect[3]={};
static HFONT g_setFont=NULL,g_setTitleFont=NULL,g_setDescFont=NULL,g_setIconFont=NULL;
static int LayoutSettings(HWND h){
    int y=14;
    for(int i=0;i<3;i++){
        bool open=g_setGroups[i].open;
        int cardH=kSetHeadH+(open?g_setGroups[i].bodyH:0);
        g_setHeadRect[i].left=kSetCardX; g_setHeadRect[i].top=y;
        g_setHeadRect[i].right=kSetCardX+kSetCardW; g_setHeadRect[i].bottom=y+kSetHeadH;
        int by=y+kSetHeadH;
        if(i==0){
            ShowWindow(g_setKeyLabel,open?SW_SHOW:SW_HIDE);
            ShowWindow(g_setKeyEdit,open?SW_SHOW:SW_HIDE);
            ShowWindow(g_setModelLabel,open?SW_SHOW:SW_HIDE);
            ShowWindow(g_setModelEdit,open?SW_SHOW:SW_HIDE);
            MoveWindow(g_setKeyLabel,kSetCardX+18,by+6,450,34,TRUE);
            MoveWindow(g_setKeyEdit,kSetCardX+18,by+40,450,26,TRUE);
            MoveWindow(g_setModelLabel,kSetCardX+18,by+72,450,20,TRUE);
            MoveWindow(g_setModelEdit,kSetCardX+18,by+94,450,26,TRUE);
        }else if(i==1){
            ShowWindow(g_setSkinBox,open?SW_SHOW:SW_HIDE);
            MoveWindow(g_setSkinBox,kSetCardX+18,by+10,450,120,TRUE);
        }else{
            ShowWindow(g_setAcctText,open?SW_SHOW:SW_HIDE);
            MoveWindow(g_setAcctText,kSetCardX+18,by+8,450,44,TRUE);
        }
        y+=cardH+14;
    }
    MoveWindow(g_setSaveBtn,kSetCardX+kSetCardW-186,y,86,32,TRUE);
    MoveWindow(g_setCancelBtn,kSetCardX+kSetCardW-86,y,86,32,TRUE);
    int clientH=y+46;
    RECT cr={0,0,kSetCardX*2+kSetCardW,clientH};
    AdjustWindowRectEx(&cr,(DWORD)GetWindowLongW(h,GWL_STYLE),FALSE,
                       (DWORD)GetWindowLongW(h,GWL_EXSTYLE));
    SetWindowPos(h,NULL,0,0,cr.right-cr.left,cr.bottom-cr.top,SWP_NOMOVE|SWP_NOZORDER);
    return clientH;
}
static void PaintSettings(HWND h,HDC dc){
    RECT r; GetClientRect(h,&r);
    HBRUSH bg=CreateSolidBrush(RGB(246,247,251));
    FillRect(dc,&r,bg); DeleteObject(bg);
    SetBkMode(dc,TRANSPARENT);
    int y=14;
    for(int i=0;i<3;i++){
        bool open=g_setGroups[i].open;
        int cardH=kSetHeadH+(open?g_setGroups[i].bodyH:0);
        HBRUSH white=CreateSolidBrush(RGB(255,255,255));
        HPEN border=CreatePen(PS_SOLID,1,RGB(230,232,240));
        HGDIOBJ oldBrush=SelectObject(dc,white);
        HGDIOBJ oldPen=SelectObject(dc,border);
        RoundRect(dc,kSetCardX,y,kSetCardX+kSetCardW,y+cardH,20,20);
        // 左侧图标块
        HBRUSH tileBrush=CreateSolidBrush(RGB(238,241,248));
        HPEN tilePen=CreatePen(PS_SOLID,1,RGB(238,241,248));
        SelectObject(dc,tileBrush); SelectObject(dc,tilePen);
        RoundRect(dc,kSetCardX+18,y+13,kSetCardX+48,y+43,10,10);
        SelectObject(dc,g_setIconFont); SetTextColor(dc,RGB(30,40,60));
        RECT ir={kSetCardX+18,y+13,kSetCardX+48,y+43};
        DrawTextW(dc,g_setGroups[i].icon,-1,&ir,DT_CENTER|DT_VCENTER|DT_SINGLELINE);
        // 标题 + 灰色说明
        SelectObject(dc,g_setTitleFont); SetTextColor(dc,RGB(34,34,34));
        RECT tr={kSetCardX+62,y+8,kSetCardX+kSetCardW-44,y+32};
        DrawTextW(dc,g_setGroups[i].title,-1,&tr,DT_LEFT|DT_VCENTER|DT_SINGLELINE);
        SelectObject(dc,g_setDescFont); SetTextColor(dc,RGB(136,136,136));
        RECT dr={kSetCardX+62,y+31,kSetCardX+kSetCardW-44,y+52};
        DrawTextW(dc,g_setGroups[i].desc,-1,&dr,DT_LEFT|DT_VCENTER|DT_SINGLELINE);
        // 右侧箭头（线条绘制，不依赖字体字形）：折叠朝右，展开朝下
        HPEN arrowPen=CreatePen(PS_SOLID,2,RGB(153,153,153));
        SelectObject(dc,arrowPen);
        int ax=kSetCardX+kSetCardW-28,ay=y+kSetHeadH/2;
        POINT pts[3];
        if(open){ pts[0]={ax-7,ay-4}; pts[1]={ax,ay+4}; pts[2]={ax+7,ay-4}; }
        else{ pts[0]={ax-4,ay-7}; pts[1]={ax+4,ay}; pts[2]={ax-4,ay+7}; }
        Polyline(dc,pts,3);
        DeleteObject(arrowPen);
        if(open){
            HPEN divPen=CreatePen(PS_SOLID,1,RGB(238,240,245));
            SelectObject(dc,divPen);
            MoveToEx(dc,kSetCardX+62,y+kSetHeadH,NULL);
            LineTo(dc,kSetCardX+kSetCardW-18,y+kSetHeadH);
            DeleteObject(divPen);
        }
        SelectObject(dc,oldBrush); SelectObject(dc,oldPen);
        DeleteObject(white); DeleteObject(border);
        DeleteObject(tileBrush); DeleteObject(tilePen);
        y+=cardH+14;
    }
    SelectObject(dc,g_setDescFont); SetTextColor(dc,RGB(136,136,136));
    std::wstring ver=L"小白 v"+std::wstring(kVersion)+L" · Windows";
    TextOutW(dc,kSetCardX,y+8,ver.c_str(),(int)ver.size());
}
static INT_PTR CALLBACK SettingsProc(HWND h,UINT msg,WPARAM wp,LPARAM lp){
    if(msg==WM_INITDIALOG){
        SetWindowTextW(h,L"设置");
        g_setFont=CreateFontW(-15,0,0,0,FW_NORMAL,FALSE,FALSE,FALSE,DEFAULT_CHARSET,0,0,CLEARTYPE_QUALITY,0,L"Microsoft YaHei");
        g_setTitleFont=CreateFontW(-17,0,0,0,FW_NORMAL,FALSE,FALSE,FALSE,DEFAULT_CHARSET,0,0,CLEARTYPE_QUALITY,0,L"Microsoft YaHei");
        g_setDescFont=CreateFontW(-13,0,0,0,FW_NORMAL,FALSE,FALSE,FALSE,DEFAULT_CHARSET,0,0,CLEARTYPE_QUALITY,0,L"Microsoft YaHei");
        g_setIconFont=CreateFontW(-16,0,0,0,FW_BOLD,FALSE,FALSE,FALSE,DEFAULT_CHARSET,0,0,CLEARTYPE_QUALITY,0,L"Microsoft YaHei");
        g_setKeyLabel=CreateWindowW(L"STATIC",L"硅基流动 API Key（免费注册 cloud.siliconflow.cn 获取，pk-/sk- 都行，只存本机）：",WS_CHILD|WS_VISIBLE,0,0,0,0,h,NULL,g_inst,NULL);
        g_setKeyEdit=CreateWindowExW(WS_EX_CLIENTEDGE,L"EDIT",g_apiKey.c_str(),WS_CHILD|WS_VISIBLE|ES_AUTOHSCROLL|ES_PASSWORD,0,0,0,0,h,NULL,g_inst,NULL);
        g_setModelLabel=CreateWindowW(L"STATIC",L"模型（默认免费模型，一般不用改）：",WS_CHILD|WS_VISIBLE,0,0,0,0,h,NULL,g_inst,NULL);
        g_setModelEdit=CreateWindowExW(WS_EX_CLIENTEDGE,L"EDIT",g_model.c_str(),WS_CHILD|WS_VISIBLE|ES_AUTOHSCROLL,0,0,0,0,h,NULL,g_inst,NULL);
        g_setSkinBox=CreateWindowW(L"COMBOBOX",L"",WS_CHILD|WS_VISIBLE|CBS_DROPDOWNLIST|WS_VSCROLL,0,0,0,0,h,(HMENU)IDC_SKIN,g_inst,NULL);
        SendMessageW(g_setSkinBox,CB_ADDSTRING,0,(LPARAM)L"小胖（默认）");
        SendMessageW(g_setSkinBox,CB_ADDSTRING,0,(LPARAM)L"小白猫");
        SendMessageW(g_setSkinBox,CB_ADDSTRING,0,(LPARAM)L"小羊");
        SendMessageW(g_setSkinBox,CB_SETCURSEL,g_skin==L"xiaocat"?1:(g_skin==L"xiaosheep"?2:0),0);
        g_setAcctText=CreateWindowW(L"STATIC",L"小白本地版 · 数据只存在这台电脑上，没有云端账户。Key 只存本机，不上传。",WS_CHILD|WS_VISIBLE,0,0,0,0,h,NULL,g_inst,NULL);
        g_setSaveBtn=CreateWindowW(L"BUTTON",L"保存",WS_CHILD|WS_VISIBLE|BS_DEFPUSHBUTTON,0,0,0,0,h,(HMENU)IDOK,g_inst,NULL);
        g_setCancelBtn=CreateWindowW(L"BUTTON",L"取消",WS_CHILD|WS_VISIBLE,0,0,0,0,h,(HMENU)IDCANCEL,g_inst,NULL);
        HWND kids[]={g_setKeyLabel,g_setKeyEdit,g_setModelLabel,g_setModelEdit,
                     g_setSkinBox,g_setAcctText,g_setSaveBtn,g_setCancelBtn};
        for(HWND k:kids) SendMessageW(k,WM_SETFONT,(WPARAM)g_setFont,TRUE);
        LayoutSettings(h);
        return TRUE;
    }
    if(msg==WM_ERASEBKGND) return TRUE;
    if(msg==WM_PAINT){
        PAINTSTRUCT ps; HDC dc=BeginPaint(h,&ps);
        PaintSettings(h,dc);
        EndPaint(h,&ps);
        return TRUE;
    }
    if(msg==WM_CTLCOLORSTATIC){
        SetBkMode((HDC)wp,TRANSPARENT);
        SetTextColor((HDC)wp,RGB(85,85,85));
        return (INT_PTR)GetStockObject(WHITE_BRUSH);
    }
    if(msg==WM_LBUTTONDOWN){
        POINT pt={(short)LOWORD(lp),(short)HIWORD(lp)};
        for(int i=0;i<3;i++){
            if(PtInRect(&g_setHeadRect[i],pt)){
                g_setGroups[i].open=!g_setGroups[i].open;
                LayoutSettings(h);
                InvalidateRect(h,NULL,TRUE);
                return TRUE;
            }
        }
        return FALSE;
    }
    if(msg==WM_SETCURSOR){
        POINT pt; GetCursorPos(&pt); ScreenToClient(h,&pt);
        for(int i=0;i<3;i++){
            if(PtInRect(&g_setHeadRect[i],pt)){
                SetCursor(LoadCursorW(NULL,MAKEINTRESOURCEW(32649)));
                return TRUE;
            }
        }
        return FALSE;
    }
    if(msg==WM_COMMAND){
        if(LOWORD(wp)==IDOK){
            wchar_t buf[1024]={0};
            // 更新/保存不破坏已配置模型：留空 = 不改动，绝不冲掉已保存的 Key/模型
            GetWindowTextW(g_setKeyEdit,buf,1024);
            if(buf[0]) g_apiKey=buf;
            GetWindowTextW(g_setModelEdit,buf,1024);
            if(buf[0]) g_model=buf;
            {LRESULT _sel=SendMessageW(g_setSkinBox,CB_GETCURSEL,0,0); g_skin=_sel==1?L"xiaocat":(_sel==2?L"xiaosheep":L"xiaopang");}
            SaveConfig();
            if(g_hwnd) InvalidateRect(g_hwnd,NULL,TRUE);
            EndDialog(h,IDOK); return TRUE;
        }
        if(LOWORD(wp)==IDCANCEL){ EndDialog(h,IDCANCEL); return TRUE; }
    }
    if(msg==WM_DESTROY){
        if(g_setFont) DeleteObject(g_setFont);
        if(g_setTitleFont) DeleteObject(g_setTitleFont);
        if(g_setDescFont) DeleteObject(g_setDescFont);
        if(g_setIconFont) DeleteObject(g_setIconFont);
        g_setFont=g_setTitleFont=g_setDescFont=g_setIconFont=NULL;
        return TRUE;
    }
    return FALSE;
}
static void OpenSettings(){
    static const DLGTEMPLATE tmpl={DS_SETFONT|WS_POPUP|WS_CAPTION|WS_SYSMENU,0,0,0,0,350,240};
    DialogBoxIndirectParamW(g_inst,&tmpl,g_hwnd,SettingsProc,0);
    SetWorking(false);
}
// ---------- 主窗口 ----------
static void Layout(HWND h){
    RECT r; GetClientRect(h,&r);
    int W=r.right,H=r.bottom;
    MoveWindow(g_chat,10,110,W-20,H-210,TRUE);
    MoveWindow(g_prog,10,H-92,W-20,14,TRUE);
    MoveWindow(g_status,10,H-74,W-20,20,TRUE);
    MoveWindow(g_input,10,H-48,W-310,38,TRUE);
    MoveWindow(g_imgBtn,W-290,H-48,80,38,TRUE);
    MoveWindow(g_openBtn,W-200,H-48,90,38,TRUE);
    MoveWindow(GetDlgItem(h,IDC_SEND),W-100,H-48,90,38,TRUE);
    InvalidateRect(h,NULL,TRUE);
}
static void Send(){
    if(g_working) return;
    wchar_t buf[4096]={0};
    GetWindowTextW(g_input,buf,4096);
    std::wstring q=buf;
    bool hasImage=!g_pendingImageB64.empty();
    if(q.empty()&&!hasImage) return;
    if(q.empty()) q=L"看看这张图，里面是什么？";
    SetWindowTextW(g_input,L"");
    AppendChat(L"你",hasImage?(L"[图片 "+g_pendingImageName+L"] "+q):q);
    std::wstring reply;
    if(!hasImage&&LocalHandle(q,reply)){ AppendChat(L"小白",reply); return; }
    if(g_apiKey.empty()){
        g_pendingImageB64.clear(); g_pendingImageName.clear();
        AppendChat(L"小白",hasImage
            ? L"图我收到了，但还没配模型 Key，我现在看不了图。点右上角「设置」填硅基流动的免费 Key，再发一次我就看得见了。"
            : L"还没配模型 Key，我先用本机能力陪你。点右上角「设置」填硅基流动的免费 Key，就能联网聊天了。也可以让我报时间、算数、生成文件。");
        return;
    }
    SetWorking(true);
    AskParam* ap=new AskParam{q,g_pendingImageB64};
    g_pendingImageB64.clear(); g_pendingImageName.clear();
    HANDLE th=CreateThread(NULL,0,AskThread,ap,0,NULL);
    if(th) CloseHandle(th);
}
static LRESULT CALLBACK WndProc(HWND h,UINT msg,WPARAM wp,LPARAM lp){
    switch(msg){
    case WM_CREATE:{
        g_hwnd=h;
        HFONT font=CreateFontW(-16,0,0,0,FW_NORMAL,FALSE,FALSE,FALSE,DEFAULT_CHARSET,0,0,CLEARTYPE_QUALITY,0,L"Microsoft YaHei");
        CreateWindowW(L"BUTTON",L"设置",WS_CHILD|WS_VISIBLE,0,0,0,0,h,(HMENU)IDC_SETTINGS,g_inst,NULL);
        g_chat=CreateWindowExW(WS_EX_CLIENTEDGE,L"EDIT",L"",WS_CHILD|WS_VISIBLE|WS_VSCROLL|ES_MULTILINE|ES_READONLY|ES_AUTOVSCROLL,0,0,0,0,h,(HMENU)IDC_CHAT,g_inst,NULL);
        g_prog=CreateWindowW(PROGRESS_CLASSW,NULL,WS_CHILD|PBS_MARQUEE,0,0,0,0,h,(HMENU)IDC_PROGRESS,g_inst,NULL);
        g_status=CreateWindowW(L"STATIC",L"",WS_CHILD|WS_VISIBLE,0,0,0,0,h,(HMENU)IDC_STATUS,g_inst,NULL);
        g_input=CreateWindowExW(WS_EX_CLIENTEDGE,L"EDIT",L"",WS_CHILD|WS_VISIBLE|ES_AUTOHSCROLL,0,0,0,0,h,(HMENU)IDC_INPUT,g_inst,NULL);
        g_openBtn=CreateWindowW(L"BUTTON",L"打开文件",WS_CHILD|WS_VISIBLE|WS_DISABLED,0,0,0,0,h,(HMENU)IDC_OPENFILE,g_inst,NULL);
        g_imgBtn=CreateWindowW(L"BUTTON",L"发图片",WS_CHILD|WS_VISIBLE,0,0,0,0,h,(HMENU)IDC_IMAGE,g_inst,NULL);
        CreateWindowW(L"BUTTON",L"发送",WS_CHILD|WS_VISIBLE|BS_DEFPUSHBUTTON,0,0,0,0,h,(HMENU)IDC_SEND,g_inst,NULL);
        HWND kids[]={g_chat,g_status,g_input,g_openBtn,g_imgBtn,GetDlgItem(h,IDC_SEND),GetDlgItem(h,IDC_SETTINGS)};
        for(HWND k:kids) SendMessageW(k,WM_SETFONT,(WPARAM)font,TRUE);
        LoadConfig(); SetWorking(false);
        AppendChat(L"小白",L"你好呀，我是小白。配好硅基流动 Key 就能联网聊天，没配也能报时间、算数、生成文件。");
        return 0;
    }
    case WM_SIZE:{
        RECT r; GetClientRect(h,&r);
        MoveWindow(GetDlgItem(h,IDC_SETTINGS),r.right-100,18,90,36,TRUE);
        Layout(h);
        return 0;
    }
    case WM_PAINT:{
        PAINTSTRUCT ps; HDC dc=BeginPaint(h,&ps);
        RECT r; GetClientRect(h,&r);
        HBRUSH br=CreateSolidBrush(RGB(245,247,250));
        RECT head={0,0,r.right,100}; FillRect(dc,&head,br); DeleteObject(br);
        Image* skinImg=(g_skin==L"xiaocat"&&g_cat)?g_cat:((g_skin==L"xiaosheep"&&g_sheep)?g_sheep:g_pang);
        if(skinImg){ Graphics g(dc); g.SetInterpolationMode(InterpolationModeHighQualityBicubic);
            g.DrawImage(skinImg,18,8,84,84); }
        SetBkMode(dc,TRANSPARENT);
        HFONT big=CreateFontW(-26,0,0,0,FW_BOLD,FALSE,FALSE,FALSE,DEFAULT_CHARSET,0,0,CLEARTYPE_QUALITY,0,L"Microsoft YaHei");
        HFONT small=CreateFontW(-15,0,0,0,FW_NORMAL,FALSE,FALSE,FALSE,DEFAULT_CHARSET,0,0,CLEARTYPE_QUALITY,0,L"Microsoft YaHei");
        SelectObject(dc,big); SetTextColor(dc,RGB(30,40,60));
        TextOutW(dc,118,22,L"小白",2);
        SelectObject(dc,small); SetTextColor(dc,RGB(110,120,135));
        std::wstring sub=L"免费 AI 助手 · v"+std::wstring(kVersion)+L" · Win7 / Win11";
        TextOutW(dc,118,58,sub.c_str(),(int)sub.size());
        DeleteObject(big); DeleteObject(small);
        EndPaint(h,&ps);
        return 0;
    }
    case WM_TIMER:{
        g_dots=(g_dots+1)%4;
        std::wstring s=L"工作中";
        for(int i=0;i<g_dots;i++) s+=L"·";
        SetWindowTextW(g_status,s.c_str());
        return 0;
    }
    case WM_APP_REPLY:{
        std::wstring* reply=(std::wstring*)lp;
        SetWorking(false);
        AppendChat(L"小白",*reply);
        delete reply;
        return 0;
    }
    case WM_COMMAND:{
        int id=LOWORD(wp);
        if(id==IDC_SEND) Send();
        else if(id==IDC_SETTINGS) OpenSettings();
        else if(id==IDC_IMAGE) PickImage();
        else if(id==IDC_OPENFILE&&!g_lastFile.empty())
            ShellExecuteW(h,L"open",g_lastFile.c_str(),NULL,NULL,SW_SHOWNORMAL);
        return 0;
    }
    case WM_KEYDOWN:
        if(wp==VK_RETURN&&GetFocus()==g_input){ Send(); return 0; }
        break;
    case WM_DESTROY:
        PostQuitMessage(0);
        return 0;
    }
    return DefWindowProcW(h,msg,wp,lp);
}
int WINAPI wWinMain(HINSTANCE inst,HINSTANCE,LPWSTR,int show){
    g_inst=inst;
    INITCOMMONCONTROLSEX icc={sizeof(icc),ICC_PROGRESS_CLASS};
    InitCommonControlsEx(&icc);
    GdiplusStartupInput gsi; GdiplusStartup(&g_gdiplus,&gsi,NULL);
    // 从资源加载双形象：201=小胖（默认） 202=小白猫（可切换）
    struct LoadImg{ static Image* go(HINSTANCE inst,int id){
        HRSRC res=FindResourceW(inst,MAKEINTRESOURCEW(id),L"PNG");
        if(!res) return NULL;
        HGLOBAL mem=LoadResource(inst,res);
        DWORD size=SizeofResource(inst,res);
        void* data=LockResource(mem);
        HGLOBAL buf=GlobalAlloc(GMEM_MOVEABLE,size);
        void* p=GlobalLock(buf); memcpy(p,data,size); GlobalUnlock(buf);
        IStream* stream=NULL;
        if(CreateStreamOnHGlobal(buf,TRUE,&stream)==S_OK&&stream)
            return Image::FromStream(stream);
        return NULL;
    }};
    g_pang=LoadImg::go(inst,201);
    g_cat=LoadImg::go(inst,202);
    g_sheep=LoadImg::go(inst,203);
    // 匿名报到：首次启动后台自动一次，无开关无按钮
    { HANDLE th=CreateThread(NULL,0,ReportThread,NULL,0,NULL); if(th) CloseHandle(th); }
    WNDCLASSW wc={0};
    wc.lpfnWndProc=WndProc; wc.hInstance=inst;
    wc.hIcon=LoadIconW(inst,MAKEINTRESOURCEW(101));
    wc.hCursor=LoadCursorW(NULL,MAKEINTRESOURCEW(32512));
    wc.hbrBackground=(HBRUSH)(COLOR_WINDOW+1);
    wc.lpszClassName=L"XiaobaiWindow";
    RegisterClassW(&wc);
    HWND h=CreateWindowExW(0,L"XiaobaiWindow",L"小白",WS_OVERLAPPEDWINDOW,CW_USEDEFAULT,CW_USEDEFAULT,760,620,NULL,NULL,inst,NULL);
    ShowWindow(h,show); UpdateWindow(h);
    MSG m;
    while(GetMessageW(&m,NULL,0,0)>0){
        if(m.message==WM_KEYDOWN&&m.wParam==VK_RETURN&&m.hwnd==g_input){ Send(); continue; }
        TranslateMessage(&m); DispatchMessageW(&m);
    }
    if(g_cat) delete g_cat;
    if(g_sheep) delete g_sheep;
    if(g_pang) delete g_pang;
    GdiplusShutdown(g_gdiplus);
    return 0;
}
