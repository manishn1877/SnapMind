package app.snapmind.core

import java.io.InputStream
import java.security.MessageDigest

/** Semantic version such as 2.0.0 or v2.1.0-beta.1. Pre-releases sort below the final release. */
data class Version(val major: Int, val minor: Int, val patch: Int, val pre: String = "") : Comparable<Version> {
    override fun compareTo(other: Version): Int {
        compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch }).let { if (it != 0) return it }
        if (pre == other.pre) return 0
        if (pre.isEmpty()) return 1
        if (other.pre.isEmpty()) return -1
        val a = pre.split('.'); val b = other.pre.split('.')
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrNull(i) ?: return -1
            val y = b.getOrNull(i) ?: return 1
            val xn = x.toIntOrNull(); val yn = y.toIntOrNull()
            val c = when {
                xn != null && yn != null -> xn.compareTo(yn)
                xn != null -> -1
                yn != null -> 1
                else -> x.compareTo(y)
            }
            if (c != 0) return c
        }
        return 0
    }

    val isStable get() = pre.isEmpty()
    override fun toString() = "$major.$minor.$patch" + if (pre.isEmpty()) "" else "-$pre"

    companion object {
        private val re = Regex("""^v?(\d+)(?:\.(\d+))?(?:\.(\d+))?(?:-([0-9A-Za-z.-]+))?(?:\+[0-9A-Za-z.-]+)?$""")
        fun parse(text: String?): Version? {
            val m = re.matchEntire(text?.trim() ?: return null) ?: return null
            return Version(
                m.groupValues[1].toIntOrNull() ?: return null,
                m.groupValues[2].ifEmpty { "0" }.toIntOrNull() ?: return null,
                m.groupValues[3].ifEmpty { "0" }.toIntOrNull() ?: return null,
                m.groupValues[4],
            )
        }
    }
}

object UpdateCheck {
    /** True only when [latest] parses and is strictly newer; unparsable input never offers an update. */
    fun isNewer(current: String, latest: String, allowPrerelease: Boolean = false): Boolean {
        val c = Version.parse(current) ?: return false
        val l = Version.parse(latest) ?: return false
        if (!l.isStable && !allowPrerelease) return false
        return l > c
    }

    /** Picks the APK for this device: its first supported ABI, otherwise the universal build. */
    fun pickApk(assetNames: List<String>, supportedAbis: List<String>): String? {
        val apks = assetNames.filter { it.endsWith(".apk", ignoreCase = true) && !it.contains("debug", ignoreCase = true) }
        for (abi in supportedAbis) apks.firstOrNull { it.contains(abi, ignoreCase = true) }?.let { return it }
        return apks.firstOrNull { it.contains("universal", ignoreCase = true) }
    }
}

object Checksums {
    /** Parses `sha256sum` output ("<hex>  <name>" or "<hex> *<name>"). */
    fun parse(text: String): Map<String, String> = text.lineSequence().mapNotNull {
        Regex("""^([0-9a-fA-F]{64})\s+\*?(.+?)\s*$""").matchEntire(it.trim())?.let { m ->
            m.groupValues[2].substringAfterLast('/') to m.groupValues[1].lowercase()
        }
    }.toMap()

    fun sha256(input: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun matches(actualHex: String, expectedHex: String?): Boolean =
        expectedHex != null && expectedHex.length == 64 && actualHex.equals(expectedHex, ignoreCase = true)
}
