## v3.0.0-dev.19 (2027-01-01)

# See when your saved copy last matched Google Drive

Open **Source details** in BCM Plus to compare the latest check with the last time Google Picker confirmed that the saved workbook matched Drive.

Local Android development build · UNRELEASED
-------------------------------------------

### Added

- None.

### Changed

- If a check fails, you cancel it or the file differs, the latest result replaces the green **Up to date with Drive** message. **Last verified** keeps the time of the previous successful check.

### Fixed

- A successful Google Picker check now updates both **Last attempt** and **Last verified**. Previously, **Last verified** could still show the time of the last save.

### Removed

- None.

### Tests

- Android unit tests · 1,658 passed, 17 skipped. Python tools · 36 passed. Native OCR · 71 passed, 3 ignored.
- On Android 16, 15 emulator tests passed for source details, Picker and title links.

### Verified

- The previous display failed the timestamp test. In light and dark themes, a successful check updated both times. A later offline check replaced the success message and advanced only **Last attempt**.
- The [published dev.17 preview](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.17) remains available.

### Known limitations

- Tests used simulated responses. Live Google Picker checks on a physical phone are pending for dev.19. Recheck times are kept for the current session.
- **Last verified** describes a past check. If someone edits the workbook elsewhere, choose **Check source with Google Picker** again before updating it.

**Version code/name: 2999919 / 3.0.0-dev.19.**
