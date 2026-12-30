## v3.0.0-dev.14 (2026-12-30)

# Pick a Lens result and review a new record

In BCM Plus, pick a picture from **All** or **Images** to check its cover and source together. A matching page can suggest a title in the record form. Both Android editions now have their own annotated source tag and share one download page.

Android development preview
---------------------------

### Added

- **Turn off blur** uses Google’s available SafeSearch option and checks the saved choice again. Choose **Refresh results** to see the change.
- A selected card with one source can fill a suggested title when a catalogue has no better match. An exact catalogue title takes priority.

### Changed

- The **Images** shortcut opens the image tab Google offers for the current cover. Google may call it **Visual matches**.
- Both downloads use version code 2999914 and the same Android app ID. Install one edition at a time. Use `SHA256SUMS` to check the APK you download.

### Fixed

- Picking a result keeps its image in position. BCM can resolve a selected Google redirect and find the source behind an image card.
- The release check verifies each annotated source tag against the correct edition. The Plus tag must match the exact commit recorded in the shared release notes.

### Removed

- The release check no longer expects the Standard tag to identify both source commits.

### Tests

- Android unit tests passed for Standard (1,404 passed, 12 skipped) and Plus (1,638 passed, 17 skipped). All 12 focused Plus emulator tests passed, including image selection, source links and draft review.
- The Python checks passed for Standard (38 tests) and Plus (36 tests). Both native suites passed 71 tests with three ignored per edition.

### Verified

- [BCM source](https://github.com/PoloTheFirst/BCM/tree/v3.0.0-dev.14) · [BCM Plus source tag](https://github.com/PoloTheFirst/BCM/tree/v3.0.0-dev.14-plus) · [BCM Plus source](https://github.com/PoloTheFirst/BCM/tree/b16d789bd34bfa08b1304c0376cf4b7f2f3b7c7d)
- Both signed APKs passed package, version, signing certificate and bundled policy checks.

### Known limitations

- Google controls SafeSearch and which cards expose a source. Only the visible picture is available at preview resolution.
- A workbook without a source URL column keeps the link in BCM’s review list. Check the title, missing details and proposed row before confirming. These checks did not update a live cloud workbook.
- [v2.7.0](https://github.com/PoloTheFirst/BCM/releases/tag/v2.7.0) remains stable. Android may block a downgrade.

**Version code/name: 2999914 / 3.0.0-dev.14.**
