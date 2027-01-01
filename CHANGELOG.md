## v3.0.0-dev.21 (2027-01-01)

# Pick the right Lens result and keep the full title link

BCM Plus can now find the shop page on more Lens cards. Both editions keep the section of a web page that an Excel title links to.

Android development preview
---------------------------

### Added

- None.

### Changed

- When labels on the same picture disagree, BCM Plus leaves the suggested caption blank. A supported shop can still supply the title from the selected product page.

### Fixed

- **BCM Plus** recognizes a single photo even when Google wraps it in another element with an image label. It also checks alternate links stored directly on the photo. Different photos or competing products still require a choice.
- **Both editions** keep the full web address when Excel stores a link and its page fragment separately. A title pointing to a page section now opens the web link instead of jumping to a worksheet.
- A missing link relationship no longer turns a page fragment into a worksheet destination.

### Removed

- None.

### Tests

- Android unit tests passed for BCM (1,420 passed, 12 skipped) and BCM Plus (1,666 passed, 17 skipped). Python checks passed for BCM (38) and BCM Plus (36). Each native OCR suite passed 71 tests with three ignored.
- Android 16 emulator tests passed for BCM (20) and BCM Plus (38) with simulated providers. Plus covered direct selection in All and Images, conflicting labels, separate sellers and title suggestions.

### Verified

- A test workbook reopened with its linked title pointing to the intended page section. The adjacent link kept its original address.
- [BCM source](https://github.com/PoloTheFirst/BCM/tree/v3.0.0-dev.21) · [BCM Plus source tag](https://github.com/PoloTheFirst/BCM/tree/v3.0.0-dev.21-plus) · [BCM Plus source](https://github.com/PoloTheFirst/BCM/tree/a1ca856eced8b7e95499b40e07e8057e8dd5561b)
- The APKs share an Android app ID and version code. Choose one edition and check its download against `SHA256SUMS`.

### Known limitations

- Some live Lens cards only provide a picture. Use **Page links** if the preview lacks a source. Review the selected listing and title before saving.
- [v2.7.0](https://github.com/PoloTheFirst/BCM/releases/tag/v2.7.0) remains stable. Android may block a downgrade.

**Version code/name: 2999921 / 3.0.0-dev.21.**
