<p align="center"><picture id="bcm-logo"><source media="(prefers-color-scheme: dark)" srcset="branding/bookcovermatcher.svg"><source media="(prefers-color-scheme: light)" srcset="branding/bookcovermatcher-white.svg"><img src="branding/bookcovermatcher.svg" width="92" height="92" alt="BCM open book with a single rose glint"></picture></p>

<h1 align="center">BCM</h1>

<p align="center"><strong>Match a cover photo to a row in your Excel workbook.</strong></p>

<p align="center">
  <a href="CHANGELOG.md"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/badges/version.svg"><source media="(prefers-color-scheme: light)" srcset="docs/badges/version.svg"><img src="https://img.shields.io/badge/source-3.0.0--dev.18-563545?style=flat&amp;labelColor=80435c" alt="Source 3.0.0-dev.18"></picture></a>
  <a href="#editions"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/badges/feature.svg"><source media="(prefers-color-scheme: light)" srcset="docs/badges/feature.svg"><img src="https://img.shields.io/badge/Edition-Google_Play-fcdde6?style=flat&amp;labelColor=80435c" alt="Edition Google Play"></picture></a>
  <a href="#quick-start"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/badges/platform.svg"><source media="(prefers-color-scheme: light)" srcset="docs/badges/platform.svg"><img src="https://img.shields.io/badge/Android-fff1dc?style=flat&amp;labelColor=80435c" alt="Android"></picture></a>
</p>

<p align="center"><a href="https://github.com/PoloTheFirst/BCM/releases/tag/v2.7.0"><strong>Latest v2.7.0</strong></a> · <a href="https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.17"><strong>Preview v3.0.0-dev.17</strong></a> · Stable 3.0.0 is unreleased · <a href="#quick-start">Quick start</a> · <a href="docs/README.md">Guides</a></p>

<p align="center">Pronounce BCM <strong>/ˈbek.əm/</strong>, like Beckham in British English.</p>

## Features

### Try the development build

**Local development v3.0.0-dev.18 (unreleased).** Tap an underlined title in **Catalogue → Cards** to check its website. A confirmed Drive or OneDrive record update can show its sync status immediately. [Local changes](CHANGELOG.md)

