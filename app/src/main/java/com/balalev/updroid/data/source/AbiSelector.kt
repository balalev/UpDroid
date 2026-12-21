package com.balalev.updroid.data.source

object AbiSelector {

    data class ApkCandidate(
        val fileName: String,
        val downloadUrl: String,
        val sizeBytes: Long? = null
    )

    private val knownAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

    /**
     * Picks the best matching APK from [candidates] for the device's [deviceAbis].
     * Prefers an exact match for the highest-priority device ABI, then universal/noarch APKs,
     * and excludes APKs explicitly built for an incompatible ABI.
     */
    fun selectBestApk(
        candidates: List<ApkCandidate>,
        deviceAbis: List<String>
    ): ApkCandidate? {
        val apkCandidates = candidates.filter {
            val lower = it.fileName.lowercase()
            lower.endsWith(".apk") || lower.endsWith(".apks") || lower.endsWith(".xapk")
        }
        if (apkCandidates.isEmpty()) return null
        if (apkCandidates.size == 1) return apkCandidates.first()

        // Try exact ABI match in device preference order
        for (abi in deviceAbis) {
            val match = apkCandidates.firstOrNull { candidate ->
                val lower = candidate.fileName.lowercase()
                lower.contains(abi.lowercase()) ||
                    (abi == "arm64-v8a" && (lower.contains("arm64") || lower.contains("aarch64"))) ||
                    (abi == "armeabi-v7a" && (lower.contains("armv7") || lower.contains("armeabi")))
            }
            if (match != null) return match
        }

        // Next prefer universal / all / noarch builds
        val universal = apkCandidates.firstOrNull { candidate ->
            val lower = candidate.fileName.lowercase()
            lower.contains("universal") || lower.contains("all") || lower.contains("noarch")
        }
        if (universal != null) return universal

        // Otherwise pick an APK that doesn't mention any incompatible ABI
        val neutral = apkCandidates.firstOrNull { candidate ->
            val lower = candidate.fileName.lowercase()
            knownAbis.none { abi -> lower.contains(abi) } &&
                !lower.contains("arm64") &&
                !lower.contains("armv7") &&
                !lower.contains("x86")
        }
        return neutral ?: apkCandidates.first()
    }
}
