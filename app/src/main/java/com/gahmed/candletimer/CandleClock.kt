package com.gahmed.candletimer

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.TemporalAdjusters

/** How the broker's server clock (the time MT5 shows in Market Watch) relates to real time. */
sealed class BrokerClock {
    abstract fun toBroker(instant: Instant): LocalDateTime
    abstract fun toInstant(broker: LocalDateTime): Instant

    /** The broker's offset from GMT at [instant], in hours. */
    abstract fun offsetHours(instant: Instant): Int

    fun label(instant: Instant): String {
        val hours = offsetHours(instant)
        return when {
            hours > 0 -> "GMT+$hours"
            hours < 0 -> "GMT$hours"
            else -> "GMT"
        }
    }

    /**
     * New York time + 7 hours, so the broker's day ends at the New York 5 pm close:
     * GMT+3 while the US is on summer time (2nd Sunday of March to 1st Sunday of November),
     * GMT+2 the rest of the year.
     */
    object NewYorkClose : BrokerClock() {
        private const val HOURS_AHEAD = 7L

        override fun toBroker(instant: Instant): LocalDateTime =
            LocalDateTime.ofInstant(instant, Market.NEW_YORK).plusHours(HOURS_AHEAD)

        override fun toInstant(broker: LocalDateTime): Instant =
            broker.minusHours(HOURS_AHEAD).atZone(Market.NEW_YORK).toInstant()

        override fun offsetHours(instant: Instant): Int =
            Market.NEW_YORK.rules.getOffset(instant).totalSeconds / 3600 + HOURS_AHEAD.toInt()
    }

    /** A broker clock that never changes, e.g. always GMT+3. */
    data class Fixed(val hours: Int) : BrokerClock() {
        private val offset: ZoneOffset = ZoneOffset.ofHours(hours)

        override fun toBroker(instant: Instant): LocalDateTime = LocalDateTime.ofInstant(instant, offset)

        override fun toInstant(broker: LocalDateTime): Instant = broker.toInstant(offset)

        override fun offsetHours(instant: Instant): Int = hours
    }
}

/** Forex trades from Sunday 17:00 to Friday 17:00 New York time. */
object Market {
    val NEW_YORK: ZoneId = ZoneId.of("America/New_York")
    private val CLOSE_TIME: LocalTime = LocalTime.of(17, 0)

    fun isOpen(instant: Instant): Boolean {
        val ny = instant.atZone(NEW_YORK)
        val time = ny.toLocalTime()
        return when (ny.dayOfWeek) {
            DayOfWeek.FRIDAY -> time < CLOSE_TIME
            DayOfWeek.SATURDAY -> false
            DayOfWeek.SUNDAY -> time >= CLOSE_TIME
            else -> true
        }
    }

    /** When the market opens again (Sunday 17:00 New York), or [instant] itself if it is open. */
    fun nextOpen(instant: Instant): Instant {
        if (isOpen(instant)) return instant
        val sunday = instant.atZone(NEW_YORK).toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        return sunday.atTime(CLOSE_TIME).atZone(NEW_YORK).toInstant()
    }

    /**
     * A candle that would end while the market is closed really ends at the Friday close,
     * because nothing trades after it.
     */
    fun effectiveClose(boundary: Instant): Instant {
        val ny = boundary.atZone(NEW_YORK)
        val time = ny.toLocalTime()
        val daysSinceFriday = when (ny.dayOfWeek) {
            DayOfWeek.FRIDAY -> if (time > CLOSE_TIME) 0L else null
            DayOfWeek.SATURDAY -> 1L
            DayOfWeek.SUNDAY -> if (time <= CLOSE_TIME) 2L else null
            else -> null
        } ?: return boundary
        return ny.toLocalDate().minusDays(daysSinceFriday).atTime(CLOSE_TIME).atZone(NEW_YORK).toInstant()
    }
}

object CandleClock {
    private const val MAX_STEPS = 10_000

    /** When the candle forming at [now] closes: the first real candle close strictly after [now]. */
    fun nextClose(timeframe: Timeframe, now: Instant, clock: BrokerClock): Instant {
        // Over the weekend, count from the reopening: candles "ending" while closed never trade.
        var boundary = clock.toBroker(Market.nextOpen(now))
        repeat(MAX_STEPS) {
            boundary = nextBoundary(timeframe, boundary)
            val close = Market.effectiveClose(clock.toInstant(boundary))
            if (close.isAfter(now)) return close
        }
        error("No candle close found for $timeframe after $now")
    }

    /** The first candle boundary strictly after [time], on the broker's clock, like MT5. */
    fun nextBoundary(timeframe: Timeframe, time: LocalDateTime): LocalDateTime = when (timeframe) {
        // MT5 weekly candles start on Sunday.
        Timeframe.W1 -> time.toLocalDate().with(TemporalAdjusters.next(DayOfWeek.SUNDAY)).atStartOfDay()
        Timeframe.MN1 -> time.toLocalDate().withDayOfMonth(1).plusMonths(1).atStartOfDay()
        else -> {
            val minuteOfDay = time.hour * 60 + time.minute
            val candles = minuteOfDay / timeframe.minutes + 1L
            time.toLocalDate().atStartOfDay().plusMinutes(candles * timeframe.minutes)
        }
    }
}
