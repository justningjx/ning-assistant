set -e
set -o pipefail
export JAVA_HOME=$HOME/workspace/tools/jdk
export PATH=$JAVA_HOME/bin:$PATH
SDK=$HOME/workspace/tools/android-sdk
BT=$SDK/build-tools/34.0.0
APP=$HOME/workspace/ning-assistant/android/app
OUT=/tmp/ning-build; rm -rf $OUT; mkdir -p $OUT/gen $OUT/classes $OUT/dex
$BT/aapt2 compile --dir $APP/src/main/res -o $OUT/res.zip
sed 's#<manifest #<manifest package="com.justningjx.ningassistant" #' $APP/src/main/AndroidManifest.xml > $OUT/AndroidManifest.xml
$BT/aapt2 link -o $OUT/unsigned.apk -I $SDK/platforms/android-34/android.jar \
  --manifest $OUT/AndroidManifest.xml --java $OUT/gen -A $APP/src/main/assets \
  --min-sdk-version 26 --target-sdk-version 34 --version-code 36 --version-name 0.7.11 \
  $OUT/res.zip
find $APP/src/main/java $OUT/gen -name "*.java" > $OUT/sources.txt
javac -encoding UTF-8 -source 8 -target 8 -classpath $SDK/platforms/android-34/android.jar \
  -d $OUT/classes @$OUT/sources.txt
# v0.7.10 防闪退校验：主入口类必须编译出来，否则立即失败，绝不打包残缺 dex
test -f $OUT/classes/com/justningjx/ningassistant/MainActivity.class || { echo "FATAL: MainActivity.class missing"; exit 1; }
test -f $OUT/classes/com/justningjx/ningassistant/XiaobaiView.class || { echo "FATAL: XiaobaiView.class missing"; exit 1; }
echo "classes: $(find $OUT/classes -name '*.class' | wc -l)"
$BT/d8 --lib $SDK/platforms/android-34/android.jar --min-api 26 --output $OUT/dex \
  $(find $OUT/classes -name "*.class")
cd $OUT/dex && zip -q $OUT/unsigned.apk classes.dex
# v0.7.2 本地推理引擎 .so（llama.cpp arm64，模型文件自动下载不塞包）
if [ -f $APP/src/main/jniLibs/arm64-v8a/libxiaobai_llama.so ]; then
  mkdir -p $OUT/lib/arm64-v8a && cp $APP/src/main/jniLibs/arm64-v8a/libxiaobai_llama.so $OUT/lib/arm64-v8a/
  cd $OUT && zip -q $OUT/unsigned.apk lib/arm64-v8a/libxiaobai_llama.so
fi
$BT/zipalign -f 4 $OUT/unsigned.apk $OUT/aligned.apk
if [ ! -f $OUT/debug.keystore ]; then
  keytool -genkeypair -keystore $OUT/debug.keystore -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
mkdir -p $HOME/workspace/your_files
$BT/apksigner sign --ks $OUT/debug.keystore --ks-pass pass:android --key-pass pass:android \
  --out $HOME/workspace/your_files/ning-assistant.apk $OUT/aligned.apk
$BT/apksigner verify --print-certs $HOME/workspace/your_files/ning-assistant.apk | head -3
# v0.7.10 包内校验：dex 里必须有 MainActivity（v0.7.9 残缺包就是缺它才闪退）
mkdir -p $OUT/check && cd $OUT/check && unzip -o -q $HOME/workspace/your_files/ning-assistant.apk classes.dex
$BT/dexdump classes.dex > dex.txt
grep -q "Class descriptor  : 'Lcom/justningjx/ningassistant/MainActivity;'" dex.txt || { echo "FATAL: MainActivity not in dex"; exit 1; }
echo "dex classes: $(grep -c 'Class descriptor' dex.txt)  dex bytes: $(stat -c%s classes.dex)"
$BT/aapt dump badging $HOME/workspace/your_files/ning-assistant.apk | head -5
ls -lh $HOME/workspace/your_files/ning-assistant.apk
echo APK_DONE
