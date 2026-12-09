package com.example.ui.theme

import kotlin.math.roundToInt

fun Float?.safeFiniteCoerced(default: Float, min: Float, max: Float): Float =
    if (this != null && isFinite()) coerceIn(min, max) else default

fun Double?.safeFiniteCoerced(default: Double, min: Double, max: Double): Double =
    if (this != null && isFinite()) coerceIn(min, max) else default

fun Float?.safeRoundToInt(default: Int = 0): Int =
    if (this != null && isFinite()) roundToInt() else default

fun Double?.safeRoundToInt(default: Int = 0): Int =
    if (this != null && isFinite()) roundToInt() else default

fun safeProgressFraction(value: Double): Float =
    if (value.isFinite()) value.toFloat().coerceIn(0f, 1f) else 0f

fun safeProgressFraction(value: Float): Float =
    if (value.isFinite()) value.coerceIn(0f, 1f) else 0f

fun safeProgressPercent(value: Double): Int =
    (safeProgressFraction(value) * 100f).roundToInt().coerceIn(0, 100)

fun safeProgressPercent(value: Float): Int =
    (safeProgressFraction(value) * 100f).roundToInt().coerceIn(0, 100)
