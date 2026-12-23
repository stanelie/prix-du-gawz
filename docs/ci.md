# Cloud builds and releases

Nothing here needs Android Studio. Edit from anywhere (a laptop, or a Claude
cloud session started from the phone), push a branch, merge the PR, and the
phone gets the update.

## The loop

1. Push any branch except `main`. **Build** (`.github/workflows/build.yml`)
   compiles the debug APK and runs the unit tests. It has no secrets.
2. Open a PR into `main` and merge it. `main` can't be pushed to directly
   (ruleset "main: merge through PRs only", no bypass, admins included).
3. **Release** (`.github/workflows/release.yml`) runs on the merge. It builds,
   checks the signing certificate and publishes release `v1.1.<N>`, where N is
   the number of commits on `main`. N is also the `versionCode`, so each release
   installs over the one before it.
4. Obtainium on the phone sees the new release and offers the update.

Pushes that only change `*.md` or `docs/` don't make a release. The
**Release** workflow can also be run manually from the Actions tab.

## Secrets

Both secrets live in the `release` **environment**, not at repository level.
The environment only accepts deployments from `main`, so a workflow running on
any other branch (even one that was edited to ask for them) gets nothing.

| Secret | What it is |
|---|---|
| `DEBUG_KEYSTORE_B64` | base64 of portabuntu's `~/.android/debug.keystore` |
| `MAPS_API_KEY` | the Google Maps key, same as in `local.properties` |

The app has always been signed with that debug keystore (SHA-1
`70:8C:12:91:43:CF:07:6A:FF:27:52:87:2C:99:56:6E:B0:7F:80:6C`), and the Maps
key is restricted in Google Cloud to that certificate. Keeping the same key
means CI builds install over v1.1 and the existing ones, and the map keeps
working. The release workflow refuses to publish an APK signed with any other
certificate.

To rotate either one:

```bash
base64 -w0 ~/.android/debug.keystore | gh secret set DEBUG_KEYSTORE_B64 -R stanelie/prix-du-gawz --env release
```

```bash
gh secret set MAPS_API_KEY -R stanelie/prix-du-gawz --env release
```

A new keystore also means uninstalling the app once on the phone, and adding
the new SHA-1 to the Maps key's restrictions in Google Cloud.

## Obtainium

Add app → source URL `https://github.com/stanelie/prix-du-gawz`. The defaults
work: it reads the release's version tag and downloads the single APK. The
first time, it may say the installed copy has a different version; let it
install the latest release over it.
