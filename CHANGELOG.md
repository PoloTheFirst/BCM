## v3.0.0-dev.11 (2026-12-24)

# Find both Android editions in BCM

BCM and BCM Plus now share the [BCM repository](https://github.com/PoloTheFirst/BCM). This development build keeps the existing Android identity.

Release details
---------------

### Added

- A pronunciation guide for BCM, /ˈbek.əm/, appears in the README.

### Changed

- Both editions use version code 2999911. The standard edition stays on `google_play` and Plus stays on `main`.

### Fixed

- The edition checker and current links use the new repository name.

### Removed

- No app features were removed.

### Tests

- Check edition selection, preview filenames and version codes with the Android tooling tests.

### Verified

- The repository identity, branches, tags and v2.7.0 release ID matched before and after the rename.

### Known limitations

- This is unreleased source. The shared preview remains v3.0.0-dev.9.

**Version code/name: 2999911 / 3.0.0-dev.11.**
