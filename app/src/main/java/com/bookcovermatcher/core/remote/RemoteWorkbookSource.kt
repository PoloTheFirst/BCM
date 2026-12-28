// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.core.remote

import java.io.OutputStream

/** The operations shared by file grants and browsable cloud sources. */
interface RemoteFileSource {
    /** Reads the metadata of one item, to decide whether the saved copy is still current. */
    suspend fun probe(itemId: String): RemoteResult<RemoteState>

    /**
     * Streams the item's content into [sink], reporting [onProgress] as it goes.
     *
     * The sink is the caller's: this member never decides where bytes land, never sees a file name that
     * matters, and never holds the workbook in memory. Cancellation of the calling coroutine aborts the
     * transfer.
     */
    suspend fun download(
        item: RemoteItem,
        sink: OutputStream,
        onProgress: (DownloadProgress) -> Unit = {},
    ): DownloadOutcome
}

/** OneDrive can additionally list folders. A Google Picker grant has no browsing API. */
interface RemoteWorkbookSource : RemoteFileSource {
    /** A null folder identifies the root. Validate any opaque page token before use. */
    suspend fun listFolder(folderId: String?, pageToken: String? = null): RemoteResult<RemoteListing>
}
