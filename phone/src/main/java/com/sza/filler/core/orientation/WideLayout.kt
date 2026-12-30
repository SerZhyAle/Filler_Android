package com.sza.filler.core.orientation

import android.content.Context
import android.content.res.Configuration

// Ported from FastMediaSorter (core/orientation/WideLayout.kt, S0693; FILLER-0085).

/**
 * Single source of truth for the landscape-style layout decision. A window is laid out
 * landscape-style when it is physically landscape OR its available width reaches the threshold, so
 * wide high-resolution devices held in portrait keep spacious modal sizing.
 */
const val WIDE_LAYOUT_MIN_WIDTH_DP = 600

fun isWideLayout(orientation: Int, screenWidthDp: Int): Boolean =
    orientation == Configuration.ORIENTATION_LANDSCAPE || screenWidthDp >= WIDE_LAYOUT_MIN_WIDTH_DP

fun Configuration.isWideLayout(): Boolean = isWideLayout(orientation, screenWidthDp)

fun Context.isWideLayout(): Boolean = resources.configuration.isWideLayout()

/**
 * S5331: a landscape window shorter than this cannot afford the full header chrome and still show two rows of
 * a list. It is a height rule, not a width one: a phone held sideways is wide and short, a tablet is wide and
 * tall, and only the short one runs out of room.
 */
const val SHORT_LANDSCAPE_MAX_HEIGHT_DP = 480

fun isShortLandscape(orientation: Int, screenHeightDp: Int): Boolean =
    orientation == Configuration.ORIENTATION_LANDSCAPE && screenHeightDp < SHORT_LANDSCAPE_MAX_HEIGHT_DP

fun Configuration.isShortLandscape(): Boolean = isShortLandscape(orientation, screenHeightDp)
