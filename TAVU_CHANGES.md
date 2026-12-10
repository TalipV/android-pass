# Changes against upstream Proton Pass

This file lists every place where this fork (Proton Pass TAVU) differs from the original Proton
Pass for Android. Keep it complete: every change to upstream files or new file is recorded here in
the same commit. In the code, our changes are marked with `TAVU:` comments, so `git grep -n "TAVU"`
finds them.

## Upstream base

| | |
|---|---|
| Upstream repository | https://github.com/protonpass/android-pass |
| Base tag | `1.43.0` (plus upstream `main` up to `3d036c26f`, not yet released as a tag) |
| Base commit | `3d036c26f` (2026-11-30) |
| Upstream version | 1.43.0 (versionCode 14300000) |

Full diff against upstream: `git diff 3d036c26f tavu`. Our branch is `tavu`; `main` stays a copy of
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
  locks the app until that version is skipped ("Skip this version"; the next newer release shows
  the dialog again) or installed; "Open download page" keeps it open. Errors (e.g. offline) show nothing. Only the main screen is locked.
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

- `FieldKeywords.kt`: German keywords (Vorname, Nachname, "Vor- und Nachname", Straße, PLZ, Ort,
  Telefon, Firma, Benutzername, ...). Short words ("ort", "land") count only as the whole value, as
  "ort" is also in "passwort". New field type for house numbers; a field for street and number
  together ("Straße, Hausnr.") stays a street. "PLZ / Ort" in one field is not filled (upstream: not
  filled either), "Geburtsstadt" and "Stadtteil" are no city. Matching as upstream (first type in
  list order), except that an email match inside a longer name goes to the type whose keyword
  follows it: "signupEmailFullName" is a full name (upstream: email), "emailOrPhone" stays an email.
- `entities/FieldType.kt`: `HouseNumber`. `NodeClusterer.kt`: identity cluster with `houseNumber`.
- `mappers/IdentityMapper.kt`: with a separate house number field, "Musterweg 12" is split into
  street and number (also "12 Main Street", "Am Markt 3-5", "Hauptstr. 5a"); without one, as upstream.
  A number at the start is the house number ("12 Main Street, Apt 4"); a P.O. box is not split.
  An identity with only a full name fills first and last name from it if the form asks for both
  (upstream: full name in the first name field, last name empty); "van", "de la" etc. belong to the
  last name.
- `NodeExtractor.kt`: autocomplete "cc-exp" and the Android hint "creditCardExpirationDate" are the
  expiry date "MM/YY" (upstream: empty).
- `entities/AssistField.kt` (`isNewPassword`, from autocomplete="new-password" or the Android hint
  only), `mappers/LoginMapper.kt`: on a sign-up form (two password fields) a field for a new password
  does not get the saved password if something else is filled. Login forms are filled as upstream,
  as some sites mark their login password field as new to stop browsers. A new password is offered in
  both cases (section 8).

## 8. Autofill: "Create new password" (since 1.43.0.5)

On forms with a field for a new password (not on change-password forms, which have the current
password too), the first suggestion is "Create new password" ("Neues Passwort erstellen"). It opens upstream's "Create login" screen with a password from the
user's generator settings, the website and what the user typed as email or username. Only after the
login is saved are the page's fields filled, the new password included. So an account is never
created with a password that is not stored. If "Create login" is closed without saving, the password
goes into the password history. If the password cannot be generated, the usual item list opens.

- `AutofillServiceManager.kt`: the suggestion (inline and menu). `PendingIntentUtils.kt`,
  `ui/autofill/AutofillActivity.kt`, `AutofillIntentExtras.kt`: the flag for it.
- `ui/autofill/AutofillActivityViewModel.kt`: generates the password once per screen.
  `AutofillAppViewModel.kt`: `tavuKeepInHistory`. `entities/AutofillAppState.kt`: `tavuNewPassword`,
  `tavuTypedLogin`.
- `ui/autofill/AutofillAppContent.kt`, `AutofillActivityGraph.kt`: start at (or after unlocking go to)
  "Create login"; closing it cancels the autofill (its sub-screens just close).
