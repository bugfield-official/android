#!/usr/bin/env bash
# Build the Bugfield Android app as one APK: our code (classes4.dex) + kit, the game's activity
# and label renamed, its icon Bugfield's, its InitConfig pointed at the in-app relay, its
# product name Bugfield, the native libraries of 64-bit ARM phones; signed with your key. The
# game's asset packs stay out: the app downloads what they hold from the update host (GameFiles).
#   app/build.sh            build <work>/build/bugfield.apk and run the host tests
#   app/build.sh install    also install it on the connected phone (data of a build signed with
#                           the same key stays)
#
# Settings, all required but the last two:
#   BUGFIELD_ANDROID_WORK   the work folder: sdk/ (android.jar, r8.jar, apksig.jar), base/ (the
#                           game's base APK unpacked); build/ and tmp/ are written there
#   BUGFIELD_ANDROID_KIT    the kit: servers.txt, local-ca.pem, home.jpg, logo.png, icon.png,
#                           main.bundle (the game's start-up screens, changed),
#                           font/ (regular.* and bold.*), each one optional
#   BUGFIELD_ANDROID_APK    the folder holding the game's base.apk and split_config.arm64_v8a.apk
#   BUGFIELD_LAUNCHER       the BugfieldLauncher checkout, for its texts
#   BUGFIELD_KEY, BUGFIELD_KEY_ALIAS, BUGFIELD_KEY_PASSWORD
#                           the signing key: its .p12 file, the key's name in it, the password
#   BUGFIELD_APP_VERSION    the app's version, a whole number from 1 (default: app/version)
#   BUGFIELD_PACKAGE        the app's package name (default: org.bugfield.client); another one
#                           installs beside it, for tests
set -euo pipefail
cd "$(dirname "$0")/.."
R=$PWD
W=${BUGFIELD_ANDROID_WORK:?set BUGFIELD_ANDROID_WORK to the work folder}
K=${BUGFIELD_ANDROID_KIT:?set BUGFIELD_ANDROID_KIT to the kit folder}
A=${BUGFIELD_ANDROID_APK:?set BUGFIELD_ANDROID_APK to the folder holding the game APKs}
LAUNCHER=${BUGFIELD_LAUNCHER:?set BUGFIELD_LAUNCHER to the BugfieldLauncher checkout}
KEY=${BUGFIELD_KEY:?set BUGFIELD_KEY to the signing key file}
KEY_ALIAS=${BUGFIELD_KEY_ALIAS:?set BUGFIELD_KEY_ALIAS to the name of the key in that file}
KEY_PASSWORD=${BUGFIELD_KEY_PASSWORD:?set BUGFIELD_KEY_PASSWORD to the password of that file}
# The app's own version (AppUpdate): the APK keeps the game's version code.
APP_VERSION=${BUGFIELD_APP_VERSION:-$(tr -d '[:space:]' < app/version)}
[[ $APP_VERSION =~ ^[1-9][0-9]{0,8}$ ]] || { echo "app version must be a whole number from 1: $APP_VERSION" >&2; exit 1; }
O=com.Nekootan.kfkjos.google N=${BUGFIELD_PACKAGE:-org.bugfield.client}
CODE=org.bugfield.client
D=assets/bin/Data
OUT=$R/app/out B=$W/build T=$W/tmp

echo "== host tests"
rm -rf "$OUT" && mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/host" "$OUT/testtmp" "$B" "$T"
# The words: the launcher's launcher.ftl and the app's app.ftl, per language.
L=$OUT/locales
for d in "$LAUNCHER"/crates/model/locales/*/ app/locales/*/; do
    mkdir -p "$L/$(basename "$d")" && cp "$d"*.ftl "$L/$(basename "$d")/"
