<p align="center"><img src="../../branding/bookcovermatcher-plus.svg" width="44" height="44" alt="BCM Plus open book"></p>

<h1 align="center">Set up Google Drive for BookCoverMatcher</h1>

<p align="center"><a href="../../README.md">BCM Plus</a> · <a href="../README.md">Guides</a> · <a href="../STATUS.md">Release guide</a> · <a href="../VERSIONS.md">Versions</a></p>

<details>
<summary>On this page</summary>

- [Check the Cloud project](#check-the-cloud-project)
- [Register the installed Android build](#register-the-installed-android-build)
- [Test the link](#test-the-link)
- [If a step fails](#if-a-step-fails)
- [What the app retains](#what-the-app-retains)

</details>

Choose one Excel workbook in [Google Picker for Android](https://developers.google.com/workspace/drive/picker/guides/desktop-mobile-picker). Google handles file selection. BCM uses the Drive API to open, check and update the selected file. BCM has no account-wide Drive browser.

## Check the Cloud project

1. On a computer, sign in to [Google Cloud Console](https://console.cloud.google.com/) as the project owner. Select the existing **BookCoverMatcher** project. The account that holds the test workbook may be different.
2. In the same project, check that [Google Drive API](https://console.cloud.google.com/apis/library/drive.googleapis.com) and [Google Picker API](https://console.cloud.google.com/apis/library/picker.googleapis.com) are enabled.
3. In [Google Auth Platform](https://console.cloud.google.com/auth/overview), check **Audience**. For an external app in Testing, verify that the Google account you will choose on the device is an allowed test user. Keep publishing decisions separate from device testing.
4. Under **Data Access**, the only Drive scope BCM needs is `https://www.googleapis.com/auth/drive.file`. This [per-file permission](https://developers.google.com/workspace/drive/api/guides/api-specific-auth) allows changes to files the user selects for the app. A confirmed submission updates the linked workbook. Selecting a workbook alone leaves it unchanged.

## Register the installed Android build

In **Google Auth Platform → Clients**, check for an **Android** OAuth client matching **both** the installed package and the signing certificate’s SHA-1. BCM and BCM Plus normally use `com.bookcovermatcher`. Check the actual package for a preview build. Match the client to the certificate of the APK installed on the device.

| Installation | Fingerprint to check |
| --- | --- |
| Local debug | Use `bash gradlew :app:signingReport` for the corresponding variant. |
| Signed APK installed directly | Use Android SDK Build Tools `apksigner verify --print-certs path/to/installed-build.apk` and read the signer certificate SHA-1. |
| Google Play | Use the [Play app signing certificate](https://developers.google.com/android/guides/client-auth) for the delivered build. The upload key may differ. |

If the pair is missing, register a separate Android client for that pair in the same project. Keep existing clients for other builds. Only the public fingerprint belongs in the registration. BCM does not need a Google client secret, client ID in `.env`, custom browser redirect or downloaded credentials file for native Picker.

## Test the link

1. Use a disposable copy in Drive. Open **Google Drive → Google Picker**, choose the account that holds the copy and check the requested permission.
2. Search by filename, select one **.xlsx** or **.xlsm** file and tap **Insert**. Picker can show all file types. BCM checks the single returned file ID, metadata and workbook contents. Export a native Google Sheet to Excel first.
3. Verify the worksheet and **Google Drive · Google Picker** in **Source details**. Use **Check source with Google Picker** and confirm **Up to date with Drive** for an unchanged file. Reauthorization checks the linked ID, even when another file shares the name.
4. For an authorized write test, inspect the file, sheet, row and proposed changes before confirming. Reopen the test copy in Drive and verify that earlier records remain intact. See the [workbook guide](../guides/USER_GUIDE.md#google-drive-file-selection).

## If a step fails

- **Code 8 or no file list.** Check both APIs, the selected account, Play services and the exact Android package and certificate. Code 8 can have several causes. A successful emulator login only verifies the client for that build.
- **Insert stalls.** Cancel and choose **Retry Google Picker**. Search for the exact workbook and select one result. BCM omits optional filters that prevented Insert from returning on some devices.
- **Picker is unavailable.** Use **Open Android Files**, open the side menu and choose the correct Drive account. This creates a separate document-provider link. A file selected under Downloads links to the download. Check the source before editing.
- **Access changed or the file moved.** Verify access to the linked file. Open a different workbook through a new selection. Avoid repeated submissions if a save could not be verified.

## What the app retains

BCM saves a local copy and source metadata, including the selected file ID and version information. The Google access token is used in memory for the transfer. A check or update can prompt again. Keep saved workbooks when troubleshooting.

The [v2.7.0-dev.2 report](../history/android/v2.7.0-dev.2/release/reports/v2.7.0-dev.2-ag.md) records the earlier browser prototype. See [authentication and publication checks](APP_AUTH_PROTOTYPE.md) for the current provider split and [privacy policy](../../PRIVACY_POLICY.md) for data handling.
