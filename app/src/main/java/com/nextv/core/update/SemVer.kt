package com.nextv.core.update

/**
 * Lightweight semantic version parser and comparator supporting optional `v`/`V` prefixes,
 * `major.minor` or `major.minor.patch` triples, and optional pre-release tags.
 */
data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null,
) : Comparable<SemVer> {

    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)

        val thisPre = preRelease
        val otherPre = other.preRelease
        if (thisPre == null && otherPre == null) return 0
        // Stable release (no pre-release) ranks higher than a pre-release of the same version triple.
        if (thisPre == null) return 1
        if (otherPre == null) return -1
        return comparePreRelease(thisPre, otherPre)
    }

    private fun comparePreRelease(a: String, b: String): Int {
        val partsA = a.split('.')
        val partsB = b.split('.')
        val count = minOf(partsA.size, partsB.size)
        for (i in 0 until count) {
            val pa = partsA[i]
            val pb = partsB[i]
            val numA = pa.toIntOrNull()
            val numB = pb.toIntOrNull()
            val cmp = when {
                numA != null && numB != null -> numA.compareTo(numB)
                numA != null -> -1
                numB != null -> 1
                else -> pa.compareTo(pb, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return partsA.size.compareTo(partsB.size)
    }

    companion object {
        private val SEMVER_REGEX = Regex(
            pattern = """^[vV]?(\d+)\.(\d+)(?:\.(\d+))?(?:-([0-9A-Za-z.-]+))?(?:\+[0-9A-Za-z.-]+)?$""",
        )

        fun parse(raw: String): SemVer? {
            val trimmed = raw.trim()
            val match = SEMVER_REGEX.matchEntire(trimmed) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: return null
            val patch = match.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
            val preRelease = match.groupValues[4].takeIf { it.isNotEmpty() }
            return SemVer(
                major = major,
                minor = minor,
                patch = patch,
                preRelease = preRelease,
            )
        }

        fun isNewer(remoteVersion: String, currentVersion: String): Boolean {
            val remote = parse(remoteVersion) ?: return false
            val current = parse(currentVersion) ?: return false
            return remote > current
        }
    }
}
