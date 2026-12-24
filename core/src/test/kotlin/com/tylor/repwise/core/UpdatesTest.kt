package com.tylor.repwise.core

import org.junit.Assert.*
import org.junit.Test

class UpdatesTest {
    @Test fun versionFromReleaseNotes() {
        assertEquals(7L, releaseVersionCode("Built from abc1234. versionCode=7\nTap to download."))
        assertNull(releaseVersionCode("Built from 5ec3fb9. On your phone, tap RepWise.apk."))
    }
}
