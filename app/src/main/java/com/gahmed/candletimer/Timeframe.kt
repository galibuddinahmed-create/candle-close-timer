package com.gahmed.candletimer

/**
 * The MT5 timeframes the app can count down, in display order.
 * [minutes] is the candle length; the week and month use the calendar instead (0).
 */
enum class Timeframe(
    val label: String,
    val minutes: Int,
    val shownByDefault: Boolean,
    val alertByDefault: Boolean,
) {
    M5("M5", 5, false, false),
    M15("M15", 15, false, false),
    M30("M30", 30, false, false),
    H1("H1", 60, true, false),
    H2("H2", 120, true, true),
    H3("H3", 180, true, true),
    H4("H4", 240, true, true),
    H6("H6", 360, true, true),
    H8("H8", 480, true, true),
    H12("H12", 720, true, true),
    D1("D1", 1440, true, true),
    W1("W1", 0, true, true),
    MN1("MN", 0, false, false),
}

/** What happens shortly before a timeframe's candle closes. Tapping its button cycles through these. */
enum class AlertMode(val icon: String) {
    OFF("🔕"),
    NOTIFY("🔔"),
    ALARM("⏰");

    fun next(): AlertMode = entries[(ordinal + 1) % entries.size]
}
