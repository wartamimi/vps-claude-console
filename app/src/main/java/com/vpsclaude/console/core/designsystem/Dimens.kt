package com.vpsclaude.console.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** Spacing on a 4dp grid and the shared corner radii. */
object Spacing {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp
    val screenGutter = 16.dp
    val minTouch = 48.dp
}

/** Three icon sizes: inline with metadata, inline with body text, and standalone. */
object IconSize {
    val sm = 16.dp
    val md = 20.dp
    val lg = 24.dp
}

/** Three corner radii only: 8 (chips, code, small surfaces), 16 (cards, inputs), 24 (panels, sheets). */
object Shapes {
    val card = RoundedCornerShape(16.dp)
    val panel = RoundedCornerShape(24.dp)
    val sheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val pill = RoundedCornerShape(percent = 50)
    val input = RoundedCornerShape(16.dp)
    val small = RoundedCornerShape(8.dp)
    val bubble = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 8.dp)
}
