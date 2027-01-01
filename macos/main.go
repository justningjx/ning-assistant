// 小白 macOS 版 —— Go 标准库单文件程序，本地 Web 界面。
// 启动后监听 127.0.0.1 随机端口并自动打开浏览器聊天页。
// Key 只存本机 ~/Library/Application Support/Xiaobai/config.json，程序内无 Key。
package main

import (
	"bytes"
	"crypto/rand"
	"crypto/sha256"
	_ "embed"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"math"
	"net"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strconv"
	"strings"
	"sync"
	"time"
	"unicode"
)

const version = "0.7.50"
const defaultModel = "Qwen/Qwen2.5-7B-Instruct"

//go:embed assets/xiaopang-ui.png
var xiaopangPNG []byte

//go:embed assets/xiaocat-ui.png
var catPNG []byte

//go:embed assets/xiaosheep-ui.png
var sheepPNG []byte

type Config struct {
	APIKey        string `json:"api_key"`
	Model         string `json:"model"`
	AnonID        string `json:"anon_id"`                  // 本机随机匿名机器标识，只存本机
	StatsReported bool   `json:"stats_reported"`           // 匿名报到成功后置真，同一机器只报到一次
	LastHeartbeat string `json:"last_heartbeat,omitempty"` // 旧版字段：非空视为已报到，避免重复
	Skin          string `json:"skin"`                     // xiaopang（默认）/ xiaocat
}

var (
	cfgMu    sync.Mutex
	cfg      Config
	lastFile string
	token    string
)

func homeDir() string {
	h, _ := os.UserHomeDir()
	return h
}
func configDir() string {
	if runtime.GOOS == "darwin" {
		return filepath.Join(homeDir(), "Library", "Application Support", "Xiaobai")
	}
	return filepath.Join(homeDir(), ".config", "xiaobai") // 仅开发测试
}
func configPath() string { return filepath.Join(configDir(), "config.json") }
func filesDir() string {
	d := filepath.Join(homeDir(), "Documents", "XiaobaiFiles")
	_ = os.MkdirAll(d, 0o755)
	return d
}
func randomHex(n int) string {
	b := make([]byte, n)
	_, _ = rand.Read(b)
	return hex.EncodeToString(b)
}
func loadConfig() {
	cfg = Config{Model: defaultModel}
	data, err := os.ReadFile(configPath())
	if err == nil {
		_ = json.Unmarshal(data, &cfg)
	}
	if cfg.Model == "" {
		cfg.Model = defaultModel
	}
	if cfg.Skin != "xiaocat" {
		cfg.Skin = "xiaopang"
	}
	if cfg.AnonID == "" {
		cfg.AnonID = randomHex(16)
		saveConfig()
	}
}
func saveConfig() {
	_ = os.MkdirAll(configDir(), 0o700)
	data, _ := json.MarshalIndent(cfg, "", "  ")
	_ = os.WriteFile(configPath(), data, 0o600)
}

// ---------- 本机能力（没 Key 也能用，对齐 Windows 版） ----------
func containsAny(s string, keys ...string) bool {
	for _, k := range keys {
		if strings.Contains(s, k) {
			return true
		}
	}
	return false
}

type calc struct {
	s  string
	i  int
	ok bool
}

func (c *calc) skip() {
	for c.i < len(c.s) && c.s[c.i] == ' ' {
		c.i++
	}
}
func (c *calc) expr() float64 {
	v := c.term()
	for c.ok {
		c.skip()
		if c.i < len(c.s) && (c.s[c.i] == '+' || c.s[c.i] == '-') {
			op := c.s[c.i]
			c.i++
			r := c.term()
			if op == '+' {
				v += r
			} else {
				v -= r
			}
		} else {
			break
		}
	}
	return v
}
func (c *calc) term() float64 {
	v := c.factor()
	for c.ok {
		c.skip()
		if c.i < len(c.s) && (c.s[c.i] == '*' || c.s[c.i] == '/') {
			op := c.s[c.i]
			c.i++
			r := c.factor()
			if op == '/' {
				if r == 0 {
					c.ok = false
					return 0
				}
				v /= r
			} else {
				v *= r
			}
		} else {
			break
		}
	}
	return v
}
func (c *calc) factor() float64 {
	c.skip()
	if c.i >= len(c.s) {
		c.ok = false
		return 0
	}
	if c.s[c.i] == '(' {
		c.i++
		v := c.expr()
		c.skip()
		if c.i < len(c.s) && c.s[c.i] == ')' {
			c.i++
		} else {
			c.ok = false
		}
		return v
	}
	if c.s[c.i] == '-' {
		c.i++
		return -c.factor()
	}
	start := c.i
	for c.i < len(c.s) && (unicode.IsDigit(rune(c.s[c.i])) || c.s[c.i] == '.') {
		c.i++
	}
	if start == c.i {
		c.ok = false
		return 0
	}
	v, err := strconv.ParseFloat(c.s[start:c.i], 64)
	if err != nil {
		c.ok = false
	}
	return v
}

