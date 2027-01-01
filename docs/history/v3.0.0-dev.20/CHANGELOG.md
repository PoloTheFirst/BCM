## v3.0.0-dev.20 (2027-01-01)

# Check a title link and see when the workbook last matched Drive

Tap an underlined title in **Catalogue → Cards** to check its website before opening it. In **Source details**, compare the last sync with the latest Google Picker check.

Android development preview
---------------------------

### Added

- In BCM Plus, **Pick result** can match several links on one Lens card to a single product. It can also find the source beside a nested photo when the card contains one clear match.
- For a BASE item without a caption, BCM Plus can suggest a title from the selected shop’s public listing after checking the seller and item ID.

### Changed

- After a confirmed cloud update, BCM shows the current sync status when the linked file, revision and account still match.
- **Saved** keeps the parent folder visible after a OneDrive import or recheck when the provider supplies a usable path. This helps distinguish copies with the same name.

### Fixed

- A successful Google Picker recheck advances **Last attempt** and **Last verified** together. A cancelled or failed attempt updates the status while preserving the previous verification time. **Synced** still describes the saved copy.
- Cards now lets you check the source of a clickable title directly. The full link remains available in Table.

### Removed

- None.

### Tests

- Android unit tests passed for BCM (1,419 passed, 12 skipped) and BCM Plus (1,665 passed, 17 skipped). Python checks passed for BCM (38) and BCM Plus (36). Each native OCR suite passed 71 tests with three ignored.
- Android 16 emulator tests passed for BCM (20) and BCM Plus (37) with simulated providers. They covered launch selection, workbook copies, title links and Drive checks. Plus also covered Lens cards in All and Images and the resulting forms.

### Verified

- A local replay of public BASE listing metadata filled the expected title. The synthetic workbook retained its earlier cells and contained the selected cover and title link.
- [BCM source](https://github.com/PoloTheFirst/BCM/tree/v3.0.0-dev.20) · [BCM Plus source tag](https://github.com/PoloTheFirst/BCM/tree/v3.0.0-dev.20-plus) · [BCM Plus source](https://github.com/PoloTheFirst/BCM/tree/cb90c257722d610173f5af1ce39dcb3d78133066)
- Both APKs use the same Android app ID and version code. Choose one edition and verify its download against `SHA256SUMS`.

### Known limitations

- Live Lens cards can lack a usable link or title. If the card has conflicting destinations, use **Page links** to choose the correct product. Review any suggested title before saving.
- Google Picker does not supply folder names. Use **Rename** in Saved workbooks to distinguish similar copies. Recheck times are session-specific.
- [v2.7.0](https://github.com/PoloTheFirst/BCM/releases/tag/v2.7.0) remains stable. Android may block a downgrade.

**Version code/name: 2999920 / 3.0.0-dev.20.**
