set -eo pipefail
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
  --min-sdk-version 26 --target-sdk-version 34 --version-code ${VC:-55} --version-name ${VN:-0.7.30} \
  $OUT/res.zip
find $APP/src/main/java $OUT/gen -name "*.java" > $OUT/sources.txt
javac -encoding UTF-8 -source 8 -target 8 -classpath $SDK/platforms/android-34/android.jar:$APP/libs/zxing-core-3.5.3.jar \
  -d $OUT/classes @$OUT/sources.txt
test -f $OUT/classes/com/justningjx/ningassistant/MainActivity.class
$BT/d8 --lib $SDK/platforms/android-34/android.jar --min-api 26 --output $OUT/dex \
  $(find $OUT/classes -name "*.class") $APP/libs/zxing-core-3.5.3.jar
test -f $OUT/dex/classes.dex
cd $OUT/dex && zip -q $OUT/unsigned.apk classes.dex
mkdir -p $OUT/stage/lib && cp -r $APP/src/main/jniLibs/* $OUT/stage/lib/ && cd $OUT/stage && zip -q -r $OUT/unsigned.apk lib
unzip -l $OUT/unsigned.apk | grep -q classes.dex
$BT/zipalign -f 4 $OUT/unsigned.apk $OUT/aligned.apk
# v0.7.29 起固定发布签名：绝不临时生成新 key（新 key=无法覆盖安装）。
# keystore 私有存放于仓库外 ~/.xiaobai-signing（或 $XIAOBAI_KEYSTORE 指定），绝不入公开仓。
KS=${XIAOBAI_KEYSTORE:-$HOME/workspace/.xiaobai-signing/xiaobai-release.keystore}
if [ ! -f "$KS" ]; then echo "缺固定发布签名 $KS，停止打包（临时生成新签名会导致无法覆盖安装）"; exit 1; fi
mkdir -p $HOME/workspace/your_files
$BT/apksigner sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out $HOME/workspace/your_files/xiaobai-v${VN:-0.7.30}.apk $OUT/aligned.apk
$BT/apksigner verify --print-certs $HOME/workspace/your_files/xiaobai-v${VN:-0.7.30}.apk | head -3
$BT/aapt dump badging $HOME/workspace/your_files/xiaobai-v${VN:-0.7.30}.apk | head -5
ls -lh $HOME/workspace/your_files/xiaobai-v${VN:-0.7.30}.apk
echo APK_DONE