func localHandle(q string) (reply string, file string, handled bool) {
	now := time.Now()
	if containsAny(q, "几点", "时间", "日期", "几号", "星期", "今天") &&
		!containsAny(q, "生成文件", "写个文件", "做个文件") {
		wk := []string{"日", "一", "二", "三", "四", "五", "六"}
		return fmt.Sprintf("现在是 %d年%d月%d日 星期%s %02d:%02d。",
			now.Year(), int(now.Month()), now.Day(), wk[int(now.Weekday())], now.Hour(), now.Minute()), "", true
	}
	if containsAny(q, "生成文件", "写个文件", "做个文件", "导出文件", "生成一个文件", "写一个文件") {
		md := containsAny(strings.ToLower(q), "md", "markdown")
		ext := "txt"
		if md {
			ext = "md"
		}
		name := fmt.Sprintf("小白文件-%s.%s", now.Format("20060102-150405"), ext)
		path := filepath.Join(filesDir(), name)
		content := "小白生成的文件\n\n" + q + "\n"
		if md {
			content = "# 小白生成的文件\n\n" + q + "\n"
		}
		if err := os.WriteFile(path, []byte(content), 0o644); err != nil {
			return "文件没写成，检查一下「文稿」目录能不能写。", "", true
		}
		cfgMu.Lock()
		lastFile = path
		cfgMu.Unlock()
		return "文件做好了：" + name + "（在「文稿/XiaobaiFiles」里，点下面的「打开文件」就能看）", name, true
	}
	// 计算：提取算式（×÷ 转 */）
	norm := strings.NewReplacer("×", "*", "÷", "/", "（", "(", "）", ")", "＝", "=").Replace(q)
	var expr strings.Builder
	for _, r := range norm {
		if unicode.IsDigit(r) || strings.ContainsRune("+-*/.() ", r) {
			expr.WriteRune(r)
		}
	}
	e := strings.TrimSpace(expr.String())
	if len(e) >= 3 && containsAny(e, "+", "-", "*", "/") {
		c := &calc{s: e, ok: true}
		v := c.expr()
		c.skip()
		if c.ok && c.i >= len(c.s) && !math.IsNaN(v) && !math.IsInf(v, 0) {
			return fmt.Sprintf("%s = %g", e, v), "", true
		}
	}
	if containsAny(q, "你能干什么", "你会什么", "自检", "你有什么功能") {
		cfgMu.Lock()
		hasKey := cfg.APIKey != ""
		cfgMu.Unlock()
		state := "还没配 Key，当前是本机模式"
		if hasKey {
			state = "已配硅基流动 Key，可以联网对话"
		}
		return "自检通过（macOS 版 v" + version + "，本机服务正常）。" + state +
			"。我能聊天（配硅基流动 Key 后联网）、报时间日期、算数、生成 txt/md 文件到「文稿/XiaobaiFiles」。点右上角「设置」填 Key 就能联网对话。", "", true
	}
	return "", "", false
}

// ---------- 云端对话（硅基流动） ----------
const systemPrompt = "你是小白，用户的个人 AI 助手，也是能聊天的朋友。用中文像朋友说话一样自然回复，简洁不端着；不要批注式回应，不要说教，不要把错误码、JSON 或技术细节写给用户；出错就用大白话说清卡在哪、给一个能立刻照做的下一步。"