done
LOCALES=()
for f in "$L"/*/*.ftl; do LOCALES+=("+assets/bugfield/locales/${f#"$L"/}=$f"); done
# The text font, if the kit has one.
FONTS=()
for f in "$K/font"/*; do [ -f "$f" ] && FONTS+=("+assets/bugfield/font/$(basename "$f")=$f"); done
# The kit's other files, each only if the kit has it (the app does without any of them).
KIT=()
for f in servers.txt local-ca.pem home.jpg logo.png; do [ -f "$K/$f" ] && KIT+=("+assets/bugfield/$f=$K/$f"); done
printf '%s\n' "$APP_VERSION" > "$T/version"
KIT+=("+assets/bugfield/version=$T/version" "+assets/bugfield/gamefiles=$T/gamefiles")
S=app/src/org/bugfield/client
javac --release 21 -d "$OUT/host" -Xlint:all,-serial $S/{Address,AddServer,Palette,Server,ServerLogin,Login,Session,Json,JsonReader,AccountError,Texts,Catalog,Fetch,Account,AppUpdate,GameFiles,Relay,Scale,Logins,FormCheck}.java app/test/org/bugfield/client/Tests.java
java -cp "$OUT/host" org.bugfield.client.Tests "$OUT/testtmp" "$L" | grep -v '^ok' || true
java -cp "$OUT/host" org.bugfield.client.Tests "$OUT/testtmp" "$L" > /dev/null

echo "== dex"
javac --release 11 -cp "$W/sdk/android.jar" -d "$OUT/classes" -Xlint:all,-options,-deprecation,-serial $(find app/stubs app/src -name '*.java')
java -cp "$W/sdk/r8.jar" com.android.tools.r8.D8 --release --min-api 29 --lib "$W/sdk/android.jar" \
    --classpath "$OUT/classes" --output "$OUT/dex" $(find "$OUT/classes/org" -name '*.class')

echo "== game files"
uv run --no-project python -I tools/axml_rename.py manifest "$W/base/AndroidManifest.xml" "$B/base.axml" \
    "$O=$N" "$O.*=$N.*" "com.pairip.application.Application=android.app.Application" \
    "com.facebook.app.FacebookContentProvider705115965756980=$N.FacebookContentProvider" \
    "com.qk.unity.QuickUnityPlayerProxyActivity=$CODE.GameActivity" > /dev/null
# App updates (AppUpdate, Installer): Android's installer asks the player to allow them.
uv run --no-project python -I tools/axml_permission.py "$B/base.axml" "$T/perm.axml" android.permission.REQUEST_INSTALL_PACKAGES > /dev/null
uv run --no-project python -I tools/axml_single.py "$T/perm.axml" "$B/base.axml"
# Test builds only: PROFILEABLE=1 lets simpleperf profile the app (never for players).
if [ "${PROFILEABLE:-}" = 1 ]; then
    uv run --no-project python -I tools/axml_profileable.py "$B/base.axml" "$B/base.axml"
fi
unzip -p "$A/base.apk" resources.arsc > "$B/resources.orig.arsc"
uv run --no-project python -I tools/axml_rename.py arsc "$B/resources.orig.arsc" "$T/pkg.arsc" $O $N > /dev/null
uv run --no-project python -I tools/axml_rename.py arsc-strings "$T/pkg.arsc" "$B/resources.arsc" OverField=Bugfield > /dev/null
uv run --no-project --with UnityPy python -I tools/initconfig.py "$W/base/$D/0f33149eb8e99314dbe709f090ce6421" "$T/initconfig.bin" \
    http://127.0.0.1:18880 http://127.0.0.1:18880/Resources | tail -1
uv run --no-project --with UnityPy python -I tools/gamefiles.py "$W/base/$D/24e60a71ffcb59e49b87bd6d48c746da" "$A/base.apk" "$T/gamefiles"
uv run --no-project --with UnityPy python -I tools/assetpacks.py "$W/base/$D/24e60a71ffcb59e49b87bd6d48c746da" "$T/assetpacks.bin"
unzip -p "$A/base.apk" $D/globalgamemanagers > "$T/ggm.orig"
uv run --no-project --with UnityPy python -I tools/product_name.py "$T/ggm.orig" "$T/ggm.bin"

# The app's icon at each density: the kit's picture, else Bugfield's diamond.
ICON=app/icon.png
[ -f "$K/icon.png" ] && ICON=$K/icon.png
rm -rf "$T/icons"
uv run --no-project --with pillow python -I tools/icons.py "$ICON" "$T/icons"
ICONS=()
for d in ldpi mdpi hdpi xhdpi xxhdpi xxxhdpi; do
    ICONS+=("res/mipmap-$d-v4/app_icon.png=$T/icons/$d.png" "res/mipmap-$d-v4/app_icon_round.png=$T/icons/$d-round.png")
done

# The game's start-up screens, if the kit has its own version of them: the game shows these
# before it looks for updates. The file keeps its name, by which the game's list knows it.
MAIN=()
[ -f "$K/main.bundle" ] && MAIN=("assets/yoo/DefaultPackage/816e31ad62d07ac63097f98a430dacac.bundle=$K/main.bundle")

echo "== native"
uv run --no-project --with ziglang python -m ziglang cc -target aarch64-linux-musl -nostdlib -shared -O2 -s \
    -Wl,-soname,libFairGuard.so -Wl,-z,max-page-size=16384 -o "$T/libFairGuard.so" app/native/fairguard_standin.c

echo "== bugfield.apk"
uv run --no-project python -I tools/repack.py "$A/base.apk" "$B/bugfield.unsigned.apk" \
    AndroidManifest.xml="$B/base.axml" resources.arsc="$B/resources.arsc" \
    $D/0f33149eb8e99314dbe709f090ce6421="$T/initconfig.bin" $D/globalgamemanagers="$T/ggm.bin" \
    $D/24e60a71ffcb59e49b87bd6d48c746da="$T/assetpacks.bin" \
    "@$A/split_config.arm64_v8a.apk=lib/arm64-v8a/" +lib/arm64-v8a/libFairGuard.so="$T/libFairGuard.so" \
    "${ICONS[@]}" "${MAIN[@]}" +classes4.dex="$OUT/dex/classes.dex" "${KIT[@]}" "${LOCALES[@]}" "${FONTS[@]}" | grep -c -E '^(replace|add)' | sed 's/^/entries changed: /'
java -cp "$W/sdk/apksig.jar" tools/signer/Sign.java "$B/bugfield.unsigned.apk" "$B/bugfield.apk" \
    "$KEY" "$KEY_PASSWORD" "$KEY_ALIAS" 2>/dev/null | tail -1
java -cp "$W/sdk/apksig.jar" tools/signer/Verify.java "$B/bugfield.apk" 2>/dev/null | tail -1
echo "app version $APP_VERSION"

if [ "${1:-}" = install ]; then
    echo "== install"
    adb install -r "$B/bugfield.apk"
fi
