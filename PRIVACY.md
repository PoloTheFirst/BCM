# Contributor privacy review

The [Android privacy policy](PRIVACY_POLICY.md) is the canonical disclosure packaged in the application. Use this guide when reviewing a code change that touches workbook data, images, accounts or an online provider.

## Data Collection

Identify what a changed feature reads, its trigger, its local storage and its deletion behavior. Use a synthetic workbook and images for verification. Follow the policy sections on local device data, Google Drive and OneDrive for the behavior disclosed to users.

## Third-Party Services

For each affected service, identify what is sent, the destination, the initiating user action and the applicable edition. Compare the implementation with the policy's optional services section, the [AppAuth guide](docs/integrations/APP_AUTH_PROTOTYPE.md) and the [third-party notices](THIRD_PARTY_NOTICES.md). Coordinate disclosure changes through the [maintainer workflow](docs/maintainers/WORKFLOW.md).
