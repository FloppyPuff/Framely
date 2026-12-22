package com.framely.android.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSwitchAccessibilityServiceTest {

    @Test
    fun ignoredOverlayPackagesCoversColorOsSystemOverlays() {
        val ignored = AppSwitchAccessibilityService.IGNORED_OVERLAY_PACKAGES
        assertTrue("com.android.systemui" in ignored)
        assertTrue("com.oplus.safecenter" in ignored)
        assertTrue("com.coloros.smartsidebar" in ignored)
        assertTrue("com.oplus.keyboard" in ignored)
        assertTrue("com.coloros.floatassistant" in ignored)
        assertFalse("tv.danmaku.bili" in ignored)
        assertFalse("com.oplus.camera" in ignored)
        assertFalse("com.android.launcher" in ignored)
    }
}
