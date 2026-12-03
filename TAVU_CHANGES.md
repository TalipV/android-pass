# Changes against upstream Proton Pass

This file lists every place where this fork (Proton Pass TAVU) differs from the original Proton
Pass for Android. Keep it complete: every change to upstream files or new file is recorded here in
the same commit. In the code, our changes are marked with `TAVU:` comments, so `git grep -n "TAVU"`
finds them.

## Upstream base

| | |
|---|---|
| Upstream repository | https://github.com/protonpass/android-pass |
| Base tag | `1.43.0` |
| Base commit | `461379fa8d` (2026-11-27) |
| Upstream version | 1.43.0 (versionCode 14300000) |

Full diff against upstream: `git diff 461379fa8d tavu`. Our branch is `tavu`; `main` stays a copy of
upstream's `main`.

When a new upstream release is merged, update this table and check every entry below against the
new upstream code.

## 1. Own app identity (installs next to the original app)

- `app/build.gradle.kts`, flavor `play`: `applicationIdSuffix = ".tavu"`, so the package of the
  variant `playProd` is `proton.android.pass.tavu`. The `namespace` is unchanged.
- `app/src/playProd/res/values/strings_tavu.xml` (new): `app_name` and `autofill_service_name` are
  "Proton Pass TAVU" (overrides upstream's strings, which are not touched).
- `app/src/playProd/res/xml/shortcuts.xml` (new): launcher shortcut with our package as target
  (upstream does the same per package, e.g. in `fdroidProd`).

## 2. Versioning

- `app/build.gradle.kts`: `tavuVersion` (own counter); `versionName` = upstream version + counter
  (`1.43.0.1`); `versionCode` = upstream code + `tavuBuildNumber` (CI run number); new BuildConfig
  field `UPSTREAM_VERSION_NAME`.
- `app/src/main/java/proton/android/pass/PassAppConfig.kt`: `versionName` (API app version, user
  agent, passkeys, telemetry) is the upstream version; new `displayVersionName` is ours.
- `pass/app-config/api/.../AppConfig.kt`: new `displayVersionName`, by default `versionName`.
- `pass/features/profile/.../ProfileViewModel.kt`, `pass/log/impl/.../LogExporterImpl.kt`: show
  `displayVersionName`.

## 3. Release signing

- `app/build.gradle.kts`: signing config `tavuRelease` from the environment variables
  `TAVU_KEYSTORE_FILE`, `TAVU_KEYSTORE_PASSWORD`, `TAVU_KEY_ALIAS`, `TAVU_KEY_PASSWORD`; without
  them `release` uses the debug keystore as upstream does.

## 4. New files

- `.github/workflows/build.yml`: builds `playProdRelease` (without the Sentry upload); pushes to
  `tavu` refresh the prerelease `latest`.
- `CLAUDE.md`, `TAVU_CHANGES.md`.

## 5. Update check

- Whenever the main screen comes to the front, the app reads the title of our GitHub release `latest`
  in the background (at most every 5 minutes). If that version is newer than the installed one, a dialog
  locks the app until it is muted for 3 hours or the app is updated; "Open download page" keeps it
  open. Errors (e.g. offline) show nothing. Only the main screen is locked.
- `app/src/main/java/.../tavu/update/TavuUpdateCheck.kt` (new, same file in all TAVU apps),
  `res/values*/strings_tavu_update.xml` (new), provider in `AndroidManifest.xml`.
- It needs a public repository and the release title "TAVU <version> (...)" that the CI writes. If
  the repository becomes private, the check finds nothing without any message.

## 6. Autofill: city of cleanly marked addresses (since 1.43.0.3)

Upstream looks for words, so it took the standard autocomplete values `address-level1` to
`address-level4` for a street because of "address". The city (`address-level2`) stayed empty.

- `pass/autofill/impl/.../heuristics/NodeExtractor.kt` (`tavuAddressLevel`): `address-level2` is the city;
  the other levels (state, districts) are not filled. Also with a prefix like "shipping". Everything
  else is detected as before.
- Test: `pass/autofill/impl/src/test/.../TavuAddressLevelTest.kt` (new).
