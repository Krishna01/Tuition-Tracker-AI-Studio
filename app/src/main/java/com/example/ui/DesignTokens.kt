package com.example.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** Strict 4 / 8 / 12 / 16 / 24 dp spacing scale for all shared components. */
object AppSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val touchTarget = 48.dp
}

/** One consistent corner radius per component type. */
object AppRadius {
    val button = 12.dp
    val field = 12.dp
    val card = 16.dp
    val dialog = 20.dp
    val chip = 8.dp
}

/** Shared shapes derived from [AppRadius]. */
object AppShapes {
    val button = RoundedCornerShape(AppRadius.button)
    val field = RoundedCornerShape(AppRadius.field)
    val card = RoundedCornerShape(AppRadius.card)
    val dialog = RoundedCornerShape(AppRadius.dialog)
    val chip = RoundedCornerShape(AppRadius.chip)
}
