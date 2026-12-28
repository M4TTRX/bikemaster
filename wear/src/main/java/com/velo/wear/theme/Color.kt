@file:Suppress("MagicNumber")

package com.velo.wear.theme

import androidx.compose.ui.graphics.Color

// OLED Strict Zero-Power Black (#000000)
val OledBlack = Color(0xFF000000)

// Minimal Glanceable White & Yuzu Slate Surfaces
val TimeWhite = Color(0xFFFFFFFF)
val YuzuPrimary = Color(0xFFECFF38)
val YuzuOnPrimary = Color(0xFF111600)
val SurfaceContainer = Color(0xFF1C2024)
val SurfaceContainerHigh = Color(0xFF272B30)
val OnSurfaceVariant = Color(0xFF979EA6)

// Status Dot Colors
val StatusConnected = Color(0xFF8DFF00)    // Yuzu Green -> connected
val StatusPaused = Color(0xFFF59E0B)       // Amber -> paused
val StatusNotConnected = Color(0xFFFF2E54) // Crimson -> not connected

// Heart Rate Zones — Yuzu Spectrum + Crimson Peak (matches DESIGN.md)
val HrInactiveArc = Color(0xFF2D3238)
val HrZone1Warmup = Color(0xFF8E99A2)
val HrZone2Aerobic = Color(0xFF8DFF00)
val HrZone3Cardio = Color(0xFFECFF38)
val HrZone4Peak = Color(0xFFFF2E54)
