package com.lumiere.vrcinema.cinema

enum class CinemaEnvironment(
    val id: String,
    val title: String,
    val subtitle: String,
    val bgR: Float,
    val bgG: Float,
    val bgB: Float,
    val screenCenterX: Float,
    val screenCenterY: Float,
    val screenCenterZ: Float,
    val screenHalfW: Float,
    val screenHalfH: Float
) {
    IMAX(
        id = "imax",
        title = "IMAX Theatre",
        subtitle = "Grand laser auditorium",
        bgR = 0.012f, bgG = 0.012f, bgB = 0.024f,
        screenCenterX = 0f, screenCenterY = 5.4f, screenCenterZ = -12.2f,
        screenHalfW = 8.8f, screenHalfH = 4.95f
    ),
    FOREST(
        id = "forest",
        title = "Forest Campfire",
        subtitle = "Twilight pine clearing",
        bgR = 0.043f, bgG = 0.082f, bgB = 0.141f,
        screenCenterX = 0f, screenCenterY = 4.6f, screenCenterZ = -9.5f,
        screenHalfW = 5.6f, screenHalfH = 3.15f
    ),
    LOUNGE(
        id = "lounge",
        title = "VIP Lounge",
        subtitle = "Skyline penthouse suite",
        bgR = 0.024f, bgG = 0.027f, bgB = 0.047f,
        screenCenterX = 0f, screenCenterY = 3.1f, screenCenterZ = -7.8f,
        screenHalfW = 4.8f, screenHalfH = 2.7f
    ),
    NEON(
        id = "neon",
        title = "Neon Wave",
        subtitle = "Synthwave horizon",
        bgR = 0.035f, bgG = 0.012f, bgB = 0.075f,
        screenCenterX = 0f, screenCenterY = 5.2f, screenCenterZ = -11.5f,
        screenHalfW = 7.6f, screenHalfH = 4.275f
    )
}

enum class SeatPreset(val label: String, val row: Int, val col: Int) {
    FRONT("Front", 1, 5),
    SWEET_SPOT("Sweet Spot", 3, 5),
    BALCONY("Balcony", 5, 5)
}

object AuditoriumSeats {
    const val ROWS = 6
    const val COLS = 11
    val ROW_LABELS = arrayOf("A", "B", "C", "D", "E", "F")

    fun seatWorldPosition(row: Int, col: Int, env: CinemaEnvironment): FloatArray {
        val r = row.coerceIn(0, ROWS - 1)
        val c = col.coerceIn(0, COLS - 1)
        val xOffset = (c - 5) * 1.15f
        return when (env) {
            CinemaEnvironment.IMAX -> {
                val z = -5.4f + r * 2.55f
                val y = 1.35f + r * 0.56f
                floatArrayOf(xOffset, y, z)
            }
            CinemaEnvironment.FOREST -> {
                val z = -2.2f + r * 1.25f
                val y = 1.45f + r * 0.1f
                floatArrayOf(xOffset * 0.7f, y, z)
            }
            CinemaEnvironment.LOUNGE -> {
                val z = -2.4f + r * 0.85f
                val y = 1.45f
                floatArrayOf(xOffset * 0.55f, y, z)
            }
            CinemaEnvironment.NEON -> {
                val z = -4.0f + r * 2.1f
                val y = 1.6f + r * 0.3f
                floatArrayOf(xOffset * 0.85f, y, z)
            }
        }
    }

    fun seatLabel(row: Int, col: Int): String {
        val r = row.coerceIn(0, ROWS - 1)
        val c = (col.coerceIn(0, COLS - 1)) + 1
        return "Row ${ROW_LABELS[r]} · Seat $c"
    }
}
