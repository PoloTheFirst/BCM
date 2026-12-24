<p align="center"><img src="../../branding/bookcovermatcher.svg" width="44" height="44" alt="BCM open book"></p>

<h1 align="center">First match in BCM</h1>

<p align="center"><a href="../../README.md">BCM</a> · <a href="../README.md">Guides</a> · <a href="../STATUS.md">Release guide</a> · <a href="../VERSIONS.md">Versions</a></p>

Look for **BCM** above the setup card. This is the edition intended for Google Play. Check the installation guide for available builds. These screens show the Android v3 series on `google_play`.

## Prepare the image model

If Home already lets you select a workbook, skip to the first match. If **Set up the image model** appears, choose **Import model file** and select `openclip_image.onnx`. The model compares covers on your device. It is separate from the engine that reads text.

<p align="center"><a href="../ui/setup-light.png"><img src="../ui/setup-light.png" width="264" alt="BCM phone setup with Import model file above the navigation bar"></a></p>

<p align="center"><em>On a phone, the import button sits just above Home.</em></p>

<details>
<summary>Find the same controls on a wide display</summary>

<p align="center"><a href="../ui/setup-dark.png"><img src="../ui/setup-dark.png" width="675" alt="BCM landscape display with the setup card above the navigation bar"></a></p>

<p align="center"><em>Scroll the setup card if the import button falls below the visible area.</em></p>

</details>

## Compare one cover

1. On **Home**, tap **Choose file** and open an `.xlsx` or `.xlsm` workbook. Select a small cell range with cover pictures.
2. Tap **Choose image** and select a cover you recognize. For a camera capture, frame the book and tap **Scan Book Cover**.
3. Tap **Link &amp; Find Top 5**. Open **Search → Workbook** and compare the cell address of the best match with the workbook.
4. If the expected book is missing, check the worksheet and range before changing recognition settings. A comparison alone does not save a session.

## Choose how to read text

Select **PaddleOCR** under **OCR engine** for on-device recognition. For **Chrome Lens**, enable **Use online services** first. Lens sends the selected cover to Google.

An empty **Plugins** list is expected. This edition has no public catalogue search providers. Saved catalogue results from Plus stay in storage but are unavailable here. You can still compare workbook covers.

## Switching editions

The editions share an Android application ID. Back up your library before switching and check [installation and signing](INSTALL.md). For the other edition, open the [BCM Plus first match guide](https://github.com/PoloTheFirst/BookCoverMatcher/blob/main/docs/guides/BCM_PLUS.md).

[Full user guide](USER_GUIDE.md) · [Edition and update history](DISTRIBUTION_VARIANTS.md)
