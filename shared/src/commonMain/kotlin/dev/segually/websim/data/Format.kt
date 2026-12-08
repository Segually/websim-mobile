package dev.segually.websim.data

import kotlin.math.roundToLong

/** One decimal place ("%.1f" is JVM-only, and this has to compile for iOS too). Non-negative values only. */
fun oneDecimal(v: Double): String {
    val tenths = (v * 10).roundToLong().coerceAtLeast(0)
    return "${tenths / 10}.${tenths % 10}"
}
