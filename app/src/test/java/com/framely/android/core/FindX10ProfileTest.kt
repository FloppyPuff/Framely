package com.framely.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FindX10ProfileTest {

    @Test
    fun lockStrategyDefaultsAndMigratesLegacyFriendly70ToUltra150() {
        assertEquals(LockStrategy.ULTRA_150, LockStrategy.fromCode(null))
        assertEquals(LockStrategy.ULTRA_150, LockStrategy.fromCode(""))
        assertEquals(LockStrategy.ULTRA_150, LockStrategy.fromCode("ultra_150"))
        assertEquals(LockStrategy.ULTRA_150, LockStrategy.fromCode("friendly_70"))
        assertEquals(LockStrategy.STRONG_140, LockStrategy.fromCode("strong_140"))
    }

    @Test
    fun suppressAdfrMatchesStrategyPriority() {
        assertTrue(LockStrategy.ULTRA_150.suppressAdfr)
        assertFalse(LockStrategy.STRONG_140.suppressAdfr)
        assertEquals(150, LockStrategy.ULTRA_150.priority)
        assertEquals(140, LockStrategy.STRONG_140.priority)
    }
}