// cloudChat：发图时当次自动切视觉模型，不改用户保存的模型选择。
func cloudChat(q, imageB64, imageMime string) string {
	cfgMu.Lock()
	key, model := cfg.APIKey, cfg.Model
	cfgMu.Unlock()
	hasImage := imageB64 != ""
	useModel := model
	var userContent any = q
	if hasImage {
		useModel = "PaddlePaddle/PaddleOCR-VL-1.5"
		if imageMime == "" {
			imageMime = "image/jpeg"
		}
		userContent = []map[string]any{
			{"type": "image_url", "image_url": map[string]string{"url": "data:" + imageMime + ";base64," + imageB64}},
			{"type": "text", "text": q},
		}
	}
	body, _ := json.Marshal(map[string]any{
		"model": useModel,
		"messages": []map[string]any{
			{"role": "system", "content": systemPrompt},
			{"role": "user", "content": userContent},
		},
	})
	req, err := http.NewRequest("POST", "https://api.siliconflow.cn/v1/chat/completions", bytes.NewReader(body))
	if err != nil {
		return "连不上硅基流动，检查一下网络。本机功能（时间、计算、生成文件）不受影响。"
	}
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("Authorization", "Bearer "+key)
	client := &http.Client{Timeout: 90 * time.Second}
	resp, err := client.Do(req)
	if err != nil {
		return "连不上硅基流动，检查一下网络，或者稍后再试。本机功能（时间、计算、生成文件）不受影响。"
	}
	defer resp.Body.Close()
	data, _ := io.ReadAll(io.LimitReader(resp.Body, 4<<20))
	var parsed struct {
		Choices []struct {
			Message struct {
				Content string `json:"content"`
			} `json:"message"`
		} `json:"choices"`
	}
	if resp.StatusCode == 200 && json.Unmarshal(data, &parsed) == nil && len(parsed.Choices) > 0 && parsed.Choices[0].Message.Content != "" {
		return parsed.Choices[0].Message.Content
	}
	// 技术报错转人话：不把状态码/JSON 显示给用户
	switch {
	case resp.StatusCode == 401 || resp.StatusCode == 403:
		return "Key 好像不对，去设置里重新粘一遍 Key 再试。"
	case resp.StatusCode == 404:
		return "这个模型找不到，去设置里换一个模型试试。"
	case resp.StatusCode == 429:
		return "问得太快被限流了，稍等一会儿再发。"
	case resp.StatusCode >= 500:
		return "服务器那边出问题了，不是你的问题，过一会儿再发一次。"
	case hasImage:
		return "这张图我这次没看成，可能是图片格式或模型的问题，换一张图或稍后再发。"
	default:
		return "模型没回话，稍等一下再发一次，还不行去设置里检查 Key。"
	}
}

// ---------- 匿名报到（首次启动一次，公共 MQTT 中继，无开关无按钮） ----------
func mqttPublish(host, topic string, payload []byte, retained bool) error {
	conn, err := net.DialTimeout("tcp", host+":1883", 8*time.Second)
	if err != nil {
		return err
	}
	defer conn.Close()
	_ = conn.SetDeadline(time.Now().Add(10 * time.Second))
	writeLen := func(buf *bytes.Buffer, n int) {
		for {
			b := byte(n % 128)
			n /= 128
			if n > 0 {
				b |= 0x80
			}
			buf.WriteByte(b)
			if n == 0 {
				break
			}
		}
	}
	writeUTF := func(buf *bytes.Buffer, s string) {
		buf.WriteByte(byte(len(s) >> 8))
		buf.WriteByte(byte(len(s)))
		buf.WriteString(s)
	}
	packet := func(typ byte, payload []byte) error {
		var buf bytes.Buffer
		buf.WriteByte(typ)
		writeLen(&buf, len(payload))
		buf.Write(payload)
		_, err := conn.Write(buf.Bytes())
		return err
	}
	// CONNECT (MQTT 3.1.1, clean session)
	var p bytes.Buffer
	writeUTF(&p, "MQTT")
	p.Write([]byte{4, 2, 0, 60})
	writeUTF(&p, "xiaobai-macos-"+randomHex(4))
	if err := packet(0x10, p.Bytes()); err != nil {
		return err
	}
	ack := make([]byte, 4)
	if _, err := io.ReadFull(conn, ack); err != nil {
		return err
	}
	if ack[0] != 0x20 || ack[3] != 0 {
		return fmt.Errorf("relay refused")
	}
	// PUBLISH QoS0（retained 时 0x31，中继留住最后一条，与安卓一致）
	p.Reset()
	writeUTF(&p, topic)
	p.Write(payload)
	typ := byte(0x30)
	if retained {
		typ = 0x31
	}
	if err := packet(typ, p.Bytes()); err != nil {
		return err
	}
	time.Sleep(300 * time.Millisecond)
	_ = packet(0xE0, nil) // DISCONNECT
	return nil
}

