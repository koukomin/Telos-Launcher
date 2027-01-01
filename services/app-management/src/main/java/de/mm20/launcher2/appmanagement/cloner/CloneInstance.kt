package de.mm20.launcher2.appmanagement.cloner


data class CloneInstance(
    val packageName: String,
    val userId: Int,
    val label: CharSequence,
    val engineName: String,
    val userSerial: Long = -1L
)
