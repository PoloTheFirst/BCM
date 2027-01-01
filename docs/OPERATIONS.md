<p align="center"><img src="../branding/bookcovermatcher-plus.svg" width="44" height="44" alt="BCM Plus open book"></p>

<h1 align="center">Build verification and recovery</h1>

<p align="center"><a href="../README.md">BCM Plus</a> · <a href="README.md">Guides</a> · <a href="STATUS.md">Release guide</a> · <a href="VERSIONS.md">Versions</a></p>

Run these commands at the repository root. Python 3 checks the release identity and documentation. Rust reads the committed OCR lockfile. JDK 21, the Android SDK and the repository Gradle wrapper are used for the Android tasks.

```sh
python3 tools/android_version.py
python3 -m unittest discover -s tools/tests -p test_android_version.py
python3 tools/docs/manage.py check
cargo test --locked --manifest-path native/ocr/Cargo.toml
bash gradlew :app:verifyPythonNativeWheels
bash gradlew :app:testGithubDebugUnitTest
```

If documentation is stale, inspect the authored change, run `python3 tools/docs/manage.py refresh` and review the generated diff. If the wheel check fails, compare the named file with `vendor/python-wheels/manifest.json` before repairing the dependency. A test failure in `githubDebug` can be isolated with Gradle's `--tests` option and the reported JVM test class. Keep the original workbook, application data and signing material intact during diagnosis. [Installation](guides/INSTALL.md) · [Distribution variants](guides/DISTRIBUTION_VARIANTS.md) · [Release workflow](maintainers/WORKFLOW.md)

## Desktop model tools

Use a fresh CPython 3.11–3.14 virtual environment and install all inputs together. The [desktop installer](../tools/desktop.in) includes the [registry pins](../tools/pypi/requirements.txt) and an immutable Pillow source archive. Installing the registry list alone can pull in vulnerable wheels through other dependencies. Install the [native build requirements](https://pillow.readthedocs.io/en/stable/installation/building-from-source.html) first, including the compiler, JPEG and zlib development libraries.

```sh
python -m pip install -r tools/desktop.in
python tools/verify_desktop.py
python -m pip check
```

The [Pillow advisory](https://github.com/python-pillow/Pillow/security/advisories/GHSA-rr9w-vmjp-9cg9) covers 13.0.0. The pinned [upstream snapshot](https://github.com/python-pillow/Pillow/commit/22b2bd09fdd6e26b8c40be9145b1f2c755fe2e1b) includes the [fix](https://github.com/python-pillow/Pillow/commit/f1d7ae17507a9131ee5f7599dd045a6ef4d40e08). Its development version alone cannot identify a fixed build. The verifier checks the installer’s recorded SHA-256. Keep the signed-image checks in both cover readers. Switch back to audited registry wheels when a fixed release supports every target. Android uses a separate native dependency set.

On Windows, use the x64 Visual Studio developer shell and the native libraries listed in the source build instructions. For each installed Python version from 3.11 to 3.14, run this PowerShell check in an empty workspace with the repository as the current directory. Any failed command stops the check.

```powershell
foreach ($version in '3.11','3.12','3.13','3.14') {
    $environment = Join-Path $env:TEMP ("bcm-" + [guid]::NewGuid())
    py "-$version" -m venv $environment
    if ($LASTEXITCODE) { throw "Python $version is unavailable" }
    $python = Join-Path $environment 'Scripts/python.exe'
    & $python -m pip install -r tools/desktop.in
    if ($LASTEXITCODE) { throw "Install failed for $version" }
    & $python tools/verify_desktop.py
    if ($LASTEXITCODE) { throw "Source mismatch for $version" }
    & $python -m pip check
    if ($LASTEXITCODE) { throw "Dependency conflict for $version" }
    & $python -m unittest discover -s tools/tests -p test_desktop_requirements.py
    if ($LASTEXITCODE) { throw "Image checks failed for $version" }
}
```

## Verify a published preview

Set the shell variable `archive` to the download directory. Run this from the matching edition with both annotated tags and both source commits available locally. Point the three options at a trusted build receipt, an unmodified GitHub release API response and the downloaded APK.

~~~sh
python3 tools/check_edition.py --edition plus --published --current \
  --receipt "$archive/BCM-Plus-receipt.json" --release-json "$archive/release.json" \
  --apk "$archive/BCM-Plus-v3.0.0-dev.20.apk"
~~~

Use the exact shipped commit for each edition. The shared annotated tag identifies BCM on google_play. Its changelog pins the separate BCM Plus commit on main. From dev.14, the annotated `-plus` source tag must point to that commit. Run the GitHub release check on the unsuffixed tag. Use the edition command above in each checkout to verify the source tag, signed APK and shared release together. The current check rejects local tracked edits, another commit or an earlier version. Keep the build receipt outside the commit it verifies.

The bundled receipt identifies dev.17. For historical verification, omit the current check and the receipt option to use it, or point the option to the trusted build receipt for another preview. Compare both editions independently against the [release index](reference/RELEASE_INDEX.md#verify-the-dev17-downloads).
