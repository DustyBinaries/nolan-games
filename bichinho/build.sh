#!/bin/bash
# Builds bichinho.apk with the legacy Froyo SDK. Usage: ./build.sh [install]
set -e
cd "$(dirname "$0")"
SDK=$(cd ../android-froyo-sdk && pwd)
JDK=$SDK/jdk8u514-b01/bin
BT=$SDK/build-tools/21.1.2
JAR=$SDK/platforms/android-8/android.jar
OUT=build
rm -rf $OUT && mkdir -p $OUT/classes

$JDK/javac -encoding UTF-8 -source 1.6 -target 1.6 -bootclasspath $JAR -d $OUT/classes $(find src -name '*.java')
$BT/dx --dex --output=$OUT/classes.dex $OUT/classes
$BT/aapt package -f -M AndroidManifest.xml -S res -A assets -I $JAR -F $OUT/unsigned.apk
(cd $OUT && $BT/aapt add unsigned.apk classes.dex >/dev/null)

[ -f debug.keystore ] || $JDK/keytool -genkey -keystore debug.keystore -storepass android \
    -alias debug -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Debug"
# SHA1 digests: Froyo can't verify SHA-256 signatures
$JDK/jarsigner -keystore debug.keystore -storepass android -digestalg SHA1 -sigalg SHA1withRSA \
    -signedjar $OUT/signed.apk $OUT/unsigned.apk debug >/dev/null
$BT/zipalign -f 4 $OUT/signed.apk bichinho.apk 2>/dev/null || cp $OUT/signed.apk bichinho.apk
echo "Built bichinho.apk"
if [ "$1" = install ]; then $SDK/platform-tools/adb install -r bichinho.apk; fi
