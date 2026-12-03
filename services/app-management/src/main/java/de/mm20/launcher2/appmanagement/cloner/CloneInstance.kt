package de.mm20.launcher2.appmanagement.cloner

import android.graphics.drawable.Drawable

data class CloneInstance(
    val packageName: String,
    val userId: Int,
    val label: CharSequence,
    val engineName: String
)
