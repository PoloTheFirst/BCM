## v3.0.0-dev.10 (2026-12-13)

# Check both Android editions and preserve their release records

BCM Plus and BCM now share Android version code 2999910. This development update adds source checks for both editions and preserves the release notes for the APKs already available to users.

Release details
---------------

### Added

- Added separate project manifests for BCM Plus on `main` and BCM on `google_play`.
- Added Python and native OCR checks to the repository workflow, with tests for image URLs that point to local or shared networks.

### Changed

- Updated native OCR routines to check input sizes and numeric conversions.
- Archived the exact dev.9 changelog and recorded the source of the development instructions.

### Fixed

- Restored the Git helper used by the archive tests.
- Made the Android build instructions portable across checkout locations.

### Removed

- None.

### Tests

- The debug JVM suites passed 1,446 tests for BCM Plus and 1,271 for BCM. They skipped 16 and 12 tests respectively.
- Each edition passed 71 native tests and 11 Python tests. Three native tests that require model fixtures were ignored in each edition.

### Verified

- The version registry and build scripts agree on 3.0.0-dev.10 and code 2999910. Both Gradle checks verified the native Python wheels.
- Both dev.9 changelog archives match their edition tags byte for byte.

### Known limitations

- The earlier Android lint run reported 51 warnings for BCM Plus and 49 for BCM. This pass covered debug tests and source checks.
- The privacy ledger records the original and redacted checksums. Git history still retains the earlier copies.
- Verification covers local debug builds. Release signing, device upgrades and store submission remain untested.

**Version code/name: 2999910 / 3.0.0-dev.10.**
