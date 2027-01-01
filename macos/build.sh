#!/bin/bash
# 小白 macOS 版构建（Linux 交叉编译，零花费）
# 产物：dist/Xiaobai.app（arm64+amd64 通用二进制）+ dist/xiaobai-macos.app.zip
# 可选：装了 genisoimage 时另外生成 dist/xiaobai-macos.dmg（ISO9660/HFS 混合镜像）
# 可选：PATH 里有 rcodesign 时做 ad-hoc 签名（Apple Silicon 必需，无开发者证书）
set -e
cd "$(dirname "$0")"
VER=0.7.54
mkdir -p dist build
export CGO_ENABLED=0
GOOS=darwin GOARCH=arm64 go build -trimpath -ldflags "-s -w" -o build/xiaobai-arm64 .
GOOS=darwin GOARCH=amd64 go build -trimpath -ldflags "-s -w" -o build/xiaobai-amd64 .

# 合并通用（fat）二进制：等价于 macOS 上的 lipo -create
python3 - <<'PY'
import struct
parts = [(0x0100000C, 0, open('build/xiaobai-arm64','rb').read()),   # arm64
         (0x01000007, 3, open('build/xiaobai-amd64','rb').read())]   # x86_64
align = 14  # 2^14 = 16384
offset = 8 + 20 * len(parts)
entries, blobs = [], []
for cputype, subtype, data in parts:
    offset = (offset + (1 << align) - 1) // (1 << align) * (1 << align)
    entries.append(struct.pack('>IIIII', cputype, subtype, offset, len(data), align))
    blobs.append((offset, data))
    offset += len(data)
out = bytearray(offset)
out[0:8] = struct.pack('>II', 0xCAFEBABE, len(parts))
pos = 8
for e in entries:
    out[pos:pos+20] = e; pos += 20
for off, data in blobs:
    out[off:off+len(data)] = data
open('build/xiaobai-universal','wb').write(out)
print('universal binary:', len(out), 'bytes')
PY

# 图标 .icns（内嵌 PNG 块）
python3 - <<'PY'
import io, struct
from PIL import Image
src = Image.open('assets/xiaopang-512.png').convert('RGBA')
chunks = []
for typ, size in [(b'ic07',128),(b'ic08',256),(b'ic09',512),(b'ic13',256),(b'ic14',512)]:
    buf = io.BytesIO()
    src.resize((size,size), Image.LANCZOS).save(buf, 'PNG')
    data = buf.getvalue()
    chunks.append(typ + struct.pack('>I', len(data)+8) + data)
body = b''.join(chunks)
open('build/AppIcon.icns','wb').write(b'icns' + struct.pack('>I', len(body)+8) + body)
print('icns ok')
PY

APP=dist/Xiaobai.app
rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp build/xiaobai-universal "$APP/Contents/MacOS/Xiaobai"
chmod +x "$APP/Contents/MacOS/Xiaobai"
cp build/AppIcon.icns "$APP/Contents/Resources/AppIcon.icns"
printf 'APPL????' > "$APP/Contents/PkgInfo"
cat > "$APP/Contents/Info.plist" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
	<key>CFBundleName</key><string>小白</string>
	<key>CFBundleDisplayName</key><string>小白</string>
	<key>CFBundleExecutable</key><string>Xiaobai</string>
	<key>CFBundleIdentifier</key><string>com.justningjx.xiaobai</string>
	<key>CFBundleVersion</key><string>$VER</string>
	<key>CFBundleShortVersionString</key><string>$VER</string>
	<key>CFBundlePackageType</key><string>APPL</string>
	<key>CFBundleIconFile</key><string>AppIcon</string>
	<key>LSMinimumSystemVersion</key><string>10.13</string>
	<key>NSHighResolutionCapable</key><true/>
</dict>
</plist>
EOF

# ad-hoc 签名（无证书；不做的话 Apple Silicon 无法运行 arm64 代码）
if command -v rcodesign >/dev/null 2>&1; then
  rcodesign sign "$APP"
  echo "ad-hoc signed with rcodesign"
else
  echo "WARN: rcodesign not found, app unsigned (Apple Silicon may refuse to run)"
fi

# 安装说明随包附带
cp 使用说明.txt dist/使用说明.txt 2>/dev/null || true

rm -f dist/xiaobai-macos.app.zip
(cd dist && zip -r -q xiaobai-macos.app.zip Xiaobai.app 使用说明.txt)
echo "built dist/xiaobai-macos.app.zip"

if command -v genisoimage >/dev/null 2>&1; then
  rm -f dist/xiaobai-macos.dmg
  rm -rf build/dmgroot && mkdir -p build/dmgroot
  cp -R dist/Xiaobai.app build/dmgroot/ && cp dist/使用说明.txt build/dmgroot/
  genisoimage -V "Xiaobai" -r -apple -o dist/xiaobai-macos.dmg build/dmgroot
  echo "built dist/xiaobai-macos.dmg (ISO/HFS hybrid)"
fi
ls -lh dist/
