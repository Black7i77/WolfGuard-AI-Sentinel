#!/bin/bash
set -eu
cd "$(dirname "$0")"
: "${ANDROID_JAR:?Set ANDROID_JAR to platforms/android-35/android.jar}"
: "${KEYSTORE:?Set KEYSTORE to your private test keystore}"
: "${STOREPASS:?Set STOREPASS to the keystore password}"
if [ "${SKIP_NATIVE:-0}" != 1 ];then bash native.sh;fi
mkdir -p out
rm -rf out/classes out/dex out/generated
mkdir -p out/{classes,dex,generated}
aapt2 compile --dir res -o out/res.zip
aapt2 link -I "$ANDROID_JAR" --manifest AndroidManifest.xml --java out/generated -A assets -o out/base.apk out/res.zip
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -source 8 -target 8 -bootclasspath "$(dirname "$(command -v d8)")/core-lambda-stubs.jar:$ANDROID_JAR" -d out/classes src/*.java out/generated/studio/wolf/sentinelai/R.java
d8 --min-api 29 --lib "$ANDROID_JAR" --output out/dex out/classes/studio/wolf/*/*.class
(cd out && zip -q base.apk lib/*/*.so && zip -qj base.apk dex/*.dex)
zipalign -f -P 16 4 out/base.apk out/ready.apk
apksigner sign --ks "$KEYSTORE" --ks-pass env:STOREPASS --out out/Sentinel.apk out/ready.apk
apksigner verify --verbose out/Sentinel.apk
