## v3.0.0-dev.20 (2027-01-01)

# Tell same-named OneDrive workbooks apart

Look for the folder name in **Saved** before opening a OneDrive workbook.

Local Android development build · UNRELEASED
-------------------------------------------

### Added

- None.

### Changed

- **Saved** shows the parent folder name when OneDrive supplies a path that BCM can safely display.

### Fixed

- Importing a OneDrive workbook or checking its source could hide the folder name. Both actions now preserve the parent folder supplied by OneDrive.

### Removed

- None.

### Tests

- Android unit tests · 1,419 passed, 12 skipped. Python tools · 38 passed. Native OCR · 71 passed, 3 ignored.
- Android 16 emulator · 20 passed with simulated responses.

### Verified

- Two workbooks with the same name showed distinct OneDrive folder names. Selecting each opened the intended copy.
- The [published dev.17 preview](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.17) remains available.

### Known limitations

- Some OneDrive paths cannot provide a safe folder label. Google Picker omits the folder. Use **Rename** in **Saved workbooks** to distinguish copies that still look alike.

**Version code/name: 2999920 / 3.0.0-dev.20.**
