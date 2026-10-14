package com.velo.app.model

import androidx.annotation.Keep

@Keep
enum class ThemeMode(val title: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System")
}
