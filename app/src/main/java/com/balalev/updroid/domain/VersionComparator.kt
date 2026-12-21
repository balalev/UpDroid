package com.balalev.updroid.domain

object VersionComparator {

    private val preReleaseRegex = Regex(
        pattern = """(?:^|[\s._\-+(])(alpha\d*|beta\d*|canary\d*|dev\d*|nightly\d*|preview\d*|snapshot\d*|unstable|rc\d*|pre\d*)(?:$|[\s._\-+)])""",
        option = RegexOption.IGNORE_CASE
    )

    /**
     * Returns true if the version string or release title indicates an alpha, beta,
     * canary, dev, nightly, or RC pre-release build.
     */
    fun isPreRelease(versionName: String, releaseTitle: String = ""): Boolean {
        return preReleaseRegex.containsMatchIn(versionName) ||
            (releaseTitle.isNotBlank() && preReleaseRegex.containsMatchIn(releaseTitle))
    }

    /**
     * Returns true if the remote release is strictly newer than the installed version.
     */
    fun isNewer(
        installedVersionCode: Long,
        installedVersionName: String,
        remoteVersionCode: Long,
        remoteVersionName: String
    ): Boolean {
        if (remoteVersionCode > 0L && installedVersionCode > 0L) {
            return remoteVersionCode > installedVersionCode
        }
        if (remoteVersionName.none { it.isDigit() }) return false
        return compareVersionNames(remoteVersionName, installedVersionName) > 0
    }

    /**
     * Compares two version strings like "v2.10.1", "2.9.4-beta1", "2026.02.1".
     * Returns > 0 if [a] > [b], < 0 if [a] < [b], 0 if equal.
     */
    fun compareVersionNames(a: String, b: String): Int {
        val cleanA = normalize(a)
        val cleanB = normalize(b)
        if (cleanA == cleanB) return 0

        val partsA = splitNumericAndPreRelease(cleanA)
        val partsB = splitNumericAndPreRelease(cleanB)

        val maxLen = maxOf(partsA.numbers.size, partsB.numbers.size)
        for (i in 0 until maxLen) {
            val numA = partsA.numbers.getOrElse(i) { 0L }
            val numB = partsB.numbers.getOrElse(i) { 0L }
            if (numA != numB) return numA.compareTo(numB)
        }

        // Release beats pre-release (e.g. 1.0.0 > 1.0.0-beta)
        val preA = partsA.preRelease
        val preB = partsB.preRelease
        return when {
            preA == null && preB == null -> 0
            preA == null -> 1
            preB == null -> -1
            else -> preA.compareTo(preB, ignoreCase = true)
        }
    }

    private fun normalize(raw: String): String {
        return raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .removePrefix("release-")
            .removePrefix("rel-")
            .substringBefore("+") // ignore build metadata
            .trim()
    }

    private data class ParsedVersion(
        val numbers: List<Long>,
        val preRelease: String?
    )

    private fun splitNumericAndPreRelease(version: String): ParsedVersion {
        val dashIdx = version.indexOf('-')
        val mainPart = if (dashIdx >= 0) version.substring(0, dashIdx) else version
        val prePart = if (dashIdx >= 0) version.substring(dashIdx + 1).ifBlank { null } else null

        val numbers = mainPart.split('.', '_')
            .mapNotNull { token ->
                val digits = token.takeWhile { it.isDigit() }
                digits.toLongOrNull()
            }

        return ParsedVersion(numbers = numbers, preRelease = prePart)
    }
}
