package io.github.tycho991.kombu.ui.brand

/**
 * The kelp motif of Kombu's icon on the 108 × 108 grid of an adaptive icon (design D1 of app-icon). The launcher
 * icon, the start screen and the moving motif all draw these paths; `KelpGeometryTest` keeps the drawables equal to
 * them.
 */
internal object KelpGeometry {
    /** The size of the adaptive-icon grid. */
    const val GRID = 108f

    /** Where the visible middle of the grid starts, and its size: a launcher shows the middle 72 × 72. */
    const val VISIBLE_START = 18f

    /** The size of the visible middle of the grid. */
    const val VISIBLE_SIZE = 72f

    /** The large frond, pointed at both ends. */
    const val LARGE_FROND =
        "M58,24 C66,32 70,44 65,55 C61,63 63,72 64,84 C58,74 54,65 57,56 C61,46 61,35 58,24 Z"

    /** The small frond, pointed at both ends. */
    const val SMALL_FROND =
        "M42,38 C49,45 51,54 47,61 C44,67 46,73 47,82 C42,74 39,67 42,61 C45,55 46,47 42,38 Z"

    /** The base of the large frond, its lower tip, about which it sways. */
    const val LARGE_BASE_X = 64f

    /** The base of the large frond, its lower tip, about which it sways. */
    const val LARGE_BASE_Y = 84f

    /** The base of the small frond, its lower tip, about which it sways. */
    const val SMALL_BASE_X = 47f

    /** The base of the small frond, its lower tip, about which it sways. */
    const val SMALL_BASE_Y = 82f

    /** The top of the large frond. */
    const val LARGE_TIP_X = 58f

    /** The top of the large frond. */
    const val LARGE_TIP_Y = 24f

    /** The back wave: one wave period beyond the grid on each side, down to its bottom. */
    const val BACK_WAVE =
        "M-18,70 C-6,64 4,76 18,70 C30,64 40,76 54,70 C68,64 78,76 90,70 C102,64 112,76 126,70 V108 H-18 Z"

    /** The front wave, like the back wave a little lower and flatter. */
    const val FRONT_WAVE =
        "M-18,77 C-6,72 4,82 18,77 C30,72 40,82 54,77 C68,72 78,82 90,77 C102,72 112,82 126,77 V108 H-18 Z"

    /** The length after which a wave repeats; moving one by it shows the same picture. */
    const val WAVE_PERIOD = 36f

    /** The opacity of the back wave. */
    const val BACK_WAVE_ALPHA = 0.4f

    /** The opacity of the front wave. */
    const val FRONT_WAVE_ALPHA = 0.75f

    /** The icon's background, deep green. */
    const val DEEP_GREEN = 0xFF1F4D3AL

    /** The large frond and the bubbles inside the motif. */
    const val LIGHT_GREEN = 0xFFE6F2EAL

    /** The small frond and the waves. */
    const val MID_GREEN = 0xFF9CCBB0L
}