- Known: replacing the generated password by hand and then scanning a TOTP code puts the generated one
  back (upstream's form does that with all its start values).
- `heuristics/ItemFieldMapper.kt`, `mappers/LoginMapper.kt`: `tavuFillNewPasswords` fills the new
  password into the new-password fields.
- `res/values*/strings_tavu.xml` (new) in the autofill module; `build.gradle.kts` of the autofill module:
  dependency on the password generator.

Since 1.43.0.8 "Create new password" no longer shows "Create login": tapping it saves the login
(section 9) and fills it in; the form only opens when that fails.

## 9. Autofill: "Use my email", "Hide my email", saving without a form (since 1.43.0.8)

Like Proton's browser extension: in the email field of a login or sign-up form without a saved login
for the site, the first suggestions are "Use my email" (the default alias mailbox, filled in at once)
and "Hide my email" (shows the alias it creates, e.g. `kaufland.word123@passmail.net`). Tapping "Hide
my email" creates that alias right away and fills it in. "Create new password" saves the login
(title = host without `www.`, website, the email or username already on the page, the generated
password) right away and fills it in. Both go into the default vault and show the toast "Saved in
Proton Pass"; they are kept even if the registration is not finished (user decision).

- `tavu/TavuQuickCreator.kt` (new): preview (alias options, at most 2 s; without them the entry shows
  `kaufland.…` and "Use my email" is left out), creating the alias and the login.
  `tavu/TavuSiteName.kt` (new): title and alias prefix. `tavu/TavuAutofillModule.kt` (new): binding.
- `tavu/TavuQuickCreateNoUiActivity.kt` (new, in the manifest of the autofill module): while the vault
  is unlocked, creates and fills without any screen. Warnings for apps / unknown browsers and errors go
  on to `AutofillActivity` (`FLAG_ACTIVITY_FORWARD_RESULT`).
- `AutofillActivity`: after unlocking (or right away) `tavu/TavuQuickCreateScreen.kt` (new, a spinner)
  makes `AutofillAppViewModel.tavuQuickCreate` create the item and fill it in like a chosen item. If
  that fails, the new password opens "Create login" (section 8), the alias the item list.
- `AutofillServiceManager.kt`: the entries (inline and menu). `PendingIntentUtils.kt`,
  `AutofillIntentExtras.kt`, `AutofillActivity.kt`: `tavuNewAlias` (the suffix of the preview).
  `entities/AutofillAppState.kt`: `tavuNewAlias`, `tavuQuickCreate`; `tavuTypedLogin` also reads the
  autofill value (browsers put the input there, so the email was missing before).
- Strings `tavu_autofill_use_my_email`, `tavu_autofill_hide_my_email`, `tavu_autofill_saved`.

Since 1.43.0.9 "Create new password" is also offered on sign-up forms whose repeat field is not
marked as new (e.g. REWE: only the first field has autocomplete="new-password"). Before, the unmarked
repeat field was taken for a current password, as on a change-password form. Now a sign-up form needs
only its first password field marked as new; a change-password form has the current password first.
- `AutofillServiceManager.kt`: `tavuWantsNewPassword`.

Also since 1.43.0.9: a fourth entry "PW with options" ("PW mit Optionen") next to "New PW". It opens
"Create login" (prefilled as in section 8) with the password generator dialog on top, so length and
characters can be chosen for this one password; the login is saved with "Create login"'s button.
The entries are shorter, as the inline bar above the keyboard has little room: "My email" / "Meine
E-Mail", "Hide my email" / "E-Mail verbergen", "New PW" / "Neues PW".
- `AutofillServiceManager.kt`, `PendingIntentUtils.kt` (`getTavuPasswordOptionsPendingIntent`),
  `AutofillIntentExtras.kt`, `AutofillActivity.kt`, `AutofillActivityViewModel.kt`,
  `entities/AutofillAppState.kt`: `tavuPasswordOptions`. `AutofillAppContent.kt`: goes from the
  quick-create screen (now without history) to "Create login" and the generator.
- Strings `tavu_autofill_password_options`; shorter `tavu_autofill_new_password`,
  `tavu_autofill_use_my_email`.

Since 1.43.0.10 a login saved by "New PW" or "PW with options" is not saved a second time when the
page is sent. Android still asks to save it (on REWE as "update"), and saving opened "Create login"
again, which made a duplicate. Now the save request is dropped with the toast "Schon in Proton Pass
gespeichert" when its site and password match a login saved this way in the last hour. Kept in memory
only (site and a SHA-256 hash of the password), so it is gone when Android ends the app.
- `tavu/TavuRecentLogins.kt` (new). `AutofillAppViewModel.kt` (`getMappings`) and
  `tavu/TavuQuickCreateNoUiActivity.kt` remember the login; `AutoSaveHandler.kt` checks it.
- String `tavu_autofill_already_saved`. Test `tavu/TavuRecentLoginsTest.kt`.

Sections 7 and 8 as described since 1.43.0.6, after a review of 1.43.0.4/5 found: login forms with a
password field marked as new got no password; "the keyword that ends last" retyped combined fields
("Email or phone", "Vor- und Nachname", "Straße, Hausnr."); sub-screens of "Create login" cancelled the
whole flow; the debug dumps were moved to external storage (back in the private cache now).

## 10. App: item list, copying, aliases (since 1.43.0.11)

- Item list: the "+" is a round floating button at the bottom right instead of an entry in the
  bottom bar (which keeps Items, Pass Monitor, Profile). Not shown in the trash, in "see all pinned"
  and while items are selected. It opens the usual choice of item type.
  `compose-components/.../bottombar/PassHomeBottomBar.kt`, `features/home/.../HomeContent.kt`.
- Item list: the item types (All, Login, Alias, ...) are always shown above the list, not only while
  searching, and no longer hidden when the list is scrolled. `HomeContent.kt`.
- Item list: no "..." menu (show / sort by / reset filters) next to the search field, which now
  reaches the right edge. Sorting keeps its own button above the list. `HomeContent.kt`
  (`HomeTopBarActions`).
- Login create / edit: a copy button next to the "x" of the password field while the password is
  shown, e.g. for a generated password before the login is saved. Copied through Pass's clipboard
  manager (marked sensitive, cleared as set in the settings), with the toast "Kopiert".
  `features/item-create/.../common/PasswordInput.kt`, `tavu/TavuCopy.kt` (new).
- Alias create: tapping "You are about to create" copies the alias. `alias/AliasToBeCreated.kt`.
- Alias create / edit: no "Forward to" when there is only one mailbox (the alias forwards to it
  anyway). `alias/AliasOptionsUiModel.kt` (`tavuHidesMailboxes`), `alias/AliasItemForm.kt`,
  `alias/bottomsheet/CreateAliasBottomSheetContent.kt`.
- Strings `tavu_copied`, `tavu_copy` (item-create).
- Search results (since 1.43.0.12): titles, emails, usernames, websites, alias addresses, card
  holders and identity names are shown whole with the match in bold. Upstream cut them to 10
  characters around the match ("...e Custom: Signing"), and the login icon took its letters from that
  ("...N"). Notes and custom fields are still cut. `compose-components/.../item/ItemRowTextExt.kt`
  (`tavuHighlightFull`), the rows in `item/*Row.kt`; test `TavuHighlightFullTest.kt`.
- Duplicating an item (since 1.43.0.12): the copy is filled from the original only once. The screen
  filled it again whenever it came back (e.g. after adding an attachment), which reset every edit.
  `duplicateContents` in `CreateLoginViewModel.kt`, `CreateNoteViewModel.kt`,
  `CreateCreditCardViewModel.kt`, `CreateIdentityViewModel.kt`, `CreateCustomItemViewModel.kt`
  (`tavuHasDuplicated`).
- Item list (since 1.43.0.13): the top bar always stays collapsed, with the search field in the first
  row next to the drawer icon. Upstream expanded it when the list was pulled down at the top, which
  moved the search field to a second row under a title such as "All items". `HomeContent.kt` (no
  nested scroll into the bar), `compose-components/.../topbar/CollapsibleSearchTopBar.kt`
  (`tavuAlwaysCollapsed`).

## 11. Inactive items (since 1.43.0.14)

An item can be marked as inactive: it is never suggested when filling in (inline suggestions and the
autofill dropdown, for logins, credit cards and identities), but it stays a normal item in the app
(list, search, copying). When filling in, "Search in Proton Pass" still finds it.
- The mark is a text custom field `TAVU-Inaktiv` = `ja` in the item (identities: in the personal
  details). It is part of the encrypted contents, so it syncs to every device; Proton's own apps and
  the browser extension show it as a normal field (and still suggest the item).
- `pass/domain/.../TavuInactive.kt` (new): `isInactive`, `withInactive`, `isMarker`, `canBeInactive`.
- Autofill: `pass/data/impl/.../usecases/GetSuggestedAutofillItemsImpl.kt` leaves inactive items out.
- Item "..." menu: "Mark as inactive (never suggest)" / "Mark as active again" (only with edit
  rights); saves the item with or without the field. Since 1.43.0.15 the menu closes and a toast
  confirms at once; saving runs in the background (`item-details/.../tavu/TavuBackgroundAction.kt`,
  new) and only a failure shows a dialog that must be confirmed (`.../tavu/TavuErrorDialogActivity.kt`,
  new, registered in `item-details/src/main/AndroidManifest.xml`). `item-details/.../detailmenu/`
  `ItemDetailsMenuState.kt`, `ItemDetailsMenuViewModel.kt` (`onTavuSetInactive`),
  `ItemDetailsMenuEvent.kt`, `ui/ItemDetailsMenuContent.kt`,
  `ui/ItemDetailsMenuBottomSheet.kt`, `ui/ItemDetailsMenuUiEvent.kt`, `ui/TavuInactiveMenuItem.kt`
  (new), strings `item-details/src/main/res/values*/strings_tavu.xml` (new).
- Item details do not show the field (`PassItemDetailCustomFieldsSection.kt`,
  `PassItemDetailsCustomFieldRow.kt`); the edit screens do, so deleting it there makes the item active.
- Item list: inactive items are faded with "· Inactive" after the title (`ActionableItemRow.kt`,
  strings `compose-components/impl/src/main/res/values*/strings_tavu.xml`, new).

## Merge note (1.43.0.16, fix in .17)

Merged upstream `main` (12 commits after 1.43.0, among them the fix "never fill login credentials
into fields from another origin"). Conflict in `AssistField.kt` and `NodeExtractor.kt`: upstream's new
`origin` field and our `isNewPassword` both stay.
`app/build.gradle.kts` (end of file): upstream's `cucumberDryRunJvm` needs the variant
`devBlackDebugAndroidTest`, which does not exist in our build and made Gradle configuration fail; the
task is now registered only when that compile task exists (marked `TAVU:`).
