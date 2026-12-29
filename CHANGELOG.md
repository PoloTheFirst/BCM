## v3.0.0-dev.12 (2026-12-29)

# Choose the next cover after adding a row

Add a book from an image, review the row and choose what to do after the update. For a stack of saved pictures, use **Choose next image** to reopen the photo picker on the same worksheet.

Android development preview
---------------------------

### Added

- **View saved row**, **Choose next image** and **Scan next cover** are separate options on the final review. Only a confirmed linked add can start another cover. Cancelling the picker leaves the saved row intact.
- BCM Plus checks for newly loaded product links when you stop scrolling through Google Lens results. Tapping a supported product can start a draft. Scrolling does not upload your image again.

### Changed

- The review separates what happens after saving from permission to include existing rows in an Excel table. You can still choose **Keep editing** without writing.
- Continuing on a cloud workbook can reuse access in memory for up to ten minutes from the first authorization. Each update still requires confirmation. Changing the workbook or worksheet ends reuse.
- Both editions use the same Android app ID and certificate. Install one APK and back up important workbooks before testing.

### Fixed

- A late picker result cannot fill a newer request or a different workbook. Recreating the activity does not open another picker.
- Plus matches each cover to its catalogue and product. Repeated searches and identical product numbers from different stores no longer put a delayed thumbnail on the wrong card.
- Disabling general-book sources removes their results and ignores late responses. Shop matches stay available.

### Removed

- The single **Scan next cover** checkbox has been replaced by the three choices above.

### Tests

- Android tests exercise photo return, cancellation, activity recreation and review controls. The Plus journey uses a synthetic Lens match to add and edit row 129 in a disposable .xlsm. It checks prior rows, cover bytes and the macro part after each write.
- A separate network test uses the bundled synthetic cover to open Google Lens and checks that no result is selected automatically. Live OCR and catalogue lookup are tested separately.

### Verified

- [BCM source](https://github.com/PoloTheFirst/BCM/tree/v3.0.0-dev.12) · [BCM Plus source](https://github.com/PoloTheFirst/BCM/tree/37e795b00e479ddf69987625732792ad1931bc9c)
- [Build instructions](https://github.com/PoloTheFirst/BCM/blob/v3.0.0-dev.12/docs/OPERATIONS.md) · [Authentication and notices](https://github.com/PoloTheFirst/BCM/blob/v3.0.0-dev.12/docs/integrations/APP_AUTH_PROTOTYPE.md)

### Known limitations

- [v2.7.0](https://github.com/PoloTheFirst/BCM/releases/tag/v2.7.0) remains the stable release. This preview has a higher Android version code. Android can block an in-place downgrade.
- Google Lens sends the chosen image to Google. Matches depend on the provider and the cover. External search apps can require Share or Paste.
- The add and edit tests used Android Files on an emulator. Live Drive and OneDrive saves were not retested. External changes can interrupt an update. Check the original before retrying an unconfirmed save.
- Google account eligibility can vary. OneDrive may request broader file access when authorizing writes. BCM does not run workbook macros.

**Version code/name: 2999912 / 3.0.0-dev.12.**
