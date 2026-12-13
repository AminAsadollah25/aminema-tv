package com.amin.tvos.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * One small set of corner radii for the whole app.
 *
 * Aminema used fully-rounded pills for nearly every button and 18–30dp corners on banners,
 * which read as soft and dated on a 10-foot screen. These tokens keep corners tight and
 * consistent: the larger the surface, the slightly larger the radius, but never a pill.
 * Use these instead of literal `RoundedCornerShape(...)` values so the look stays in one place.
 */
object AminShapes {
    /** Progress tracks, page indicators and other thin bars. */
    val Bar = RoundedCornerShape(2.dp)

    /** Badges and tags that sit on artwork (genre, "featured", live). */
    val Tag = RoundedCornerShape(4.dp)

    /** Small artwork thumbnails and compact keys inside a larger card. */
    val Small = RoundedCornerShape(6.dp)

    /** Buttons, chips, icon buttons and keyboard keys. */
    val Control = RoundedCornerShape(8.dp)

    /** Poster and landscape cards, list rows. */
    val Card = RoundedCornerShape(10.dp)

    /** Banners, the hero, dialogs and side panels. */
    val Panel = RoundedCornerShape(12.dp)

    /** Material defaults (dialogs, menus, text fields) mapped onto the same scale. */
    val material = Shapes(
        extraSmall = Tag,
        small = Small,
        medium = Control,
        large = Card,
        extraLarge = Panel
    )
}
