package app.fen.update

object UpdateVersion {

    fun normalize(version: String): String =
        version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .trim()

    fun segments(version: String): List<Int> {
        val parts = normalize(version)
            .split('.')
            .map { it.trim().toIntOrNull() ?: 0 }
        return parts + List((3 - parts.size).coerceAtLeast(0)) { 0 }
    }

    fun isNewer(remote: String, local: String): Boolean {
        val remoteParts = segments(remote)
        val localParts = segments(local)
        val size = maxOf(remoteParts.size, localParts.size)
        for (index in 0 until size) {
            val remotePart = remoteParts.getOrElse(index) { 0 }
            val localPart = localParts.getOrElse(index) { 0 }
            if (remotePart != localPart) return remotePart > localPart
        }
        return false
    }
}