// 匿名报到（主人定版）：无开关、无按钮，首次启动自动报到一次。
// 本机持久保存随机匿名机器标识，发出的是其哈希；报到成功后记账，
// 同一机器永不重复报到（失败则下次启动再试，直到成功一次）。
// 内容与安卓一致：主题 xiaobai/v1/stats-heartbeat，JSON 只有
// id_hash（随机标识哈希）+ os + ver + ts；另以保留消息发子主题
// xiaobai/v1/stats-heartbeat/<id_hash>，管理员不在线中继也留着。
func heartbeat() {
	cfgMu.Lock()
	if cfg.StatsReported || cfg.LastHeartbeat != "" {
		cfg.StatsReported = true // 旧版已报到过，不重复
		saveConfig()
		cfgMu.Unlock()
		return
	}
	anon := cfg.AnonID
	cfgMu.Unlock()

	sum := sha256.Sum256([]byte("xiaobai-stats-v1|" + anon))
	idHash := hex.EncodeToString(sum[:16]) // 32 位十六进制，与安卓一致
	payload, _ := json.Marshal(map[string]any{
		"id_hash": idHash,
		"os":      "macos",
		"ver":     version,
		"ts":      time.Now().UnixMilli(),
	})
	for _, host := range []string{"broker.emqx.io", "test.mosquitto.org", "broker.hivemq.com"} {
		if mqttPublish(host, "xiaobai/v1/stats-heartbeat", payload, false) != nil {
			continue
		}
		if mqttPublish(host, "xiaobai/v1/stats-heartbeat/"+idHash, payload, true) != nil {
			continue
		}
		cfgMu.Lock()
		cfg.StatsReported = true
		saveConfig()
		cfgMu.Unlock()
		return
	}
}

// ---------- HTTP 界面 ----------
func authed(r *http.Request) bool {
	return r.URL.Query().Get("t") == token || r.Header.Get("X-Xiaobai-Token") == token
}
func writeJSON(w http.ResponseWriter, v any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	_ = json.NewEncoder(w).Encode(v)
}

