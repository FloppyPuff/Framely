package com.framely.android.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingGuideTest {

    @Test
    fun onboardingStepsHaveThreeWellFormedPages() {
        assertEquals(3, OnboardingSteps.size)
        OnboardingSteps.forEach { step ->
            assertTrue(step.badge.isNotBlank())
            assertTrue(step.title.isNotBlank())
            assertTrue(step.subtitle.isNotBlank())
            assertTrue(step.tips.size >= 2)
            step.tips.forEach { tip ->
                assertTrue(tip.title.isNotBlank())
                assertTrue(tip.detail.isNotBlank())
            }
        }
    }
}
