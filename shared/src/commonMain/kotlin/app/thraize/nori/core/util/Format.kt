package app.thraize.nori.core.util

private fun oneDecimal(v: Double): String {
    val tenths = (v * 10).toInt()
    return if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
}

/** 1234 -> "1.2k", 321164 -> "321k", 2_400_000 -> "2.4M" */
fun compactCount(n: Int): String = when {
    n >= 1_000_000 -> oneDecimal(n / 1_000_000.0) + "M"
    n >= 10_000 -> "${n / 1_000}k"
    n >= 1_000 -> oneDecimal(n / 1_000.0) + "k"
    else -> n.toString()
}

/** 9.326 -> "9.3" */
fun ratingText(v: Double): String = oneDecimal(v)

/** 1_500_000 -> "1.5 MB" (decimal units, like the OS storage screens). */
fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> oneDecimal(bytes / 1_000_000_000.0) + " GB"
    bytes >= 1_000_000L -> "${bytes / 1_000_000} MB"
    bytes >= 1_000L -> "${bytes / 1_000} KB"
    else -> "$bytes B"
}