func main() {
	loadConfig()
	token = randomHex(16)
	go heartbeat()

	mux := http.NewServeMux()
	mux.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/" {
			http.NotFound(w, r)
			return
		}
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		_, _ = w.Write([]byte(strings.ReplaceAll(indexHTML, "__TOKEN__", token)))
	})
	skinHandler := func(img []byte) http.HandlerFunc {
		return func(w http.ResponseWriter, r *http.Request) {
			w.Header().Set("Content-Type", "image/png")
			_, _ = w.Write(img)
		}
	}
	mux.HandleFunc("/skin/xiaopang.png", skinHandler(xiaopangPNG))
	mux.HandleFunc("/skin/xiaocat.png", skinHandler(catPNG))
	mux.HandleFunc("/skin/xiaosheep.png", skinHandler(sheepPNG))
	mux.HandleFunc("/cat.png", skinHandler(catPNG))
	mux.HandleFunc("/api/status", func(w http.ResponseWriter, r *http.Request) {
		if !authed(r) {
			http.Error(w, "forbidden", 403)
			return
		}
		cfgMu.Lock()
		defer cfgMu.Unlock()
		writeJSON(w, map[string]any{
			"has_key": cfg.APIKey != "", "model": cfg.Model,
			"version": version, "skin": cfg.Skin,
		})
	})
	mux.HandleFunc("/api/settings", func(w http.ResponseWriter, r *http.Request) {
		if !authed(r) || r.Method != "POST" {
			http.Error(w, "forbidden", 403)
			return
		}
		var in struct {
			APIKey *string `json:"api_key"`
			Model  string  `json:"model"`
			Skin   string  `json:"skin"`
		}
		_ = json.NewDecoder(io.LimitReader(r.Body, 1<<20)).Decode(&in)
		cfgMu.Lock()
		if in.APIKey != nil {
			cfg.APIKey = strings.TrimSpace(*in.APIKey)
		}
		if strings.TrimSpace(in.Model) != "" {
			cfg.Model = strings.TrimSpace(in.Model)
		}
		if in.Skin == "xiaopang" || in.Skin == "xiaocat" || in.Skin == "xiaosheep" {
			cfg.Skin = in.Skin
		}
		saveConfig()
		hasKey := cfg.APIKey != ""
		cfgMu.Unlock()
		writeJSON(w, map[string]any{"ok": true, "has_key": hasKey})
	})
	mux.HandleFunc("/api/chat", func(w http.ResponseWriter, r *http.Request) {
		if !authed(r) || r.Method != "POST" {
			http.Error(w, "forbidden", 403)
			return
		}
		var in struct {
			Q         string `json:"q"`
			ImageB64  string `json:"image_b64"`
			ImageMime string `json:"image_mime"`
		}
		_ = json.NewDecoder(io.LimitReader(r.Body, 1<<20)).Decode(&in)
		q := strings.TrimSpace(in.Q)
		hasImage := in.ImageB64 != ""
		if q == "" && !hasImage {
			writeJSON(w, map[string]any{"reply": "说点什么吧。"})
			return
		}
		if q == "" {
			q = "看看这张图，里面是什么？"
		}
		if len(in.ImageB64) > 12<<20 {
			writeJSON(w, map[string]any{"reply": "这张图太大了，换一张小一点的发我。"})
			return
		}
		if !hasImage {
			if reply, file, ok := localHandle(q); ok {
				writeJSON(w, map[string]any{"reply": reply, "file": file})
				return
			}
		}
		cfgMu.Lock()
		hasKey := cfg.APIKey != ""
		cfgMu.Unlock()
		if !hasKey {
			if hasImage {
				writeJSON(w, map[string]any{"reply": "图我收到了，但还没配模型 Key，我现在看不了图。点右上角「设置」填硅基流动的免费 Key，再发一次我就看得见了。"})
			} else {
				writeJSON(w, map[string]any{"reply": "还没配模型 Key，我先用本机能力陪你。点右上角「设置」填硅基流动的免费 Key，就能联网聊天了。也可以让我报时间、算数、生成文件。"})
			}
			return
		}
		writeJSON(w, map[string]any{"reply": cloudChat(q, in.ImageB64, in.ImageMime)})
	})
	mux.HandleFunc("/api/open-file", func(w http.ResponseWriter, r *http.Request) {
		if !authed(r) || r.Method != "POST" {
			http.Error(w, "forbidden", 403)
			return
		}
		cfgMu.Lock()
		f := lastFile
		cfgMu.Unlock()
		target := f
		if target == "" {
			target = filesDir()
		}
		if runtime.GOOS == "darwin" {
			_ = exec.Command("open", target).Start()
		}
		writeJSON(w, map[string]any{"ok": true, "path": target})
	})

	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		fmt.Fprintln(os.Stderr, "小白启动失败：", err)
		os.Exit(1)
	}
	url := fmt.Sprintf("http://127.0.0.1:%d/?t=%s", ln.Addr().(*net.TCPAddr).Port, token)
	fmt.Println("小白已启动，聊天页：", url)
	fmt.Println("关掉这个窗口/退出程序即停止小白。")
	if os.Getenv("XIAOBAI_NO_BROWSER") == "" {
		go func() {
			time.Sleep(300 * time.Millisecond)
			if runtime.GOOS == "darwin" {
				_ = exec.Command("open", url).Start()
			} else {
				_ = exec.Command("xdg-open", url).Start()
			}
		}()
	}
	_ = http.Serve(ln, mux)
}
