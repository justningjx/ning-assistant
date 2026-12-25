set -e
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
  --min-sdk-version 26 --target-sdk-version 34 --version-code 30 --version-name 0.7.5 \
  $OUT/res.zip
find $APP/src/main/java $OUT/gen -name "*.java" > $OUT/sources.txt
javac -encoding UTF-8 -source 8 -target 8 -classpath $SDK/platforms/android-34/android.jar \
  -d $OUT/classes @$OUT/sources.txt 2>&1 | grep -v "bootstrap\|warning" || true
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
$BT/aapt dump badging $HOME/workspace/your_files/ning-assistant.apk | head -5
ls -lh $HOME/workspace/your_files/ning-assistant.apk
echo APK_DONE
