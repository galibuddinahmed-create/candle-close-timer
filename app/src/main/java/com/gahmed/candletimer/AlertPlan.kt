package com.gahmed.candletimer

import java.time.Duration
import java.time.Instant
import java.time.LocalTime

/** Which "candle closes soon" alerts are due, and when the next one is. */
object AlertPlan {

    /** An alarm can arrive a moment early; anything due this soon is posted straight away. */
    private const val EARLY_SLACK_MS = 2_000L

    /**
     * Timeframes to alert about at [now], grouped by close time (soonest first).
     * An alert is due from [leadMinutes] before the close until the close itself, once per close.
     */
    fun due(
        timeframes: Collection<Timeframe>,
        leadMinutes: Int,
        now: Instant,
        clock: BrokerClock,
        lastAlerted: (Timeframe) -> Long,
    ): Map<Instant, List<Timeframe>> {
        val lead = Duration.ofMinutes(leadMinutes.toLong())
        return timeframes
            .mapNotNull { timeframe ->
                val close = CandleClock.nextClose(timeframe, now, clock)
                val alertAt = close.minus(lead).toEpochMilli()
                val isDue = alertAt <= now.toEpochMilli() + EARLY_SLACK_MS &&
                    lastAlerted(timeframe) != close.toEpochMilli()
                if (isDue) close to timeframe else null
            }
            .groupBy({ it.first }, { it.second })
            .toSortedMap()
    }

    /** When the next alert should go off, or null if no timeframe has its bell on. */
    fun next(
        timeframes: Collection<Timeframe>,
        leadMinutes: Int,
        now: Instant,
        clock: BrokerClock,
        lastAlerted: (Timeframe) -> Long,
    ): Instant? {
        val lead = Duration.ofMinutes(leadMinutes.toLong())
        return timeframes.minOfOrNull { timeframe ->
            var close = CandleClock.nextClose(timeframe, now, clock)
            if (lastAlerted(timeframe) == close.toEpochMilli()) {
                close = CandleClock.nextClose(timeframe, close, clock)
            }
            maxOf(close.minus(lead), now)
        }
    }

    /**
     * Whether [time] falls within quiet hours from [startMinute] up to [endMinute] (minutes after
     * midnight). The window may run past midnight, e.g. 22:00 to 07:00.
     */
    fun inQuietHours(startMinute: Int, endMinute: Int, time: LocalTime): Boolean {
        if (startMinute == endMinute) return false
        val minute = time.hour * 60 + time.minute
        return if (startMinute < endMinute) {
            minute in startMinute until endMinute
        } else {
            minute >= startMinute || minute < endMinute
        }
    }
}
