package com.rwstore.app

import com.rwstore.app.data.VersionComparator
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionComparatorTest {

    @Test
    fun semverMajorMinorPatchComparison() {
        assertTrue(VersionComparator.isNewer("v1.1.0", "1.0.0"))
        assertTrue(VersionComparator.isNewer("v2.0.0", "v1.9.9"))
        assertTrue(VersionComparator.isNewer("1.0.1", "1.0.0"))
        assertFalse(VersionComparator.isNewer("v1.0.0", "1.0.0"))
        assertFalse(VersionComparator.isNewer("v1.0.0", "1.2.0"))
    }

    @Test
    fun prereleaseComparison() {
        assertTrue(VersionComparator.isNewer("v1.0.0", "1.0.0-beta.1"))
        assertTrue(VersionComparator.isNewer("v1.0.0-beta.2", "1.0.0-beta.1"))
        assertFalse(VersionComparator.isNewer("v1.0.0-beta.1", "1.0.0"))
    }

    @Test
    fun dateStyleAndPrefixedTags() {
        assertTrue(VersionComparator.isNewer("release-2026.05.01", "2026.04.15"))
        assertFalse(VersionComparator.isNewer("v2026.04.15", "2026.04.15"))
    }
}
