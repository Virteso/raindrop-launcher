## Automated releases (GitHub Actions)

`.github/workflows/release.yml` runs `release.sh` on GitHub. Pushing a tag that starts with `v`
publishes the APK as a GitHub release; running the workflow by hand from the Actions tab only
keeps the APK as a downloadable artifact.

```sh
git tag v1.0 && git push origin v1.0
```

It needs three repository secrets (Settings → Secrets and variables → Actions):

| Secret                      | Value                                                       |
|-----------------------------|-------------------------------------------------------------|
| `RELEASE_KEYSTORE_BASE64`   | the keystore as base64: `base64 -w0 ~/raindrop-release.jks` |
| `RELEASE_KEYSTORE_PASSWORD` | the keystore's password                                     |
| `RELEASE_KEY_ALIAS`         | the key's alias, e.g. `raindrop`                            |

Raise `versionCode` (and `versionName`) in `app/build.gradle.kts` before tagging, so each release
can be told apart. Android refuses to install an APK with a lower `versionCode` than the installed
one.