## v3.0.0-dev.17 (2027-01-01)

# Check the linked title cell before saving

BCM and BCM Plus now show which Excel title cell will open a selected web source. Check the file, sheet, cell and website together before confirming the update.

Android development preview
---------------------------

### Added

- When the sheet has no editable URL field, the form and review identify the title cell that will hold the link. The cover note can share that cell without adding a column.

### Changed

- If you close the Google account chooser during an update, the message explains that your draft is still available. Choose **Review Google Drive update** to try again.

### Fixed

- Cancelling Drive authorization for an existing workbook no longer reports that you need to select a new file.

### Removed

- The cancellation message for a linked update no longer suggests switching to Android Files.

### Tests

- Workbook tests cover the selected sheet, append row, existing URL fields and the cell address shown in review. An additional test checks the cancellation message.
- Android unit tests passed for Standard (1,408 passed, 12 skipped) and Plus (1,649 passed, 17 skipped). Python checks passed for Standard (38) and Plus (36). Each native OCR suite passed 71 tests with three ignored.

### Verified

- In a BCM Plus test on Android, a selected Lens result filled the title. Google Drive confirmed that the test copy was up to date. The saved cell exposed the expected source link and the row retained its cover.
- [BCM source](https://github.com/PoloTheFirst/BCM/tree/v3.0.0-dev.17) · [BCM Plus source tag](https://github.com/PoloTheFirst/BCM/tree/v3.0.0-dev.17-plus) · [BCM Plus source](https://github.com/PoloTheFirst/BCM/tree/ad685871f7c23e2d77f4a374fc7c3542572f27aa)
- Both editions share Android version code 2999917. Install one at a time and verify your APK against `SHA256SUMS`.

### Known limitations

- A link requires an editable title or URL field. Some Lens results lack usable titles or product links.
- [v2.7.0](https://github.com/PoloTheFirst/BCM/releases/tag/v2.7.0) remains stable. Android may block a downgrade.

**Version code/name: 2999917 / 3.0.0-dev.17.**
