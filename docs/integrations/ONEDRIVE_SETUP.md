<p align="center"><img src="../../branding/bookcovermatcher.svg" width="44" height="44" alt="BCM open book"></p>

<h1 align="center">Personal OneDrive in BCM</h1>

<p align="center"><a href="../../README.md">BCM</a> · <a href="../README.md">Guides</a> · <a href="../STATUS.md">Release guide</a> · <a href="../VERSIONS.md">Versions</a></p>

This guide covers the unreleased **3.0.0-dev.11** Play checkout. See [Personal OneDrive](../guides/USER_GUIDE.md#personal-onedrive) for the phone workflow.

## Registration and authentication

1. Verify that the existing Microsoft Entra registration supports personal accounts. BCM uses the `consumers` authority. Keep the public `Application_ID` and exact `Redirect_URL` in the ignored repository-root `.env`. A client secret does not belong in the APK.
2. Match the registered public-client redirect to the installed Android package and signer. Keep the registered value intact for the [authorization code flow](https://learn.microsoft.com/en-us/entra/identity-platform/v2-oauth2-auth-code-flow). Gradle supplies the parsed redirect to Android. AppAuth creates a fresh state and PKCE verifier for the browser request.
3. Browsing requests `Files.Read`, `User.Read` and `offline_access`. The browser session and token refresh state stay in app memory. Signing out of BCM ends this session and keeps saved workbooks. Microsoft and the browser manage their own cookies.
4. A reviewed update requests `Files.ReadWrite` and `User.Read` separately. This grant can cover other files in the account. BCM checks the account key and targets only the linked item. The [Graph content endpoint](https://learn.microsoft.com/en-us/graph/api/driveitem-put-content?view=graph-rest-1.0) supports direct updates up to 250 MB.

## Sign-in succeeds and folders load, but downloading fails

Graph lists a folder and delivers file contents through separate requests. Treat a rejection from file storage separately from a Graph authentication failure. Do not broaden permissions to troubleshoot a read failure.

- Check that the account still has access to the exact workbook. A failed metadata check can require a new sign-in.
- `GraphHttp` accepts direct content or a validated temporary download URL. Its recovery attempts are bounded. It does not forward a Graph bearer token to the storage host or restart a partial stream.
- Keep temporary URLs, keys and response bodies out of logs. For diagnostics, record the stage and sanitized error class.
- If available, **Open Android Files** can select a document from the provider instead. This creates a separate document link.

## Verify a linked update

Use [local workbook fixtures](APP_AUTH_PROTOTYPE.md#local-checks). Verify that an account mismatch, cancelled consent or changed file blocks the write. Check the original before retrying an uncertain result. A confirmed update replaces the workbook, while **Save a separate copy** leaves the original in place.

See the [Graph download reference](https://learn.microsoft.com/en-us/graph/api/driveitem-get-content?view=graph-rest-1.0) and the [original registration report](../history/android/v2.6.0-dev.1/release/reports/v2.6.0-dev.1-ag.md) for background.

[Earlier registration, MSAL and delivery troubleshooting records](https://github.com/PoloTheFirst/BCM/blob/82e211e57325e9881150a5a0d78aba6d29e161c3/docs/integrations/ONEDRIVE_SETUP.md)
