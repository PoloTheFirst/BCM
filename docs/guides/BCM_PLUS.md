<p align="center"><img src="../../branding/bookcovermatcher-plus.svg" width="44" height="44" alt="BCM Plus open book"></p>

<h1 align="center">First match in BCM Plus</h1>

<p align="center"><a href="../../README.md">BCM Plus</a> · <a href="../README.md">Guides</a> · <a href="../STATUS.md">Release guide</a> · <a href="../VERSIONS.md">Versions</a></p>

Look for **BCM Plus** above the setup card. The GitHub edition includes catalogue plugins. These screens show the Android v3 series on `main`.

## Prepare the image model

If Home already lets you select a workbook, skip to the first match. If **Set up the image model** appears, choose **Import model file** and select `openclip_image.onnx`. The model compares covers on your device. It is separate from the engine that reads text.

<p align="center"><a href="../ui/setup-light.png"><img src="../ui/setup-light.png" width="264" alt="BCM Plus phone setup with Import model file above the navigation bar"></a></p>

<p align="center"><em>On a phone, the import button sits just above Home.</em></p>

<details>
<summary>Find the same controls on a wide display</summary>

<p align="center"><a href="../ui/setup-dark.png"><img src="../ui/setup-dark.png" width="675" alt="BCM Plus landscape display with the setup card above the navigation bar"></a></p>

<p align="center"><em>Scroll the setup card if the import button falls below the visible area.</em></p>

</details>

## Compare one cover

1. On **Home**, tap **Choose file** and open an `.xlsx` or `.xlsm` workbook. Select a small cell range with cover pictures.
2. Tap **Choose image** and select a cover you recognize. For a camera capture, frame the book and tap **Scan Book Cover**.
3. Tap **Link &amp; Find Top 5**. Open **Search → Workbook** and compare the cell address of the best match with the workbook.
4. If the expected book is missing, check the worksheet and range before changing recognition settings. A comparison alone does not save a session.

## Choose a catalogue

Open **Plugins** and check the marketplace and group switches. On a fresh Plus installation the five groups are enabled. Pausing the marketplace keeps the group choices. If you removed a group, select **Restore** to bring it back from the APK.

Under **More**, review **Use online services** and **Search after reading the cover** before trying an online lookup. The offline comparison works with both switches off. See [bundled plugins](BUNDLED_PLUGINS.md) for the provider groups and how to restore the marketplace.

## Switching editions

The editions share an Android application ID. Back up your library before switching and check [installation and signing](INSTALL.md). For the other edition, open the [BCM first match guide](https://github.com/PoloTheFirst/BookCoverMatcher/blob/google_play/docs/guides/BCM_PLAY.md).

[Full user guide](USER_GUIDE.md) · [Edition and update history](DISTRIBUTION_VARIANTS.md)
