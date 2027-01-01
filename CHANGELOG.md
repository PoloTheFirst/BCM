## v3.0.0-dev.20 (2027-01-01)

# Pick a Lens source and identify the right OneDrive copy

BCM Plus can offer one source for a picture with several links to the same product. Look for the folder name in **Saved** before opening a OneDrive workbook.

Local Android development build · UNRELEASED
-------------------------------------------

### Added

- If a selected BASE item on a shop’s `thebase.in` page has no caption, BCM Plus can suggest a title from the listing. It checks that the seller and item match and leaves the field editable.

### Changed

- **Pick result** combines links on one Lens card when they identify the same listing. If the card links to different products, use **Page links** to choose the source.

### Fixed

- Importing a OneDrive workbook or checking its source could hide the folder name. Both actions now preserve the parent folder supplied by OneDrive.

### Removed

- None.

### Tests

- Android unit tests · 1,665 passed, 17 skipped. Python tools · 36 passed. Native OCR · 71 passed, 3 ignored.
- Android 16 emulator · 37 passed with simulated responses.

### Verified

- Two workbooks with the same name showed distinct OneDrive folder names. Selecting each opened the intended copy.
- In offline WebView tests for **All** and **Images**, duplicate product links and nested captions matched the tapped picture. Conflicting links left the image available without attaching a source.
- The [published dev.17 preview](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.17) remains available.

### Known limitations

- Live Lens results can differ from the test pages. Use **Page links** if the tapped picture has no clear source.
- Some OneDrive paths cannot provide a safe folder label. Google Picker omits the folder. Use **Rename** in **Saved workbooks** to distinguish copies that still look alike.

**Version code/name: 2999920 / 3.0.0-dev.20.**
