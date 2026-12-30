## v3.0.0-dev.13 (2026-12-30)

# Choose an image or source from Lens results

In BCM Plus, open **All** or **Images**, choose **Pick result** and tap the cover. Review the visible picture or import a source page. Both editions keep the linked workbook and its launch preference during an in-place update.

Android development preview
---------------------------

### Added

- **Use image as cover** opens crop review. Cancel to keep your previous cover.
- **Page links** lists source pages, including pages outside the selected catalogues. Exact products can fill the form. Other links go to review.
- **SafeSearch** opens Google’s settings inside Plus. Where available, choose **Off** and **Refresh results**.

### Changed

- Changing Lens tabs restarts link detection. Picking a picture is a separate action from importing its page.
- The release verifier can check the current edition against its exact source revision, signed download and GitHub release. Both editions use the same version code and Android app ID. Install one edition at a time.

### Fixed

- Image cards can expose their source in a separate link or on the card itself. Long image addresses no longer hide a valid product link.
- An earlier preview receipt cannot satisfy the current checkout check.

### Removed

- No workbook formats or cloud providers were removed.

### Tests

- The Lens tests cover separate card links, visible image selection, changes between search tabs, ambiguous redirects and settings refresh. Release checks cover stale receipts and mismatched commits.
- Both Android unit suites include workbook add and edit safeguards. No live workbook update is part of these checks.

### Verified

- [BCM source](https://github.com/PoloTheFirst/BCM/tree/v3.0.0-dev.13) · [BCM Plus source](https://github.com/PoloTheFirst/BCM/tree/5150ee84521fcd1cfbf1b77aea86f47cf21399dc)
- [Build instructions](https://github.com/PoloTheFirst/BCM/blob/v3.0.0-dev.13/docs/OPERATIONS.md) · [Authentication and notices](https://github.com/PoloTheFirst/BCM/blob/v3.0.0-dev.13/docs/integrations/APP_AUTH_PROTOTYPE.md)

### Known limitations

- [v2.7.0](https://github.com/PoloTheFirst/BCM/releases/tag/v2.7.0) remains the stable release. Android may block an in-place downgrade. Back up important workbooks before testing.
- Google Lens receives your chosen cover. Google controls whether SafeSearch can be changed. Some cards hide their source until opened. Only the visible part of a picture can be reused, at preview resolution.
- A live Google Drive or OneDrive save was not tested for this preview. Review the workbook and row before confirming any update. BCM does not run workbook macros.

**Version code/name: 2999913 / 3.0.0-dev.13.**
