#!/bin/bash
# Builds a signed APK without the Android Gradle Plugin (works offline from Google Maven).
# Env (optional): VERSION_CODE, VERSION_NAME, KEYSTORE, KS_PASS, KEY_ALIAS, KEY_PASS
set -euo pipefail
cd "$(dirname "$0")"
SDKJAR=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf build/gen build/apk && mkdir -p build/gen build/apk

# Manifest with the requested version
cp app/AndroidManifest.xml build/AndroidManifest.xml
if [ -n "${VERSION_CODE:-}" ]; then sed -i "s/android:versionCode=\"[0-9]*\"/android:versionCode=\"$VERSION_CODE\"/" build/AndroidManifest.xml; fi
if [ -n "${VERSION_NAME:-}" ]; then sed -i "s/android:versionName=\"[^\"]*\"/android:versionName=\"$VERSION_NAME\"/" build/AndroidManifest.xml; fi

aapt package -f -m -J build/gen -M build/AndroidManifest.xml -S app/res -I $SDKJAR
gradle -q --offline classes runtimeLibs 2>/dev/null || gradle -q classes runtimeLibs

# dx cannot desugar invokedynamic (Java 8 lambdas) -> instant crash on device. Fail the build instead.
if find build/classes -name '*.class' | xargs javap -c -p 2>/dev/null | grep -q invokedynamic; then echo "ERROR: invokedynamic found"; exit 1; fi

rm -rf build/dexin && mkdir -p build/dexin
for j in build/libs-rt/*.jar; do
  cp "$j" build/dexin/; zip -q -d "build/dexin/$(basename "$j")" 'META-INF/*' >/dev/null 2>&1 || true
done
# Strip leftover invokedynamic methods from libraries (unused by the app, but unsafe for dx/ART).
KC=$(find ~/.gradle/caches/modules-2 -name 'kotlin-compiler-embeddable-1.9.24.jar' | head -1)
mkdir -p build/tools && javac -proc:none -cp "$KC" -d build/tools tools/StripIndy.java
rm -rf build/libx && mkdir -p build/libx
for j in build/dexin/*.jar; do (cd build/libx && unzip -qo "../../$j"); done
rm -rf build/libx/kotlin/streams/jdk8
for c in $(find build/libx -name '*.class'); do
  if javap -c -p "$c" 2>/dev/null | grep -q invokedynamic; then java -cp "build/tools:$KC" StripIndy "$c" 2>/dev/null; fi
done
if find build/libx -name '*.class' | xargs javap -c -p 2>/dev/null | grep -q invokedynamic; then echo "ERROR: lib invokedynamic left"; exit 1; fi

dalvik-exchange --dex --min-sdk-version=26 --output=build/apk/classes.dex \
  build/classes/kotlin/main build/classes/java/main build/libx
aapt package -f -M build/AndroidManifest.xml -S app/res -I $SDKJAR -F build/unsigned.apk
(cd build/apk && aapt add -f ../unsigned.apk classes.dex >/dev/null)
zipalign -f -p 4 build/unsigned.apk build/aligned.apk

# Signing: ALWAYS the same key, or Android refuses the update.
KEYSTORE=${KEYSTORE:-debug.keystore}
if [ ! -f "$KEYSTORE" ]; then
  if [ -n "${CI:-}" ]; then echo "ERROR: signing keystore missing (set the LINIS_KEYSTORE_B64 secret)"; exit 1; fi
  keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Linis Debug,O=Linis,C=PH" >/dev/null 2>&1
fi
apksigner sign --ks "$KEYSTORE" --ks-pass "pass:${KS_PASS:-android}" --ks-key-alias "${KEY_ALIAS:-androiddebugkey}" \
  --key-pass "pass:${KEY_PASS:-${KS_PASS:-android}}" --min-sdk-version 26 --out build/linis-cleaner.apk build/aligned.apk
apksigner verify build/linis-cleaner.apk
ls -la build/linis-cleaner.apk
