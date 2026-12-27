package com.tomer.ontheway.core.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// Mirrors design-ref/on_the_way.html's Tailwind rounding scale: rounded-xl=12px (icon boxes,
// inputs), rounded-2xl=16px (cards, FAB), rounded-t-[28px] (bottom sheets).
val OnTheWayShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** `rounded-full` pills: filter chips, status chips, scan button, FAB-adjacent action pills. */
val PillShape = RoundedCornerShape(50)

/** A bottom sheet's rounded top corners only (`rounded-t-[28px]`). */
val BottomSheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
