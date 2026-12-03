# Proton Pass TAVU

Personal fork of protonpass/android-pass. The `play` flavor (variant `playProd`) has the application ID suffix
`.tavu`, so it installs next to the original Proton Pass. Our branch is `tavu`; `main` mirrors upstream
(which also carries unreleased work; we stay on release tags).

## Changes against upstream

`TAVU_CHANGES.md` lists every difference from upstream Proton Pass (base commit, files,
what and why). Update it in the same commit as every change. Mark our code changes in upstream
files with `TAVU:` comments; keep our strings in `res/values*/strings_tavu.xml` and our
resources prefixed with `tavu_`.

## Staying close to upstream

Talip does not want this fork to drift away from the original Proton Pass. Whenever we work
on this app (new features, fixes), check now and then whether upstream has a newer release than
our base (see `TAVU_CHANGES.md`, "Upstream base"): list the release tags of
protonpass/android-pass (`gh api repos/protonpass/android-pass/tags --jq '.[].name'`).
Not on a fixed schedule and not as a background job, but as part of our sessions. If there is a
newer release, tell Talip and offer to merge it (then reset `tavuVersion` to 1, update
the base in `TAVU_CHANGES.md` and check every entry there against the new upstream code). Keep our
changes small and marked (`TAVU:`), so such merges stay easy.

## Versioning

- `appVersionName` in `app/build.gradle.kts` is the upstream Proton version. Never change it
  by hand; it changes only when a new upstream release is merged.
- `tavuVersion` in `app/build.gradle.kts` is our own counter. The app shows `<upstream>.<tavuVersion>`, e.g. `1.43.0.1`.
  Raise it by 1 with every push to `tavu` that changes the app. Reset it to 1 when a new upstream
  release is merged.
- Proton's API and the user agent get only the upstream version
  (`BuildConfig.UPSTREAM_VERSION_NAME`), because Proton knows no other versions.
- `versionCode` is `upstream versionCode + CI run number` (set by CI). Do not maintain it.

## Builds

`.github/workflows/build.yml` builds `playProdRelease` on pushes to `tavu` and PRs. Pushes to `tavu` refresh
the rolling `latest` prerelease. Release builds are signed with the keystore from the repository
secrets (`ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`,
`ANDROID_KEY_PASSWORD`); a build of `tavu` without them fails.

## Git

The working copy is owned by another Windows account; pass
`-c safe.directory=C:/Users/talip/source/repos/android-pass` to git.
Line endings in the working tree are CRLF. Never push to `upstream`.

Local builds: the Android SDK is in `C:/Users/talip/AppData/Local/Android/Sdk`, JDK 17 in
`C:/Program Files (x86)/Android/openjdk`.
