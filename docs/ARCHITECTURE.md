<p align="center"><img src="../branding/bookcovermatcher-plus.svg" width="44" height="44" alt="BCM Plus open book"></p>

<h1 align="center">BCM Plus architecture</h1>

<p align="center"><a href="../README.md">BCM Plus</a> · <a href="README.md">Guides</a> · <a href="STATUS.md">Release guide</a> · <a href="VERSIONS.md">Versions</a></p>

## System Overview

The Android app opens a workbook, indexes its cover images and matches an image from the camera or picker against that index. Its Kotlin UI handles workbook selection and review. The Rust library in `native/ocr` provides text detection and recognition through JNI. Gradle selects the distribution flavor at build time. This checkout follows `main` and uses `githubDebug` for development. [Implementation notes](reference/ARCHITECTURE.md) · [Native OCR](reference/NATIVE_OCR_ANDROID.md)

## Trust & Data Boundaries

Local workbook files and images come from explicit user selections. Cloud imports use separate provider authorization. Optional online searches have service-specific data flows. Use synthetic inputs for tests and consult the packaged policy before extending a provider. [AppAuth integration](integrations/APP_AUTH_PROTOTYPE.md) · [Privacy policy](../PRIVACY_POLICY.md) · [Distribution variants](guides/DISTRIBUTION_VARIANTS.md)
