<p align="center"><img src="../../branding/bookcovermatcher-plus.svg" width="44" height="44" alt="BCM Plus open book"></p>

<h1 align="center">Browser authentication prototype</h1>

<p align="center"><a href="../../README.md">BCM Plus</a> · <a href="../README.md">Guides</a> · <a href="../STATUS.md">Release guide</a> · <a href="../VERSIONS.md">Versions</a></p>

<details>
<summary>On this page</summary>

- [Google owner setup](#google-owner-setup)
- [Microsoft owner setup](#microsoft-owner-setup)
- [Local checks](#local-checks)
- [Gates before publication](#gates-before-publication)

</details>

The [v2.7.0-dev.2 prototype](../history/android/v2.7.0-dev.2/release/reports/v2.7.0-dev.2-ag.md) used browser authorization for both providers. Current BCM builds use native Google Picker for Drive and [AppAuth for Android](https://github.com/openid/AppAuth-Android) for personal OneDrive.

## Google owner setup

Follow [Set up Google Drive](GOOGLE_DRIVE_SETUP.md). Check **Google Drive API** and **Google Picker API** in the project containing the Android OAuth client for the installed package and signing certificate SHA-1. Check the device account’s eligibility if the project is in Testing.

BCM requests only [`drive.file`](https://developers.google.com/workspace/drive/api/guides/api-specific-auth). Google presents the picker. BCM accepts one Excel workbook, retains its source ID and checks that ID again before a linked update. No account-wide file listing or Google browser callback is used. **Open Android Files** offers a separate document-provider link.

## Microsoft owner setup

1. In Microsoft Entra App registrations, verify that the existing registration supports personal Microsoft accounts. BCM uses the `consumers` authority. Retain the public `Application_ID` and exact `Redirect_URL` in the ignored repository-root `.env`. BCM does not use `Directory_ID` to select a tenant.
2. Register the exact Android redirect as a native mobile public-client URI. Preserve the encoded signing hash in the registered URI and OAuth request. Android matches the decoded manifest path. The [authorization code flow](https://learn.microsoft.com/en-us/entra/identity-platform/v2-oauth2-auth-code-flow) uses random state and S256 PKCE. No client secret, implicit grant or password flow is required.
3. For browsing, BCM requests delegated Graph `Files.Read`, `User.Read` and `offline_access`. A confirmed linked update requests `Files.ReadWrite` and `User.Read` separately. This write permission can cover other OneDrive files. BCM verifies the Graph account identity against the saved link before uploading.
4. Sign in with the browser, open a folder and import a disposable workbook. Check cancellation, return to BCM, and the account shown before editing. For redirect errors, compare the installed build and registered URI. Record only the sanitized error code. See [OneDrive download troubleshooting](ONEDRIVE_SETUP.md#sign-in-succeeds-and-folders-load-but-downloading-fails).

The browsing session stays in memory. After process exit, select the same account again. Browser cookies and provider consent are independent. BCM does not import old MSAL sessions. Clearing app data removes saved workbooks and is unnecessary for routine sign-in troubleshooting.

## Local checks

Run these tasks from the repository root with the Android dependencies cached.

```sh
bash gradlew --offline :app:assembleGithubDebug :app:assembleGithubDebugAndroidTest :app:testGithubDebugUnitTest
```

On the test emulator, run `GooglePickerDeviceTest` and `MsalDependencyDeviceTest` from `com.bookcovermatcher.online`. These exercise Google request and result validation, Microsoft redirects, consent separation, PKCE and cancellation. Verify live sign-in, expiry, revoked access, source checks and updates separately on authorized test copies. Keep tokens, callback URLs and passwords out of logs and reports.

## Gates before publication

Run the local verification from the edition checkout.

```sh
bash gradlew --offline :app:verifyAuthPublicationEligibility
```

The task builds the matching release APK and runs the Android JVM suite. It requires passing tests for expiry, cancellation, sign-out during account checks, consent scopes, account matching, redaction, workbook changes and interrupted transfers. A missing or skipped required test fails verification. It compares all four canonical documents and the generated sign-in notices with the in-app assets and the actual APK. To recheck a signed download, add `-PbcmReviewedApk=/absolute/path/to/the/versioned.apk` with the canonical filename. Verify the APK signing certificate, package, ABI, version and download digest separately.

The build reads the resolved Android release libraries. Each reviewed archive must match its SHA-256 in [the verification tool](../../tools/preview_auth.py). The tool includes the complete Apache 2.0 licence for AppAuth and reads the third-party notice offsets supplied in the seven Google Play services archives. It retains distinct texts and groups identical texts with their attributions. A dependency change requires a fresh review. Open **More → Open-source licences → Sign-in** to read them offline.

For a GitHub preview, include the exact source links and build instructions for each download. Retain third-party terms and attributions, record any modifications and review the applicable [SDK terms](https://developer.android.com/studio/terms), [Google notices](https://developers.google.com/android/guides/opensource), [Apache redistribution conditions](https://www.apache.org/licenses/LICENSE-2.0) and [BCM licence](../../LICENSE). Check the current website policy and provider disclosures separately. The local check supplies technical evidence only. It cannot decide licence compatibility, verify live consent or authorize publication.

Stable builds are outside this preview check. The Google Play publication gate stays closed pending its separate review.
