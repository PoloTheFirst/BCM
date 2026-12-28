// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import com.bookcovermatcher.data.auth.BrowserAuthSessions
import org.junit.Assert.*
import org.junit.Test

class DriveModeDeviceTest {
    @Test fun googleCannotStartABrowserSession() {
        assertNull(BrowserAuthSessions.find("google"))
        assertSame(BrowserAuthSessions.microsoft, BrowserAuthSessions.find("microsoft"))
    }
}
