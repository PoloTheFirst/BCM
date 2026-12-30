## v3.0.0-dev.15 (2026-12-30)

# Fill missing titles from Lens results

In BCM Plus, select a picture in **All** or **Images**, check the preview and choose its source. BCM looks for the title on that card. If the title is missing, a supported product page can fill the draft. Check the suggested title and row before confirming a workbook update.

Android development preview
---------------------------

### Added

- BCM Plus can check a selected minne, Creema, BOOTH, Mercari Japan or Amazon Japan listing by product ID. The shop receives no cover or workbook from this lookup.
- Both editions show the source website in the form and review when the sheet has no editable link column.

### Changed

- A saved workbook shortcut tells you when the file still needs to be opened.
- If a supported shop cannot supply a title, the draft keeps the cover and lets you enter the missing detail. Use **Cancel lookup** to return to the imported link.

### Fixed

- Generic image labels no longer hide a usable heading on the same Lens result. BCM checks that nearby links identify the same page.
- Android can reopen your chosen launch workbook after reclaiming the app process. Rotation keeps the current session.

### Removed

- Placeholder labels such as “Thumbnail” and “Result 3” are excluded from suggested titles.

### Tests

- Checked card selection, product metadata, invalid links, workbook field mapping and review without submission.
- Android unit tests passed for Standard (1,405 passed, 12 skipped) and Plus (1,646 passed, 17 skipped). All 15 focused Plus emulator checks passed.
- Python checks passed for Standard (38) and Plus (36). Both native OCR suites passed 71 tests with three ignored per edition.

### Verified

- [BCM source](https://github.com/PoloTheFirst/BCM/tree/v3.0.0-dev.15) · [BCM Plus source tag](https://github.com/PoloTheFirst/BCM/tree/v3.0.0-dev.15-plus) · [BCM Plus source](https://github.com/PoloTheFirst/BCM/tree/0f5e8dda7b5e6bcb114a5331a7db4cd577ce08ab)
- Both editions share Android version code 2999915. Install one at a time and check your APK against `SHA256SUMS`.

### Known limitations

- Google controls SafeSearch and which links are available. Shops may block requests or omit titles. Check the product, volume and author before saving.
- A sheet without a URL column cannot store the source link. Review changes before approving an upload.
- [v2.7.0](https://github.com/PoloTheFirst/BCM/releases/tag/v2.7.0) remains stable. Android may block a downgrade.

**Version code/name: 2999915 / 3.0.0-dev.15.**
