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

## 7. Autofill: German forms, house numbers, names, card expiry, new passwords (since 1.43.0.4)

Found with the TAVU autofill test page (talipv.github.io/autofill-test). All in
`pass/autofill/impl/.../heuristics/` unless noted; test: `TavuFieldDetectionTest.kt` (new).

- `FieldKeywords.kt`: German keywords (Vorname, Nachname, Straße, PLZ, Ort, Telefon, Firma,
  Benutzername, ...). Short words ("ort", "land") count only as the whole value, as "ort" is also in
  "passwort". New field type for house numbers. Matching: a value that is exactly a keyword wins;
  within the matched value the keyword that ends last wins, so "signupEmailFullName" is a full name
  (upstream: email). Otherwise upstream's order.
- `entities/FieldType.kt`: `HouseNumber`. `NodeClusterer.kt`: identity cluster with `houseNumber`.
- `mappers/IdentityMapper.kt`: with a separate house number field, "Musterweg 12" is split into
  street and number (also "12 Main Street", "Am Markt 3-5", "Hauptstr. 5a"); without one, as upstream.
  An identity with only a full name fills first and last name from it if the form asks for both
  (upstream: full name in the first name field, last name empty).
- `NodeExtractor.kt`: autocomplete "cc-exp" and the Android hint "creditCardExpirationDate" are the
  expiry date "MM/YY" (upstream: empty).
- `entities/AssistField.kt` (`isNewPassword`), `mappers/LoginMapper.kt`: a field marked as new password
  (autocomplete="new-password", registration) does not get the saved password if something else is
  filled. A new password is suggested instead (section 8).
- `debug/DebugUtils.kt`: the autofill debug dumps (Profile > Autofill troubleshooting > Advanced
  diagnostics) are saved in the app's external folder, so `adb pull` can copy them for new tests.

## 8. Autofill: "Create new password" (since 1.43.0.5)

On forms with a field for a new password, the first suggestion is "Create new password"
("Neues Passwort erstellen"). It opens upstream's "Create login" screen with a password from the
user's generator settings, the website and what the user typed as email or username. Only after the
login is saved are the page's fields filled, the new password included. So an account is never
created with a password that is not stored. The password also goes into the password history at
once, in case the login is not saved.

- `AutofillServiceManager.kt`: the suggestion (inline and menu). `PendingIntentUtils.kt`,
  `ui/autofill/AutofillActivity.kt`, `AutofillIntentExtras.kt`: the flag for it.
- `ui/autofill/AutofillActivityViewModel.kt`: generates the password once per screen and adds it to the
  history. `entities/AutofillAppState.kt`: `tavuNewPassword`, `tavuTypedLogin`.
- `ui/autofill/AutofillAppContent.kt`, `AutofillActivityGraph.kt`: start at (or after unlocking go to)
  "Create login"; closing it cancels the autofill.
- `heuristics/ItemFieldMapper.kt`, `mappers/LoginMapper.kt`: `tavuFillNewPasswords` fills the new
  password into the new-password fields.
- `res/values*/strings_tavu.xml` (new) in the autofill module; `build.gradle.kts` of the autofill module:
  dependency on the password generator.
