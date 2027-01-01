<h1 align="center">BCM Plus · Release guide</h1>

<p align="center"><a href="../README.md">Home</a> · <a href="README.md">Guides</a> · <a href="VERSIONS.md">Versions</a> · <a href="FILE_INDEX.md">Files</a></p>

[GitHub Latest · v2.7.0](https://github.com/PoloTheFirst/BCM/releases/tag/v2.7.0) · [Source 3.0.0-dev.21](../README.md)

## v2.7.0

The stable BCM release adds workbook sources and optional Lens OCR. [v3.0.0-dev.21](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.21) previews the unreleased 3.0.0 series. BCM and BCM Plus share one Android app ID. Choose one edition.

[Release notes and downloads](https://github.com/PoloTheFirst/BCM/releases/tag/v2.7.0) · [Tagged files](https://github.com/PoloTheFirst/BCM/tree/v2.7.0) · [Commit `c4ee32e4`](https://github.com/PoloTheFirst/BCM/commit/c4ee32e4b88197b985a2225fad85ffa70c3f16ee)

## Getting started

1. Back up your library and check your installed build before choosing an APK.
2. Open a workbook with cover images and check that the expected rows appear.
3. Choose a cover photo, inspect the closest matches and bookmark the correct row.

If Android rejects an update, keep the installed app and its data. Check the signer and version code before switching editions.

Source **3.0.0-dev.21** · Build **2999921**

Unreleased source changes are tracked separately from GitHub Latest. Use the tagged files above to reproduce v2.7.0.

## Downloads

| Attached file | Bytes |
| --- | ---: |
| [`bookcovermatcher-v2.7.0-code2070000.apk`](https://github.com/PoloTheFirst/BCM/releases/download/v2.7.0/bookcovermatcher-v2.7.0-code2070000.apk) | 337,658,048 |
| [`bookcovermatcher-v2.7.0.apk`](https://github.com/PoloTheFirst/BCM/releases/download/v2.7.0/bookcovermatcher-v2.7.0.apk) | 337,658,048 |

## Project records

[Working notes](../CHANGELOG.md) · [Version history](VERSIONS.md)

<details>
<summary>Earlier reviews, test scope and outstanding work</summary>

Facts reviewed: 2027-01-01 (Asia/Hong_Kong).

### Working version

Android 3.0.0-dev.21 (2999921) is a development preview. Stable 3.0.0 is unreleased. Both editions keep the complete web address when Excel stores a title link and its page section separately. BCM Plus recognizes more Lens cards and skips conflicting captions. Unit tests and 38 Android emulator tests passed with simulated responses. Live provider tests on dev.21 remain open.

### Current Android work

Three workspace layouts, four-edge capture and crop review, optional OCR, author artwork and offline badges. Add or edit an Excel row, review changes and update a linked workbook through Google Picker, personal OneDrive or a writable Android Files document. Choose file and Open Android Files share one document-linking flow. Google Picker uses per-file access. Picker omits optional filters and validates one Excel workbook on return. Excel import accepts prefixed sheet elements. OneDrive checks the workbook before and after a single conditional upload. AppAuth handles OneDrive only. Excel Tables can include up to eight existing rows and 32 plain cells after review and approval, then grow to the first empty row without moving cells. Plus offers Pick result, Page links and Google SafeSearch settings in Lens. It lists matching product links and opens exact product links in a draft. Enabled, selected catalogues can fill a record from an exact product link. External apps return links through Share or Paste. Browser links remain available for incomplete results. Home can reopen a chosen saved workbook on launch. The form can show unfilled fields. Review checks the proposed changes in memory before any provider authorization for the update. The chooser and review identify saved copies by date and size. If a write cannot be confirmed, BCM tries to keep an independent local copy and blocks resubmission from that draft. Store IDs and ISBNs stay separate. After adding a row, choose whether to view it, pick another image or start the camera. The next cover stays on the verified worksheet during the session. The live provider checks remain separate from the offline tests. BCM Plus can use Google’s own image tab, check the SafeSearch choice after a change and resolve selected Google links. A picked card with one landing page can suggest its caption in the form. BCM can separate quoted BOOTH, minne and Creema titles from seller names and shows the source website for review when the sheet lacks an editable URL column. Verified product details take priority. The workbook still requires confirmation. Saved copies are labelled until opened. A restored launcher task can reopen the selected workbook. BCM Plus can check the selected public product page when a Lens title is missing. For new records without an editable URL field, both editions save the source as an Excel hyperlink on the editable title.

### Verified dev.20 downloads

The shared release contains both APKs. The bundled receipt identifies this edition’s source tag, commit and download hash. Stable Latest remains v2.7.0.

### Verified dev.17 downloads

The archived dev.17 receipts and hashes are listed in the release index.

### Verified dev.13 downloads

The shared v3.0.0-dev.13 preview links the Plus build from the Standard tag. Both downloads matched their signed APKs. The archived receipts identify dev.13. Starting with dev.14, the separate annotated Plus source tag must agree with the commit linked from the release notes. Both APKs share one prerelease. Stable Latest remains v2.7.0.

### Verified dev.12 downloads

GitHub Latest remains v2.7.0. BCM and BCM Plus share prerelease v3.0.0-dev.12. Its annotated tag identifies the Standard commit. The release notes identify the Plus commit. Both public APK downloads matched their signed build hashes. See the release index for both source links and digests.

### Earlier snapshot · Configured Android baseline

Local v2.7.0/226. Regenerated owner-signed APK SHA-256 `725d4d24d2e3731fca09385daf0bc71d5c5cb41cf1259089ed5e56788a4b9515` packages privacy2026-11-17.2/terms2026-11-17.1 and passes isolated API36 emulator launch/policy/navigation smoke checks; signature/native alignment verified. Latest artifact not installed on Vivo. Publication gates remain.

### Earlier snapshot · Authentication checkpoint

Google and Microsoft AppAuth browser sign-in, profile lookup and account labels were verified live on the emulator in the workbook-source-ui task. Tokens remain memory-only. verifyAuthPublicationEligibility remains deliberately failing; expiry/revocation, persistence, cross-account and physical-device publication gates remain open.

### Earlier snapshot · Website and private coordination

Website PR5 merged at f000ed3432bd7eac0133c76961e7351244d694b1; owner reports completed LXC deployment, archive SHA-256 `d23bb743cbb0f4dd96aae3b483065910cc17f683a29be345bdd20ba1608d0c86`. Later fresh Chrome plain-URL checks returned HTTP200 with privacy2026-11-17.2/Limited Use and terms2026-11-17.1, effective17November2026; earlier cache discrepancy was not reproduced. Both canonical policies are now packaged in the regenerated signed APK. This does not release Android or establish Google approval.

### Earlier snapshot · Version conflicts

v2.5.0-dev.2 prompt title targets stable v2.4.0. v2.6.0-stable-2 contains a superseded 2.6.1 proposal. Historical codes 213/214/215 belong to distinct 2.4.0 checkpoints; filenames alone are insufficient.

### Earlier snapshot · Git checkpoint for workbook UI implementation

14 November 2026: online_improvement at eed8f60236873822a9ac4af67671f7ec64f50c7c remains unchanged. Extensive pre-existing tracked/untracked changes were preserved; this task adds local source/tests/docs without staging, committing or publishing.

### Earlier snapshot · Workbook source UI and navigation implementation

Owner approved the dev.2 prompt. Local implementation adds source account/status/location, explicit re-linking and account labels; Use it now opens the viewer and Rescan targets its entry. JVM 1429 passed/16 skipped, debug app/test build and lint passed; emulator navigation/grant tests passed. See the development workbook-source-ui report for final artifact and live/device limits. That checkpoint used privacy2026-11-14.1; subsequent approved website publication is described above. Android publication remains gated. Both provider sign-ins/profile labels also passed live on the final APK; this does not establish expiry/revocation or production approval.

### Earlier snapshot · Policy reader layout correction (17 November 2026)

The owner accepts the current reader layout as intended design. No outstanding layout defect is tracked and no layout entry is included in the current changelog.

### Earlier snapshot · Dev.2 closeout

Historical v2.7.0-dev.2.md and v2.7.0-dev.2-ag.md are preserved; the release dev2-closeout report supplies the final scope reconciliation. Source/documentation push targets online_improvement only. No binary release or Console action authorized in this checkpoint.

### Earlier snapshot · Stable prompt preparation after dev.2 push

Owner approved execution. App Website implemented and verified on emulator/Vivo. Policy applicability updated to 2026-11-17.1. Stable changes remain local after pushed dev.2 checkpoint9a5318b; no stable release/Play preparation.

### Earlier snapshot · OAuth review and Play preparation (18 November 2026)

Owner reports Google OAuth verification submitted and under review; approval is not established. Owner now authorizes private Play preparation while waiting, superseding the earlier sequencing instruction to defer all preparation. Private listing, declaration/access drafts, branding/screenshot candidates and a testing plan are prepared for2.7.0/code226. Owner approves18+ targeting and preserving existing-install signing compatibility. Current provider configurations and publication guard are unchanged; no Play upload or submission occurred. Exact Console/account/country choices and final distribution review remain open.

### Earlier snapshot · Public website access recheck (18 November 2026)

Fresh automated requests to the app homepage, privacy, terms and support returned HTTP403; the web tool also could not fetch them. Earlier17November browser200 evidence remains historical. This does not establish browser outage; signed-out reviewer/browser accessibility needs rechecking before Play submission.

### Earlier snapshot · Play and GitHub distribution split (18 November 2026)

Implemented locally on google_play from 9a5318b, preserving pre-existing changes. GitHub retains every provider; Play excludes catalogue discovery/shortcuts/adapters, retains SauceNAO/IQDB and uses on-device OCR plus neutral bookmark examples. Existing catalogue records remain stored but unavailable in Play. Both use com.bookcovermatcher, 2.7.0/code226 and the original signing setup. GitHub 1430 JVM tests passed/16 skipped, Play1321/12; both debug/release and instrumentation APK builds passed, lint zero errors/58 warnings each. New release APKs are unsigned; the previous owner-signed APK is unchanged. No installation, data mutation, commit, push or upload. Reverse-image content and existing publication gates remain unresolved; device execution and signed cross-edition updates remain unverified.

### Earlier snapshot · Play emulator launch recovery (18 November 2026)

BCM_API36_CachyOS was offline. A data-preserving cold boot succeeded. Its installed BCM uses the local debug certificate, unlike the newly owner-signed release APKs in app/play/release and app/github/release. After verifying certificate compatibility, installed app-play-debug.apk with adb install -r; launch returned Status:ok, Play More help rendered, no crash recorded and first-install date remained16November2026. No uninstall/data clear, workbook/cloud changes or publication. This establishes a debug update/launch smoke check only, not signed release cross-edition data-retention verification. See the distribution guide for Android Studio playDebug instructions.

### Earlier snapshot · Shared Plugins tab (18 November 2026)

Added Plugins immediately after More in both 2.7.0/code226 editions, using a project-owned puzzle vector and an informational no-plugins-available page. No loader, download, installation, provider migration or provider configuration change was implemented. All63 provider/edition source files match the pre-task hashes. Both debug APK builds and lint passed (zero errors,58 warnings each); source licensing check passed. API36 emulator verified five-tab order, Plugins content and More/Plugins return navigation for GitHub and Play using certificate-matching install-r updates. No uninstall, data clear, workbook/cloud operations, commit, push or publication; emulator left on Play. Implementation remains local in shared sources on google_play; no other branch was rewritten.

### Earlier snapshot · Source checkpoint and next development branch (18 November 2026)

Owner authorized committing and pushing the reviewed v2.7.0 source checkpoint to google_play, then continuing on feature/plugin-framework. This checkpoint includes the pending stable baseline, separate distribution variants and shared Plugins placeholder. Main must remain unchanged; no tags, hosted releases, binary uploads or Google submissions are authorized. Downloadable plugins remain deferred. Local IDE settings, generated APK metadata, build artifacts and untracked QA logs are excluded from the source commit.

### Earlier snapshot · Play plugin host (24 November 2026)

On the google_play branch, Plugins → Import plugin opens the Android file picker for a local .bcmplugin descriptor. The v2.7.0 Play debug and release builds register zero plugins. Neither DLsite nor Plugin Marketplace can be imported or restored from an earlier edition. SauceNAO and IQDB remain available through the existing reverse-image controls. On BCM_API36_CachyOS, playDebug 2.7.0/226 launched after an in-place update. The Plugins tab displayed “Import plugin” and “No imported plugins”, with zero switches and no DLsite or marketplace card.

### Earlier snapshot · OCR and reverse-image distribution (24 November 2026)

Chrome Lens OCR is built into Play as an explicit engine selection alongside on-device PaddleOCR. Play excludes the SauceNAO and IQDB clients, key controls, browser handoff and paste UI. The standalone GitHub Reverse Image Discovery plugin activates these workflows together. Existing workbook and bookmark storage is preserved. API 36 instrumentation verified the Play Lens bridge loads and the standalone plugin exposes both providers only while enabled. Play APK bytecode was checked for the provider clients, key store and provider URLs. The Play debug APK was installed as an update on BCM_API36_CachyOS. Its Plugins tab displayed “Import plugin” and “No imported plugins”, with zero switches. The first-install date was preserved.

### Earlier snapshot · Standard GitHub edition (24 November 2026)

The owner selected the Play edition on google_play as the standard GitHub APK for v2.7.0/code 226. The release build passed native and ZIP alignment checks; the Play JVM suite passed 1,271 tests with 12 skipped. Google Play submission is a separate action. The AppAuth publication check and the outstanding licensing and lifecycle review items remain recorded.

### Earlier snapshot · GitHub publication of v2.7.0 (24 November 2026)

Published as Latest from google_play at 261d9da, code 226. Verified the public release body, tag and signed APK digest (6b509f5ce337a7d654464da16eebcc38496e9b18c22617384fc7cbe5471f2b4e). Google Play submission is separate.

### Earlier snapshot · Material 3 Expressive development build

Local 3.0.0-dev.1 / 227 implements the approved Material 3 Expressive refresh. More → Display offers Follow system, Light and Dark across editions. API 36 checked the Play upgrade and empty plugin host. API 26 checked offline explicit defaults, pause, removals and cross-edition data retention. The development report records exact build results and limitations. The published standard release remains v2.7.0 / 226.

### Earlier snapshot · Plugin framework plan (18 November 2026)

Prepared a draft plan on feature/plugin-framework based on pushed google_play commit c2141f4. Proposed scope: bundled Kotlin module contract/registry, independent persisted toggles, StateFlow-driven immediate activation/deactivation and a debug-only local demo. Existing providers/storage/signing remain unchanged; production has no real plugins yet. .kt is implementation source and .aar a build-time Android library; .bcmplugin is only a possible later data-package extension, not a chosen executable import format. Implementation awaits approval. No app code change, build, device operation, commit, push or publication in this planning task.

### Earlier snapshot · Bundled plugin framework implementation

Approved and implemented locally on feature/plugin-framework for 2.7.0/226. Both debug editions offer a live Demo card switch and persist choices in an independent store. Release APKs exclude the demo and have empty registries. Both debug/release builds, debug unit suites, lint and API36 live-toggle/restart checks passed. The app retains its signing configuration, workbook data model and provider inventories. See the plugin-framework implementation report and bundled plugin developer guide.

### Earlier snapshot · DLsite plugin planning

Prepared a local GitHub-only DLsite catalogue plugin plan for review on feature/plugin-framework at 1b3dbee. It covers immediate switching, legacy selection migration, cancellation, cache invalidation, saved records and Play separation. Current runtime behavior remains at the bundled framework checkpoint.

### Earlier snapshot · Manual plugin imports and GitHub DLsite

Local 2.7.0/226 on plugin/dlsite accepts data-only .bcmplugin files for bundled implementations. Fresh installs start off. On first import explicit legacy choices carry over. DLsite is available in GitHub debug/release. Emulator manual import, live toggling, restart persistence and isolated routing/upgrade instrumentation passed.

### Earlier snapshot · Live DLsite catalogue verification

On 18 November 2026 the GitHub 2.7.0 (226) debug build on the API 36 emulator returned five live DLsite results for COMIC. The imported DLsite plugin was enabled in Plugins. Online services were on and general-book sources were switched off during the search. Search selected platforms displayed “5 result(s) shown · max 5 · DLsite”. The installed APK matched the local GitHub debug APK (SHA-256 4fcd93855c3100148ce3738b62e413e02b6d6260571f088e1046a8fd6349053c). After testing, general-book sources were restored to on and the imported DLsite plugin to off.

### Earlier snapshot · Four platform plugin groups proposed for review

Revision 2 of the DLsite working prompt awaits owner review. Proposed Platforms order is ordinary library fetch (0), DLsite fetch (1), doujin shop shortcuts (2) and explicit database shortcuts (3). Provider implementations stay on plugin branches. A separate GitHub-only descriptor marketplace is a recommendation. The working prompt flags the existing MyAnimeList .net destination and the proposed handling of Doujinshi.info.

### Earlier snapshot · Indexed GitHub platform group branches

Approved for local development on four independent plugin branches. Fixed order is ordinary libraries (0), DLsite (1), doujin shop shortcuts (2), explicit database shortcuts (3), then the ungrouped Doujinshi.info shortcut. MyAnimeList uses myanimelist.net. The marketplace is deferred.

### Earlier snapshot · Indexed platform migration verified locally

Four independent branches supply the GitHub groups at indices 0–3. A combined API 36 emulator build displayed the approved eleven-platform sequence after manual imports and reverse-order activation. GitHub and Play debug/release builds and unit suites passed; Play rejected the four descriptors. The versioned platform-plugin-groups report records branch and artifact evidence.

### Earlier snapshot · Plugin branches on GitHub and marketplace prompt review

Verified four GitHub branch tips with their plugin documentation: ordinary-library-fetch 2871b4a, dlsite-fetch 3b38b2f, doujin-shop-shortcut 33c1e8f and explicit-database-shortcut b0bc3c3. The remote main, google_play and feature/plugin-framework refs retained their pre-push revisions. Owner approved the GitHub-only marketplace direction and requested working prompt revision 3 for review before implementation.

### Earlier snapshot · Optional GitHub plugin marketplace

Android 2.7.0 (226) on plugin/plugin-marketplace includes a manually imported marketplace and all four platform groups. Saving a pinned descriptor and importing it are separate user actions. Isolated API 36 testing covered real saving, cancellation, offline failure, independent switches, restart and a build missing a group. Both editions built and Play rejected the marketplace descriptor. See the versioned plugin-marketplace report.

### Earlier snapshot · Marketplace provider lifecycle

Revision 4 on plugin/plugin-marketplace replaces the earlier save-and-import flow. Enabling the marketplace fetches its missing GitHub descriptors. The four group switches, including DLsite-fetch, live under the parent. Switching off pauses groups without losing their selections. A removed group requires explicit download to return. On BCM_API36_CachyOS the updated GitHub APK fetched the missing groups, displayed DLsite-fetch as checked and inactive while its parent was off, and preserved all four switch positions after re-enabling. Two isolated Android lifecycle tests passed, including removal/re-download, offline retry, process restoration and late fetch cancellation. GitHub and Play debug/release builds, debug unit tests and lint completed.

### Earlier snapshot · Marketplace layout and discovery plugins

Marketplace revision 5 uses compact, spaced cards and title-case names. Ordinary Library Fetch, DLsite Fetch, Doujin Shop Shortcuts and Explicit Database Shortcuts own the platform lists; Doujinshi.info belongs to the explicit group. The fifth GitHub plugin, Reverse Image Discovery, activates SauceNAO and IQDB. Play retains its existing reverse-image features. Verified all five installed cards on the API 36 emulator. Seven GitHub instrumentation tests passed, including checks for revoking the Doujinshi.info link and clearing temporary IQDB results. One isolated Play test confirmed its two built-in reverse-image providers.

### Earlier snapshot · Catalogue setup and plugin ordering

On the GitHub marketplace branch, an empty catalogue offers Open Plugins. The Plugins tab has instructions for the marketplace and compatible custom descriptors. Group display order uses the numeric index, then stable plugin ID for ties. A shortcut-only selection keeps the query and browser actions. The API 36 emulator opened the Plugins tab from the empty catalogue notice and displayed both tutorials. Both debug editions built, their debug unit suites passed, and the platform-groups device test passed. The import tutorial identifies marketplace.bcmplugin as the marketplace setup file and gives the path from the bottom Plugins tab to Documents/BookCoverMatcher/Plugins in shared storage. The plugin picker requests this initial folder and allows selecting files elsewhere.

### Earlier snapshot · BCM scanner development build

Local 3.0.0-dev.2 / 228 displays BCM and uses Sophie-themed Material 3 Expressive scanner controls. The Play debug update preserved the synthetic workbook, saved source and wishlist on the API 36 emulator. Both editions retain com.bookcovermatcher. See the dev.2 scanner report for build and device evidence.

### Earlier snapshot · BCM open-book logo

Version 3.0.0-dev.3 / 229 introduces the Material 3 Expressive book mark with a cream daytime tile, deep rose nighttime tile and opt-in launcher monochrome. The Android name and package remain BCM and com.bookcovermatcher. See the dev.3 development report for verification.

### Earlier snapshot · DLsite search selection on main

In 3.0.0-dev.4 (230), Online remembers catalogue selections separately from plugin activation. The DLsite row remains available while DLsite Fetch is active.

### Earlier snapshot · Dev.5 result actions and APK names

Dev.5 (231) removes the matching button glow and lets Online result actions wrap while showing wishlist membership. Current standard and Plus APK filenames begin with BCM-v and BCM-Plus-v respectively.

### Earlier snapshot · Display colors in v3.0.0-dev.6 (232)

BCM and BCM Plus default to the Sophie website palette. More → Display supports Android 12+ system colors and a custom accent hue. Follow system, Light and Dark work with each palette. Turning off phone colors restores the previous manual selection.

### Earlier snapshot · Launcher appearance in dev.7

v3.0.0-dev.7 (233) includes light and dark adaptive icons for BCM and BCM Plus. A process start or system night-mode change asks the launcher to reload the existing MainActivity icon. More → Display still controls the in-app appearance.

### Earlier snapshot · Dev.8 workbook and search workflow

Dev.8 (234) moves the active workbook viewer to Home, explains Chrome Lens source and translation codes, expands the Author README on entry and removes the two search-button glows. Bundled privacy and terms revision 2026-11-26.2 carries forward the website source’s dev.7 edition review. The UI changes add no new data transfer or user obligation.

### Earlier snapshot · Android version-code migration

Verified 44 owner-signed version-code rebuilds across 35 archived releases and 43 source tags, including the full and lite v2.0.0 builds and all eight paired v3 prereleases. BCM and BCM Plus dev.8 use code 2999908. Original dev.8 downloads retain code 234. The release index and historical rebuild guide record the source commits, dependencies and signed artifact identities. The owner confirms the Play draft has no APK or AAB uploads. The final v2.5.0 rebuild restores the original license reader absent from its tag. Its 16,462 DEX class names and two license assets match the original download.

### Earlier snapshot · Custom accent icon in dev.9

BCM and BCM Plus dev.9 (2999909) use the saved custom hue on Home and on their full-color launcher icons. Both local APKs passed release-signature and in-place upgrade checks. The development report records Android 8 and Android 16 emulator coverage and physical-device limits.

### Earlier snapshot · GitHub dev.9 publication

Published v3.0.0-dev.9 (2999909) with the verified signed BCM and BCM Plus APKs. See the dev.9 GitHub editions publication report for the source commits, download hashes and website sync.

### Earlier snapshot · Privacy revision 2026-11-30.1 in local source

The root privacy policy for BCM and BCM Plus matches the approved substance of the website policy at commit 338726b988b39b2b96dfbb0dd6b35da1b58df4fe. It describes folder-entry metadata, the selected workbook, optional onward use, retention, revocation and the restriction on generalized model training. The signed GitHub dev.9 APKs (3.0.0-dev.9 / 2999909) still contain privacy and terms revision 2026-11-26.3. The local terms also remain at 2026-11-26.3. Verify policy metadata again when preparing the next distribution.

### Earlier snapshot · 2026-12-06 repository verification workflow

The BCM Plus source track includes Linux CI for documentation, Android version calculation, the locked native OCR host suite and Gradle verification of the vendored Python wheels. Build and recovery instructions are in docs/OPERATIONS.md. Source and publication versions are unchanged.

### Earlier snapshot · 2026-12-13 local project checks

The checkout declares its edition in `atelier.yaml`. The agent guides use the shared Cockpit verification rules. Git ignores local .pem and .key files. Historical reports and QA evidence remain unchanged.

### Earlier snapshot · 2026-12-13 source checks

The checkout checks Python and native OCR sources with Ruff, mypy, rustfmt and Clippy. The Android unit tests and native host tests passed locally. The historical reports remain frozen. The source version is unchanged.

### Earlier snapshot · 2026-12-13 local dev.10 source

Both local debug APKs report version 3.0.0-dev.10 and code 2999910. BCM Plus passed 1,446 JVM tests and BCM passed 1,271. Each edition passed 71 native and six Python tests. Published dev.9 notes are preserved verbatim. Historical workstation paths remain a public release blocker.

### Next steps

1. Monitor the OAuth review correspondence; owner-reported status is under review, not approved.
2. Review the private Play preparation package; confirm account type, app/upload state, countries, pricing and signing setup.
3. Resolve provider-content/distribution review, reviewer access, Data safety, public URL access and remaining authentication/runtime gates before uploading a final signed AAB. Preserve existing-install compatibility and do not bypass verifyAuthPublicationEligibility.
4. Review the local distribution split; sign with the existing release key and verify cross-edition updates/data retention on an isolated test installation. Review Chrome Lens data disclosures, saved external links and edition-specific declarations/policies before any publication. See docs/guides/DISTRIBUTION_VARIANTS.md.

</details>
