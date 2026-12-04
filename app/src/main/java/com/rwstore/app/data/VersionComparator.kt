package com.rwstore.app.data

/**
 * Compares GitHub release tags and Android versionName strings to determine
 * whether a remote release is newer than an installed version.
 */
object VersionComparator {

    private val leadingPrefixRegex = Regex("^[vVrR](?=\\d)")
    private val versionCoreRegex = Regex("(\\d+(?:\\.\\d+)*)")

    data class ParsedVersion(
        val numericParts: List<Long>,
        val prerelease: String?
    )

    fun normalize(raw: String): String {
        return raw.trim().replace(leadingPrefixRegex, "")
    }

    fun parse(raw: String): ParsedVersion? {
        val cleaned = normalize(raw)
        val match = versionCoreRegex.find(cleaned) ?: return null
        val core = match.groupValues[1]
        val parts = core.split('.').mapNotNull { it.toLongOrNull() }
        if (parts.isEmpty()) return null

        val remainder = cleaned.substring(match.range.last + 1)
        val prerelease = remainder
            .substringBefore('+') // ignore build metadata
            .trimStart('-', '_', ' ')
            .takeIf { it.isNotEmpty() }

        return ParsedVersion(parts, prerelease)
    }

    /**
     * Returns > 0 if [remote] is newer than [local],
     * 0 if they represent the same version,
     * < 0 if [remote] is older than [local].
     */
    fun compare(remote: String, local: String): Int {
        val normRemote = normalize(remote)
        val normLocal = normalize(local)
        if (normRemote.equals(normLocal, ignoreCase = true)) return 0

        val parsedRemote = parse(normRemote)
        val parsedLocal = parse(normLocal)

        if (parsedRemote != null && parsedLocal != null) {
            val maxLen = maxOf(parsedRemote.numericParts.size, parsedLocal.numericParts.size)
            for (i in 0 until maxLen) {
                val r = parsedRemote.numericParts.getOrElse(i) { 0L }
                val l = parsedLocal.numericParts.getOrElse(i) { 0L }
                if (r != l) return r.compareTo(l)
            }

            // Same numeric core: stable release > prerelease (e.g. 1.0.0 > 1.0.0-beta.1)
            val rPre = parsedRemote.prerelease
            val lPre = parsedLocal.prerelease
            return when {
                rPre == null && lPre == null -> 0
                rPre == null -> 1
                lPre == null -> -1
                else -> comparePrerelease(rPre, lPre)
            }
        }

        // Fallback for non-numeric tags (e.g. git SHAs or custom names): treat mismatch as newer
        return if (normRemote != normLocal) 1 else 0
    }

    fun isNewer(remote: String, local: String): Boolean = compare(remote, local) > 0

    private fun comparePrerelease(a: String, b: String): Int {
        val aParts = a.split('.', '-', '_')
        val bParts = b.split('.', '-', '_')
        val maxLen = maxOf(aParts.size, bParts.size)
        for (i in 0 until maxLen) {
            val ap = aParts.getOrNull(i) ?: return -1
            val bp = bParts.getOrNull(i) ?: return 1
            val aNum = ap.toLongOrNull()
            val bNum = bp.toLongOrNull()
            val cmp = when {
                aNum != null && bNum != null -> aNum.compareTo(bNum)
                else -> ap.compareTo(bp, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }
}
