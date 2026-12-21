package com.balalev.updroid

import com.balalev.updroid.data.source.AbiSelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AbiSelectorTest {

    @Test
    fun returnsNullWhenNoApkAssetsPresent() {
        val candidates = listOf(
            AbiSelector.ApkCandidate("checksums.sha256", "https://example.com/c.sha256"),
            AbiSelector.ApkCandidate("source.tar.gz", "https://example.com/s.tar.gz")
        )
        assertNull(AbiSelector.selectBestApk(candidates, listOf("arm64-v8a")))
    }

    @Test
    fun picksSingleApkDirectly() {
        val candidates = listOf(
            AbiSelector.ApkCandidate("UpDroid-v0.1.3.apk", "https://example.com/updroid.apk")
        )
        val selected = AbiSelector.selectBestApk(candidates, listOf("arm64-v8a"))
        assertEquals("UpDroid-v0.1.3.apk", selected?.fileName)
    }

    @Test
    fun picksHighestPriorityDeviceAbi() {
        val candidates = listOf(
            AbiSelector.ApkCandidate("app-universal.apk", "https://example.com/u.apk"),
            AbiSelector.ApkCandidate("app-armeabi-v7a.apk", "https://example.com/v7.apk"),
            AbiSelector.ApkCandidate("app-arm64-v8a.apk", "https://example.com/v8.apk")
        )
        val selected = AbiSelector.selectBestApk(candidates, listOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("app-arm64-v8a.apk", selected?.fileName)
    }

    @Test
    fun recognizesArm64AndAarch64Aliases() {
        val candidates = listOf(
            AbiSelector.ApkCandidate("app-x86_64.apk", "https://example.com/x86.apk"),
            AbiSelector.ApkCandidate("app-aarch64-release.apk", "https://example.com/a64.apk")
        )
        val selected = AbiSelector.selectBestApk(candidates, listOf("arm64-v8a"))
        assertEquals("app-aarch64-release.apk", selected?.fileName)
    }

    @Test
    fun fallsBackToUniversalOrNoarch() {
        val candidates = listOf(
            AbiSelector.ApkCandidate("app-x86_64.apk", "https://example.com/x86.apk"),
            AbiSelector.ApkCandidate("app-universal.apk", "https://example.com/u.apk")
        )
        val selected = AbiSelector.selectBestApk(candidates, listOf("arm64-v8a"))
        assertEquals("app-universal.apk", selected?.fileName)
    }

    @Test
    fun supportsSplitArchiveExtensions() {
        val candidates = listOf(
            AbiSelector.ApkCandidate("notes.txt", "https://example.com/n.txt"),
            AbiSelector.ApkCandidate("bundle-arm64.apks", "https://example.com/b.apks")
        )
        val selected = AbiSelector.selectBestApk(candidates, listOf("arm64-v8a"))
        assertEquals("bundle-arm64.apks", selected?.fileName)
    }
}
