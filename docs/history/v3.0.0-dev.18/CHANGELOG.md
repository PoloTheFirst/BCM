## v3.0.0-dev.18 (2027-01-01)

# Check a saved source from its catalogue card

In BCM Plus, tap an underlined title to see which website the workbook links to. You can also see when Drive or OneDrive confirmed your latest record update.

Local Android development build · UNRELEASED
-------------------------------------------

### Added

- In **Catalogue → Cards**, tap an underlined title to review the saved cell and website. Choose **Open Link** to visit the page or **Back** to stay in the catalogue.

### Changed

- **Copy**, **Open Link** and **Back** each have a full-width button at least 48 dp tall, with 12 dp between buttons. The preview scrolls on short screens.
- After a successful linked record update, BCM can show **Up to date with Drive** or **Up to date with OneDrive** immediately. It uses the provider’s confirmation only while the saved revision, linked file and account still match.

### Fixed

- The card preview shows the website from the saved destination, even when the workbook uses a different link label. It omits the address parameters.
- Local saves and unconfirmed updates cannot supply a cloud confirmation. A newer source check takes priority.

### Removed

- None.

### Tests

- Android unit tests · 1,654 passed, 17 skipped. Python tools · 36 passed. Native OCR · 71 passed, 3 ignored.
- The new cases cover linked and plain titles, misleading labels, both cloud providers, changed files, account changes and incomplete confirmations.

### Verified

- The Android 16 emulator passed 14 card and preview checks. They cover three widths, both themes and two text sizes, including separate checks at 150% system font size on the narrow screen.
- The [published dev.17 preview](https://github.com/PoloTheFirst/BCM/releases/tag/v3.0.0-dev.17) remains available.

### Known limitations

- The emulator used a sample record. Cloud checks used simulated provider responses. Live cloud saves and physical phone testing are pending for dev.18.
- Only titles with a valid web link get the card shortcut. For a separate URL column, use **Catalogue → Table**.
- A confirmation describes the saved revision at the time of the update. Use **Check source** to check for later changes.

**Version code/name: 2999918 / 3.0.0-dev.18.**
