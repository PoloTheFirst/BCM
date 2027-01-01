## v3.0.0-dev.16 (2027-01-01)

# Open a saved source from the book title

Add a record with a web source in BCM or BCM Plus. If the worksheet has no editable URL field, BCM saves the link on the title. In Excel, follow the title link. In BCM, choose **Catalogue → Table**, tap the title and select **Open Link**.

Android development preview
---------------------------

### Added

- A clickable title and a cover note can share one Excel cell. The title stays plain text and the worksheet keeps its existing columns.

### Changed

- The form and review show the source website and explain how the link will be saved. An existing editable URL field still takes priority.
- You can correct the text of a title linked by BCM and keep its destination.

### Fixed

- Adding a record no longer drops the source when the sheet has an editable title but no editable URL field. BCM checks the saved link before uploading the workbook.

### Removed

- The form no longer warns that the source will be lost when it can be attached to the title.

### Tests

- Both editions passed workbook tests for cover notes, renamed titles, existing links, conflicting destinations and unchanged columns.
- Android unit tests passed for Standard (1,407 passed, 12 skipped) and Plus (1,648 passed, 17 skipped). Python checks passed for Standard (38) and Plus (36). Each native OCR suite passed 71 tests with three ignored.

### Verified

- [BCM source](https://github.com/PoloTheFirst/BCM/tree/v3.0.0-dev.16) · [BCM Plus source tag](https://github.com/PoloTheFirst/BCM/tree/v3.0.0-dev.16-plus) · [BCM Plus source](https://github.com/PoloTheFirst/BCM/tree/f749574618ae8fe9935e49a69d80afa2d274f48d)
- Both editions share Android version code 2999916. Install one at a time and check your APK against `SHA256SUMS`.

### Known limitations

- Previously missing links cannot be recovered automatically. A sheet with neither an editable URL field nor an editable title cannot store the link.
- [v2.7.0](https://github.com/PoloTheFirst/BCM/releases/tag/v2.7.0) remains stable. Android may block a downgrade.

**Version code/name: 2999916 / 3.0.0-dev.16.**
