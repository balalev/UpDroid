package com.balalev.updroid

import com.balalev.updroid.domain.VersionComparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionComparatorTest {

    @Test
    fun rejectsSameVersionWithHigherMultiAbiVersionCode() {
        assertFalse(VersionComparator.isNewer(100, "591.1.0.72.94", 105, "591.1.0.72.94"))
        assertFalse(VersionComparator.isNewer(10, "v1.5.0", 20, "1.5.0"))
    }

    @Test
    fun rejectsVersionNameDowngradeEvenWhenVersionCodeIsHigher() {
        assertFalse(VersionComparator.isNewer(100, "3.7.2", 200, "1.9.9"))
        assertFalse(VersionComparator.isNewer(100, "12.53.0-prod.01", 200, "12.43.0-prod.01"))
        assertFalse(VersionComparator.isNewer(100, "5.2649.1", 200, "5.2632.1"))
        assertFalse(VersionComparator.isNewer(100, "8.4.0", 200, "1.6.1"))
    }

    @Test
    fun acceptsValidUpgradeWithHigherVersionCodeAndVersionName() {
        assertTrue(VersionComparator.isNewer(100, "6.2.2", 101, "6.2.3"))
        assertTrue(VersionComparator.isNewer(3, "0.1.2", 4, "0.1.3"))
    }

    @Test
    fun rejectsLowerVersionCodeEvenIfVersionNameLooksNewer() {
        assertFalse(VersionComparator.isNewer(101, "1.0.0", 100, "2.0.0"))
    }

    @Test
    fun comparesSemverStringsWhenRemoteVersionCodeIsZero() {
        assertTrue(VersionComparator.isNewer(10, "1.9.9", 0, "v1.10.0"))
        assertTrue(VersionComparator.isNewer(10, "0.1.2", 0, "v0.1.3"))
        assertTrue(VersionComparator.isNewer(10, "2.0.0-beta1", 0, "2.0.0"))
        assertFalse(VersionComparator.isNewer(10, "2.1.0", 0, "v2.0.9"))
        assertFalse(VersionComparator.isNewer(10, "1.5.0", 0, "1.5.0"))
    }

    @Test
    fun handlesBuildMetadataAndPrefixes() {
        assertEquals(0, VersionComparator.compareVersionNames("v1.2.3+build45", "1.2.3"))
        assertEquals(0, VersionComparator.compareVersionNames("release-2.0.0", "V2.0.0"))
        assertTrue(VersionComparator.compareVersionNames("2.0.1", "2.0.0+999") > 0)
    }

    @Test
    fun rejectsRemoteVersionWithNoDigits() {
        assertFalse(VersionComparator.isNewer(1, "1.0.0", 0, "latest"))
        assertFalse(VersionComparator.isNewer(1, "1.0.0", 2, ""))
    }

    @Test
    fun detectsPreReleaseVersionsAccurately() {
        assertTrue(VersionComparator.isPreRelease("2.0.0-beta1"))
        assertTrue(VersionComparator.isPreRelease("1.0.0-alpha"))
        assertTrue(VersionComparator.isPreRelease("1.2.3-rc2"))
        assertTrue(VersionComparator.isPreRelease("3.0.0-canary.4"))
        assertTrue(VersionComparator.isPreRelease("2026.12.21-nightly"))
        assertTrue(VersionComparator.isPreRelease("1.0-preview2"))
        assertTrue(VersionComparator.isPreRelease("1.0.0-dev3"))
        assertTrue(VersionComparator.isPreRelease("158.0.0", "Chrome Beta 158.0.0"))
    }

    @Test
    fun doesNotFlagNormalAppNamesAsPreRelease() {
        assertFalse(VersionComparator.isPreRelease("158.0.8127.42", "Chrome"))
        assertFalse(VersionComparator.isPreRelease("1.2.3", "Alphabet App"))
        assertFalse(VersionComparator.isPreRelease("4.5.6", "Developer Tools"))
        assertFalse(VersionComparator.isPreRelease("0.1.3", "UpDroid"))
    }
}
