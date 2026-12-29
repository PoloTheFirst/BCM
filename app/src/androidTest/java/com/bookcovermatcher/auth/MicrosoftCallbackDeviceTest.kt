// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.auth

import android.content.ComponentName
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import net.openid.appauth.RedirectUriReceiverActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MicrosoftCallbackDeviceTest {
    @Suppress("DEPRECATION")
    @Test fun packagedReceiverUsesAppAuthThemeInsteadOfInheritingThePlatformTheme() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        fun theme(name: String) = app.packageManager.getActivityInfo(ComponentName(app, name), 0).themeResource
        val receiver = theme(RedirectUriReceiverActivity::class.java.name)
        // The platform theme crashes AppCompatActivity in onCreate, before OAuth state is checked.
        assertNotEquals(app.applicationInfo.theme, receiver)
        assertEquals(theme("net.openid.appauth.AuthorizationManagementActivity"), receiver)
        assertEquals("Theme.AppCompat.Translucent.NoTitleBar", app.resources.getResourceEntryName(receiver))
    }
}
