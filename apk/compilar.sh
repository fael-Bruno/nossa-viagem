#!/bin/bash
# Compila o APK Nossa Viagem manualmente (aapt2+javac+d8), sem Gradle.
set -e
export JAVA_HOME=$HOME/workspace/freelance-ti/apk/tools/jdk-17.0.21.1+2
export PATH=$JAVA_HOME/bin:$PATH
BT=$HOME/workspace/freelance-ti/apk/tools/android-sdk/build-tools/34.0.0
AJ=$HOME/workspace/freelance-ti/apk/tools/android-sdk/platforms/android-34/android.jar
cd "$(dirname "$0")"
rm -rf build && mkdir -p build/gen build/classes build/dex
$BT/aapt2 compile --dir app/src/main/res -o build/res.zip
$BT/aapt2 link -o build/unsigned.apk -I $AJ --manifest app/src/main/AndroidManifest.xml \
  --java build/gen --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 14 --version-name 2.3 build/res.zip
find app/src/main/java build/gen -name "*.java" > build/sources.txt
$JAVA_HOME/bin/javac -encoding UTF-8 -source 17 -target 17 -cp $AJ -d build/classes @build/sources.txt
$BT/d8 --lib $AJ --min-api 26 --output build/dex $(find build/classes -name "*.class")
cp build/dex/classes.dex build/classes.dex
(cd build && zip -q unsigned.apk classes.dex && rm classes.dex)
$BT/zipalign -f 4 build/unsigned.apk build/aligned.apk
PASS=$(grep storePassword keystore.properties | cut -d= -f2)
$BT/apksigner sign --ks nossa-viagem.keystore --ks-pass pass:$PASS --key-pass pass:$PASS \
  --out nossa-viagem.apk build/aligned.apk
$BT/apksigner verify nossa-viagem.apk && echo "APK OK: nossa-viagem.apk"
