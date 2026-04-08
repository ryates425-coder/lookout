package com.lookoutbelow.tetris.game

/**
 * Usable special items. Stack order is **bottom-first** ([0] = bottom of on-screen stack).
 */
enum class SpecialItemKind {
    /** Anti-gravity: effective drop interval × 1/(1−0.33) (~33% less pull). */
    ANTI_GRAVITY_LIGHT,
    /** Anti-gravity: effective drop interval × (1 / 0.25) (~75% less pull). */
    ANTI_GRAVITY_HEAVY,
    /** Removes the last locked piece; reverse-rise VFX then board clears those cells. */
    UNDO_LAST_LOCK,
    /** Pauses drops; tap an encapsulated cavity to flood-fill, then clear full rows. Slot index 3. */
    FLOOD_FILL,
    /** Removes the bottom playfield row with line-clear animation (no lines or score). Slot index 4. */
    REMOVE_BOTTOM_1_ROW,
    /** Removes the bottom four rows with line-clear animation (no lines or score). Slot index 5. */
    REMOVE_BOTTOM_4_ROWS,
    /**
     * Pauses drops; tap a locked block to remove only that row (line-clear animation; no lines or score).
     * Slot index 6.
     */
    ROW_REMOVE_PICK_SINGLE,
    /**
     * Pauses drops; tap a locked block to remove that row and up to three rows beneath (up to four rows;
     * line-clear animation; no lines or score). Slot index 7.
     */
    ROW_REMOVE_PICK_BAND,
    /** Clears every locked cell on the board (line-clear VFX; no lines or score). Stack index 8. */
    CLEAR_BOARD,
}