Open **Google Drive → Google Picker**, select one Excel workbook and tap **Insert**. For OneDrive, choose **OneDrive**. **Choose file** opens Android Files. Check the source above the workbook name in **Saved**, especially if two copies share a name. A pin adds a shortcut. To open a workbook automatically, open the correct copy on Home and enable **Open on launch**. [Check the Drive link and try a record without saving](docs/guides/USER_GUIDE.md#update-a-linked-catalogue).

Tap **Choose image** to check the corners of a photo or **Camera** to capture a new cover. Use **Add record** for a new row or **Edit existing** for an existing one. On long forms, **Unfilled** keeps blank fields together. Review checks the proposed change against the local workbook. Choose **Keep editing** to return without updating the original. **Clear cover and results** keeps the workbook active.

If BCM cannot confirm an update, check the original for the proposed row before trying again. Look in **Saved workbooks** for the copy named in the warning. If BCM could not keep a copy, save one before closing the form.

If an Excel Table has data directly below it, check the listed cells before selecting **Include these rows in the table**. BCM can include up to eight rows and 32 plain cells, then add your record in the first empty row without moving existing cells.

Use **Read cover text** for on-device PaddleOCR or explicitly send a cover to Google for text. The standard edition keeps workbook matching separate from Plus discovery.

Compare **Scan desk**, **Workbook first** and **Step by step** under **More → Workspace layout** in every build. **More → Author** includes offline badges. [Walk through the new controls](docs/guides/USER_GUIDE.md#home)

<table>

<tr>
<td width="50%" valign="middle">

### Choose a workbook

In this Android preview, open an Excel file from **Google Drive**, **OneDrive**, **Android Files** or **Saved workbooks**. You can do this before setting up the image model.

[Link a workbook →](docs/guides/USER_GUIDE.md#google-drive-file-selection)

</td>
<td width="50%" align="center" valign="middle">

<a href="docs/ui/setup-light.png"><img src="docs/ui/setup-light.png" alt="Phone setup in the light theme" width="185"></a>

</td>
</tr>

<tr>
<td width="50%" valign="middle">

### Choose a build

The Google Play edition has a separate distribution policy. Check the package before switching from Plus.

[Edition guide →](docs/guides/DISTRIBUTION_VARIANTS.md)

</td>
<td width="50%" align="center" valign="middle">

<a href="docs/ui/setup-dark.png"><img src="docs/ui/setup-dark.png" alt="Setup on a wide Android display" width="100%"></a>

</td>
</tr>
</table>

<sub>Android setup previews from the v3 series. The stable download is v2.7.0.</sub>

## Editions

BCM uses a white tile in light mode and dark plum in dark mode. Look for one rose glint on the right page. BCM Plus adds gilt edges, a gold ribbon and a second star.

[Stable v2.7.0](https://github.com/PoloTheFirst/BCM/releases/tag/v2.7.0) · [BCM and BCM Plus preview v3.0.0-dev.17](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.17)

The two editions use the same Android app ID. Back up your data before switching. A v3 preview may have a higher version code than the stable APK.

## Quick start

1. Back up your library and check your installed build before choosing an APK.
2. Open a workbook with cover images and check that the expected rows appear. In dev.11, choose **Google Drive → Google Picker** for a single Drive workbook or **Android Files** for a document link.
3. Choose a cover photo, inspect the closest matches and bookmark the correct row.

Keep a backup before editing. In dev.11, you can [save a separate copy or review a linked update](docs/guides/USER_GUIDE.md#update-a-linked-catalogue). Confirming an update sends the whole workbook to its provider.

If Android rejects an update, keep the installed app and its data. Check the signer and version code before switching editions.

## Documentation

[Install or update](docs/guides/INSTALL.md) · [Documentation](docs/README.md) · [Release guide](docs/STATUS.md) · [Working notes](CHANGELOG.md)

## Reference

<details>
<summary>Development prereleases</summary>

### Development prereleases

**v3.0.0-dev.17** shows which Excel title cell will open the selected source. If you close the Google account chooser during an update, the draft stays available for another review. [Preview notes and downloads](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.17).

**v3.0.0-dev.14** links each APK to its own annotated source tag. In BCM Plus, pick a cover in All or Images to review its source and suggested title. Check Google’s saved SafeSearch choice inside Lens. [Preview notes and downloads](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.14).

**v3.0.0-dev.13** adds a separate choice of picture or source page in BCM Plus. Both editions include a check for the exact release source and APK. [Preview notes and downloads](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.13).

**v3.0.0-dev.12** lets you return to the saved row, choose another photo or start the camera after a verified add. Plus checks for product links as you scroll. [Preview notes and downloads](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.12).

**v3.0.0-dev.11** adds linked Excel updates, per-file Google Picker and optional in-app Lens results in Plus. [Review the preview and its limitations](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.11).

**v3.0.0-dev.9** applies the selected accent to both editions’ book icons. Both APKs use Android build **2999909**. [Preview downloads](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.9) · [Build history](docs/reference/RELEASE_INDEX.md)

**v3.0.0-dev.8** puts workbook comments and images on Home, clarifies Chrome Lens language settings, and opens the Author README expanded. Its original APKs carry code **234** and its historical rebuilds carry **2999908**. [Release notes and downloads](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.8)

**v3.0.0-dev.7 (233)** fixes a stale full-color launcher icon after the phone switches between light and dark. The home-screen shortcut keeps its original launch target in both editions. [BCM](https://github.com/PoloTheFirst/BCM/releases/download/v3.0.0-dev.7/BCM-v3.0.0-dev.7.apk) · [BCM Plus](https://github.com/PoloTheFirst/BCM/releases/download/v3.0.0-dev.7/BCM-Plus-v3.0.0-dev.7.apk)

**v3.0.0-dev.6 (232)** adds phone colors and a custom accent hue in both editions. Open **More → Display** to try them. The default is the Sophie palette from Polo’s Atelier. [BCM](https://github.com/PoloTheFirst/BCM/releases/download/v3.0.0-dev.6/BCM-v3.0.0-dev.6.apk) · [BCM Plus](https://github.com/PoloTheFirst/BCM/releases/download/v3.0.0-dev.6/BCM-Plus-v3.0.0-dev.6.apk)

**v3.0.0-dev.5 (231)** updates the matching button, Online result actions and release APK names. Download either signed edition. [BCM](https://github.com/PoloTheFirst/BCM/releases/download/v3.0.0-dev.5/BCM-v3.0.0-dev.5.apk) · [BCM Plus](https://github.com/PoloTheFirst/BCM/releases/download/v3.0.0-dev.5/BCM-Plus-v3.0.0-dev.5.apk)

**3.0.0-dev.4 (230)** is a version-only update to the standard Play edition. The same GitHub release also offers an explicit APK with bundled plugins. Choose the filename starting with `BCM-Plus-` for that edition. Both carry forward the dev.3 open-book logo. The light mark pairs rose-outlined blush and ivory pages with a cream tile. The dark mark pairs blush and ivory pages with a rose tile. On the standard Play build, **Plugins** opens an empty host showing **Import plugin** and **No imported plugins**. The built-in OCR choices are on-device PaddleOCR and opt-in Chrome Lens. Workbooks, wishlist entries and bookmarks use the same storage as v2.7.0.

Open **More → Display** to follow the phone’s light/dark setting or choose Light or Dark. The app and scanner controls share your selected palette in either mode.

Development releases are available on GitHub. [v3.0.0-dev.4 (230)](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.4) · [v3.0.0-dev.3 (229)](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.3) · [v3.0.0-dev.2 (228)](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.2) · [v3.0.0-dev.1 (227)](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.1)

The current stable APK is **v2.7.0** from `google_play`. The original build used **226**. The rebuilt APK on GitHub uses **2070000**. [Stable release](https://github.com/PoloTheFirst/BCM/releases/tag/v2.7.0) · [Distribution guide](docs/guides/DISTRIBUTION_VARIANTS.md)

</details>

<details>
<summary>Quick Commands</summary>

### Quick Commands

From this Android checkout, print the configured version, check the documentation and run the locked host OCR tests:

```sh
python3 tools/android_version.py
python3 tools/docs/manage.py check
cargo test --locked --manifest-path native/ocr/Cargo.toml
```

For the BCM JVM suite, run `bash gradlew :app:testPlayDebugUnitTest` with the Android development environment described in the [installation guide](docs/guides/INSTALL.md). [Build and recovery](docs/OPERATIONS.md)

</details>

<details>
<summary>Licensing and policies</summary>

### Licensing and policies

Project-owned code is **GPL-3.0-or-later**. Third-party components retain their own terms; see [LICENSE](LICENSE), [NOTICE](NOTICE) and [third-party notices](THIRD_PARTY_NOTICES.md). The [Privacy Policy](PRIVACY_POLICY.md) and [Terms and Conditions](TERMS_AND_CONDITIONS.md) remain canonical root files because Gradle copies them into the APK. Generated license assets must not be edited as separate policy sources.

The companion app page is [BookCoverMatcher on Polo's Atelier](https://blog.p2nd.online/apps/bookcover-matcher/). Website versions and policy revisions are independent of Android version codes. The [changelog](CHANGELOG.md) retains the owner's single-current-release format; this documentation migration does not publish a new release.

</details>
