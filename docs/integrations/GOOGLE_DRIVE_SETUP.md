<p align="center"><img src="../../branding/bookcovermatcher.svg" width="44" height="44" alt="BCM open book"></p>

<h1 align="center">Set up Google Drive for BCM</h1>

<p align="center"><a href="../../README.md">BCM</a> · <a href="../README.md">Guides</a> · <a href="../STATUS.md">Release guide</a> · <a href="../VERSIONS.md">Versions</a></p>

The unreleased **3.0.0-dev.11** Play checkout uses [Google Picker for Android](https://developers.google.com/workspace/drive/picker/guides/desktop-mobile-picker). For instructions on the phone, see [Choose a Drive workbook](../guides/USER_GUIDE.md#choose-a-drive-workbook).

## Check the Cloud project

1. In the [Google Cloud console](https://console.cloud.google.com/), identify the existing project for the Android build. Check the [Google Drive API](https://console.cloud.google.com/apis/library/drive.googleapis.com) and [Google Picker API](https://console.cloud.google.com/apis/library/picker.googleapis.com) in that same project.
2. Check the audience in [Google Auth Platform](https://console.cloud.google.com/auth/overview). When testing with a restricted audience, use an eligible test account.
3. BCM requests the [per-file Drive scope](https://developers.google.com/workspace/drive/api/guides/api-specific-auth) `https://www.googleapis.com/auth/drive.file`. Google handles file selection. BCM can read and, after review, update the selected workbook.

## Register the installed Android build

Match the Android OAuth client to the actual application ID and signing certificate SHA-1. The standard package is `com.bookcovermatcher`. Check the installed build before assuming its signer.

| Build | Where to check |
| --- | --- |
| Local debug | Run `bash gradlew --offline :app:signingReport` and find the Play debug variant. |
| Sideloaded APK | Check the signer with `apksigner verify --print-certs path/to/build.apk`. |
| Play delivery | Check the app signing certificate for the delivered APK. The upload certificate can differ. |

Keep the existing clients for other builds. This path uses Google Play services on the device. It does not read a Google client ID from `.env` or register a Google browser callback. See [Android client authentication](https://developers.google.com/android/guides/client-auth).

## Verify selection

Run the [local checks](APP_AUTH_PROTOTYPE.md#local-checks) first. Live provider checks require separate authorization and a disposable test workbook.

1. In **Home → Google Drive → Google Picker**, choose the account and select one `.xlsx` or `.xlsm` file. Tap **Insert**. BCM checks the returned ID, metadata and downloaded workbook. Native Sheets files need an Excel export.
2. In **Source details**, use **Check source with Google Picker** to recheck the selected snapshot. Exercise cancellation and retry. Verify that an unchanged copy opens locally and a changed workbook gets a separate copy.
3. For an authorized write check, review the workbook, sheet and row. Verify the updated file independently and confirm that the earlier rows remain intact.

## If a step fails

- **Code 8 or no selection** can have several causes. Check Play services, account access, both APIs and the package and signing certificate together. Do not record tokens or callback data.
- **Insert stalls**. Cancel and choose **Retry Google Picker**. The app omits optional filters. Select just one workbook, even if other file types appear.
- **Picker or Drive is unavailable**. Choose **Open Android Files** for a separate document link. Select Drive from the side menu. A file in Downloads links to that download.
- **An update is uncertain**. Check the original and preserve a separate copy before retrying. Changes to the original during an import or upload can invalidate the revision check.

## What the app retains

BCM keeps the private copy, file ID and source metadata. A new check or update may require authorization again. See [workbook access and retention](../../PRIVACY_POLICY.md). Earlier account-wide browser links can be replaced using an identical original in [Android Files](../guides/USER_GUIDE.md#link-through-android-files).

[Earlier browser setup and publication notes](https://github.com/PoloTheFirst/BCM/blob/82e211e57325e9881150a5a0d78aba6d29e161c3/docs/integrations/GOOGLE_DRIVE_SETUP.md)
