// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.ocr

import com.bookcovermatcher.data.OnlineSearchPrefs

/**
 * The OCR engines the Online tab can use for **READ THE COVER**.
 *
 * This is the single place that turns a stored preference value into something the app can act on
 * and display, so the UI, the controller and the prefs file cannot drift apart:
 *
 * | Enum | Stored id | Shown as |
 * |---|---|---|
 * | [CHROME_LENS] | `python` (legacy value, kept for upgrades) | Chrome Lens |
 * | [PADDLE_OCR] | `rust` | PaddleOCR (PP-OCRv6 Medium) |
 *
 * ### Aliases and unknown values
 *
 * New and unknown preferences resolve to on-device reading. Saved choices remain explicit.
 */
enum class OcrEngineChoice(
    /** The value stored in `OnlineSearchPrefs.ocrEngine`. */
    val id: String,
    /** The full, human-readable name used wherever there is room for it. */
    val label: String,
    /** The short name used in sentences ("Reading the cover with …"). */
    val shortLabel: String,
) {
    CHROME_LENS(OnlineSearchPrefs.ENGINE_PYTHON, "Chrome Lens", "Chrome Lens"),
    PADDLE_OCR(OnlineSearchPrefs.ENGINE_RUST, "PaddleOCR (PP-OCRv6 Medium)", "PaddleOCR");

    /** True for the native engine, false for the shipped Python one. */
    val isPaddle: Boolean get() = this == PADDLE_OCR

    companion object {
        /** Existing installations and new installations both start here. */
        val DEFAULT: OcrEngineChoice = PADDLE_OCR

        /** Every choice, in the order the selector shows them (default first). */
        val ALL: List<OcrEngineChoice> = listOf(PADDLE_OCR, CHROME_LENS)

        /** Resolves a stored value; see the class documentation for the alias rules. */
        fun fromId(id: String?): OcrEngineChoice = when (id?.trim()?.lowercase()) {
            "rust", "paddle", "paddleocr", "paddle_ocr", "ppocr" -> PADDLE_OCR
            "python", "chrome_lens", "lens" -> CHROME_LENS
            else -> DEFAULT
        }
    }
}
