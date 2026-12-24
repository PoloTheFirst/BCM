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
