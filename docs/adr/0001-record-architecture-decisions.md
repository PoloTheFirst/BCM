<p align="center"><img src="../../branding/bookcovermatcher-plus.svg" width="44" height="44" alt="BCM Plus open book"></p>

<h1 align="center">Build-time distribution variants</h1>

<p align="center"><a href="../../README.md">BCM Plus</a> · <a href="../README.md">Guides</a> · <a href="../ARCHITECTURE.md">Architecture</a> · <a href="../VERSIONS.md">Versions</a></p>

**Status:** accepted

## Context

BCM and BCM Plus share the Android application identity, workbook formats and core matching code. Their distributions expose different provider sets. Builds and verification therefore need an explicit flavor.

## Decision

Maintain the distribution split in the Android Gradle configuration. This checkout uses the `main` track and the `github` flavor for BCM Plus. Record subsequent decisions that affect distribution, signing or data compatibility alongside this one. [Distribution guide](../guides/DISTRIBUTION_VARIANTS.md)

## Consequences

Check the selected flavor when reporting a test result. A successful unit suite covers that build variant. Cross-edition updates also require matching signing identity and a separate verification of existing user data.
