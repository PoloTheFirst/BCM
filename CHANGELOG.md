## v3.0.0-dev.11 (2026-12-29)

# Add a book from its cover and review the Excel row

Open a saved catalogue, choose a cover, fill missing fields and check the destination before updating a workbook. In BCM Plus you can tap a product in the built-in Lens results to start the draft.

Android development preview
---------------------------

### Added

- **BCM** and **BCM Plus** can add and edit records in .xlsx and .xlsm workbooks. Review shows the file, worksheet, row and proposed changes. Use **Keep editing** to return without writing.
- Both editions support per-file Google Picker access, personal OneDrive and writable Android Files documents. A separate local copy is available for testing.
- **BCM Plus** offers native match selection, product links, optional catalogue details and grouped plugin controls. Select a catalogue before looking up its details.

### Changed

- Choose an image or check the four corners of a captured cover. Run text recognition separately. You can reopen a pinned workbook on launch and filter a long form to unfilled fields.
- Both editions share the Android package and signing certificate. Choose one APK. Back up important workbooks before switching editions or testing an update.

### Fixed

- Existing notes, formulas, links and other protected cells are checked before appending. The review identifies any existing rows that would join an Excel table and requires approval.
- Worksheet covers and printed header or footer logos use separate drawings. Ambiguous drawing links stop a cover write.
- An uncertain save stops a repeat submission from that draft. Check the original and look in **Saved workbooks** for the recovery copy mentioned in the warning.
- Store IDs stay out of ISBN columns. A follow-up scan retains the selected sheet for the verified workbook during the current session.
- A delayed OneDrive status check no longer blocks an unchanged draft. Switching workbooks no longer transfers preview counts between copies.

### Removed

- The account-wide Drive browser has been retired. To update an older saved Drive workbook, select the original again in Google Picker.

### Tests

- Local JVM, native OCR and Android emulator tests cover draft preparation, protected rows, changed files and recovery. The Lens journey uses synthetic results. The network-dependent OCR test is excluded.

### Verified

- The two signed APKs share Android code 2999911. The release checks cover authentication test results, dependency hashes and packaged disclosures.
- [BCM source](https://github.com/PoloTheFirst/BCM/tree/v3.0.0-dev.11) · [BCM Plus source](https://github.com/PoloTheFirst/BCM/tree/849ea9c9476bf65a9f6aa76efa33a43d36cb6cba)
- [Build instructions](https://github.com/PoloTheFirst/BCM/blob/v3.0.0-dev.11/docs/OPERATIONS.md) · [Authentication and notices](https://github.com/PoloTheFirst/BCM/blob/v3.0.0-dev.11/docs/integrations/APP_AUTH_PROTOTYPE.md)

### Known limitations

- This is a GitHub prerelease. [v2.7.0](https://github.com/PoloTheFirst/BCM/releases/tag/v2.7.0) remains the stable version. The preview has a higher version code. Android can block an in-place downgrade.
- Online matches depend on provider availability and may be incomplete. Lens sends the selected image to Google. Live account access and end-to-end cloud saves were not retested for this build. External search apps may require Share or Paste.
- Google access depends on account eligibility. OneDrive may request access to other files when authorizing writes. Try a disposable copy first. BCM does not run workbook macros.

**Version code/name: 2999911 / 3.0.0-dev.11.**
