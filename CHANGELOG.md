## v3.0.0-dev.17 (2027-01-01)

# Check the linked title cell before saving

The private BCM Plus test build shows which Excel title cell will open the selected source. Review the filename, sheet, cell and website together before you update a linked workbook.

Android test build
------------------

### Added

- The form and review now show the exact address of a title that will receive a web link.

### Changed

- After cancelling Drive authorization for an update, review the same draft to try again.

### Fixed

- When authorization closes, the message distinguishes an interrupted update from a new file selection.

### Removed

- The cancelled update message no longer suggests switching file providers.

### Tests

- Workbook tests check sheet changes, mapped URL fields, the append row and title addresses. A separate test checks the message shown after cancelling Drive authorization.

### Verified

- This local candidate uses the [dev.16 Plus source](https://github.com/PoloTheFirst/BCM/tree/v3.0.0-dev.16-plus). The published preview remains [dev.16](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.16).

### Known limitations

- A title link requires an editable title when the sheet lacks an editable URL field. Lens results depend on the available product pages.

**Version code/name: 2999917 / 3.0.0-dev.17.**
