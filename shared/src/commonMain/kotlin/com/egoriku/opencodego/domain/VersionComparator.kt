package com.egoriku.opencodego.domain

/** Compares semantic version strings such as `v0.1.0` or `1.2`. */
class VersionComparator {
    fun isNewer(candidate: String, current: String): Boolean {
        val latest = parse(candidate) ?: return false
        val installed = parse(current) ?: return true
        val length = maxOf(latest.size, installed.size)
        for (i in 0 until length) {
            val a = latest.getOrElse(i) { 0 }
            val b = installed.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private fun parse(value: String): List<Int>? {
        val clean = value.trim().removePrefix("v").substringBefore("-")
        if (clean.isEmpty()) return null
        val components = clean.split(".")
        if (components.any { it.toIntOrNull() == null }) return null
        return components.map { it.toInt() }
    }
}
