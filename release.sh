#!/bin/sh
# Builds the signed release APK: app/build/outputs/apk/release/app-release.apk
#
# The signing key comes from these environment variables (as in the GitHub workflow):
#   RAINDROP_KEYSTORE           path to the keystore
#   RAINDROP_KEYSTORE_PASSWORD  its password, also used for the key (a PKCS12 keystore has one password)
#   RAINDROP_KEY_ALIAS          the key's alias (default: raindrop)
# or, when RAINDROP_KEYSTORE isn't set, from ~/raindrop-release.jks with its password in the desktop
# wallet, saved once with: secret-tool store --label="Raindrop keystore" app raindrop
# or else from the android.injected.signing.* properties in ~/.gradle/gradle.properties (see README).
#
# "./release.sh install" also installs it on the connected device, keeping the app's data.
set -eu
cd "$(dirname "$0")"

apk=app/build/outputs/apk/release/app-release.apk
# So an old APK can't pass for this build's
rm -f "$apk"
if [ -z "${RAINDROP_KEYSTORE:-}" ] && password=$(secret-tool lookup app raindrop 2>/dev/null); then
	RAINDROP_KEYSTORE=$HOME/raindrop-release.jks
	RAINDROP_KEYSTORE_PASSWORD=$password
fi
if [ -n "${RAINDROP_KEYSTORE:-}" ]; then
	./gradlew :app:assembleRelease \
		-Pandroid.injected.signing.store.file="$RAINDROP_KEYSTORE" \
		-Pandroid.injected.signing.store.password="$RAINDROP_KEYSTORE_PASSWORD" \
		-Pandroid.injected.signing.key.alias="${RAINDROP_KEY_ALIAS:-raindrop}" \
		-Pandroid.injected.signing.key.password="$RAINDROP_KEYSTORE_PASSWORD"
else
	./gradlew :app:assembleRelease
fi
# Without a key, Gradle builds app-release-unsigned.apk instead
if [ ! -f "$apk" ]; then
	echo "No signed APK: save the password in the wallet or set RAINDROP_KEYSTORE and RAINDROP_KEYSTORE_PASSWORD" >&2
	exit 1
fi

# Check the signature with the newest build tools
sdk=${ANDROID_HOME:-$(sed -n 's/^sdk\.dir=//p' local.properties)}
apksigner=$(find "$sdk"/build-tools/*/apksigner | sort -V | tail -n 1)
"$apksigner" verify "$apk"
echo "Signed: $apk"

if [ "${1:-}" = install ]; then
	adb install -r "$apk"
	adb shell cmd package compile -m speed -f com.infesto.raindrop
fi
