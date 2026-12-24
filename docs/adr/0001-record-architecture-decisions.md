# Build-time distribution variants

## Context

BCM and BCM Plus share the Android application identity, workbook formats and core matching code. Their distributions expose different provider sets. Builds and verification therefore need an explicit flavor.

## Decision

Maintain the distribution split in the Android Gradle configuration. This checkout uses the `main` track and the `github` flavor for BCM Plus. Record subsequent decisions that affect distribution, signing or data compatibility alongside this one. [Distribution guide](../guides/DISTRIBUTION_VARIANTS.md)

## Consequences

Check the selected flavor when reporting a test result. A successful unit suite covers that build variant. Cross-edition updates also require matching signing identity and a separate verification of existing user data.
