## Building a signed release APK

Requirements: a JDK and the Android SDK (`sdk.dir` in `local.properties`, or `ANDROID_HOME`).

### 1. Create a signing key (once)

```sh
keytool -genkeypair -v -keystore ~/raindrop-release.jks -alias raindrop \
    -keyalg EC -groupname secp256r1 -validity 10000
```

An elliptic-curve (P-256) key is about as strong as 3072-bit RSA, with much smaller keys and
signatures. Android's APK signing supports RSA, DSA and EC keys only: an Ed25519 key
(`-keyalg Ed25519`) fails the build with "Unsupported key algorithm: EdDSA".

Keep the keystore and its passwords safe: updates must be signed with the same key, or they
won't install over the existing app. Keystores are git-ignored (`*.jks`, `*.keystore`), but it's
best to keep it outside the project.

### 2. Build

The build has no signing config of its own; pass the key to Gradle, and it signs the APK while
building:

```sh
./gradlew :app:assembleRelease \
    -Pandroid.injected.signing.store.file=$HOME/raindrop-release.jks \
    -Pandroid.injected.signing.store.password=<store password> \
    -Pandroid.injected.signing.key.alias=raindrop \
    -Pandroid.injected.signing.key.password=<key password>
```

To keep the passwords out of your shell history, put the same four properties in
`~/.gradle/gradle.properties` (outside the repo) instead and run just
`./gradlew :app:assembleRelease`:

```properties
android.injected.signing.store.file=/home/<you>/raindrop-release.jks
android.injected.signing.store.password=...
android.injected.signing.key.alias=raindrop
android.injected.signing.key.password=...
```

The signed APK is `app/build/outputs/apk/release/app-release.apk`. Without the signing properties,
Gradle builds `app-release-unsigned.apk` instead, which can't be installed.

To check the signature:

```sh
$ANDROID_HOME/build-tools/<version>/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

### 3. Install

With the phone connected over USB or wireless debugging:

```sh
adb install -r app/build/outputs/apk/release/app-release.apk
```

`-r` updates an installed copy and keeps its data (favorites, folders, theme, fonts). That only
works if the installed copy was signed with the same key. Otherwise, the installation fails with
`INSTALL_FAILED_UPDATE_INCOMPATIBLE`, and the old copy has to be uninstalled first, which **deletes
all launcher settings**. A debug build is signed with the debug key, so to replace one without
losing data, sign the release with the debug key instead
(`~/.android/debug.keystore`, alias `androiddebugkey`, both passwords `android`).

Then choose Raindrop as the home app: Settings → Apps → Default apps → Home app.

On a device with the JIT turned off (some hardened Android builds), an `adb install` can leave
the app uncompiled and slow. Compile it fully after installing:

```sh
adb shell cmd package compile -m speed -f com.infesto.raindrop
```

## Release script

`release.sh` does steps 2 and 3: it builds the signed APK, checks its signature, and with
`install` also installs it and compiles it as above.

```sh
./release.sh            # build and check
./release.sh install    # ... and install on the connected device
```

It takes the key from `~/.gradle/gradle.properties` as above, or from environment variables:

```sh
RAINDROP_KEYSTORE=~/raindrop-release.jks RAINDROP_KEYSTORE_PASSWORD=... RAINDROP_KEY_ALIAS=raindrop ./release.sh
```

`RAINDROP_KEYSTORE_PASSWORD` is used for the key too: `keytool` makes PKCS12 keystores, where the
key has the keystore's password.