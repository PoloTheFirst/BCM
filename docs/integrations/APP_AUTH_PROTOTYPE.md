<p align="center"><img src="../../branding/bookcovermatcher.svg" width="44" height="44" alt="BCM open book"></p>

<h1 align="center">Workbook authorization in BCM</h1>

<p align="center"><a href="../../README.md">BCM</a> · <a href="../README.md">Guides</a> · <a href="../STATUS.md">Release guide</a> · <a href="../VERSIONS.md">Versions</a></p>

The unreleased **3.0.0-dev.11** Play checkout offers three ways to link a workbook. The [browser prototype report](../history/android/v2.7.0-dev.2/release/reports/v2.7.0-dev.2-ag.md) describes an earlier release.

| Path | Authorization | Update boundary |
| --- | --- | --- |
| Google Picker | Google Play services with `drive.file` | The selected Drive file ID and saved snapshot |
| Android Files | Android Storage Access Framework | The exact document URI with retained read and write grants |
| Personal OneDrive | Microsoft sign-in in an external browser via AppAuth | A separate write grant for the verified importing account |

## Google owner setup

Follow [Google Drive setup](GOOGLE_DRIVE_SETUP.md). The Picker request excludes previously granted scopes and asks for one file. Reauthorization targets the existing file ID. BCM does not enumerate the Google account’s folders.

## Microsoft owner setup

Follow [OneDrive registration and authentication](ONEDRIVE_SETUP.md#registration-and-authentication). BCM uses AppAuth for Microsoft only. Review the browser redirect, the identity returned by Graph and the separation between browse and write consent.

## Local checks

Run from this checkout with the dependencies cached.

```sh
bash gradlew --offline :app:assemblePlayDebug :app:assemblePlayDebugAndroidTest :app:testPlayDebugUnitTest :app:lintPlayDebug
```

On an isolated emulator use the fixtures in `GooglePickerDeviceTest`, `MsalDependencyDeviceTest`, `DriveModeDeviceTest`, `DocumentPickerDeviceTest` and `WritableDocumentDeviceTest`. Check selection, failure recovery, cancellation and the handling of read-only documents. The JVM tests cover revision changes during a transfer, stale saved links and account mismatch. These checks do not establish live account access.

## Gates before publication

The explicit `:app:verifyAuthPublicationEligibility` task blocks publication pending lifecycle, policy and licensing review. Verify the packaged policy against the canonical source, reconcile the public website separately, check signing continuity and keep provider approval records separate from local test results. Test live consent, expiry, revoked access and updates only with explicit authorization for that service and a disposable workbook.

[Earlier AppAuth prototype and setup notes](https://github.com/PoloTheFirst/BCM/blob/82e211e57325e9881150a5a0d78aba6d29e161c3/docs/integrations/APP_AUTH_PROTOTYPE.md)
