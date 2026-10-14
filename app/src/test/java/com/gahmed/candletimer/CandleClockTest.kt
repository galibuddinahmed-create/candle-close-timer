package com.gahmed.candletimer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime

class CandleClockTest {

    private val clock = BrokerClock.NewYorkClose

    private fun utc(text: String): Instant = Instant.parse(text)

    private fun broker(text: String): LocalDateTime = LocalDateTime.parse(text)

    /** The next close of [timeframe] after [nowUtc], shown on the broker's clock. */
    private fun closeOnBrokerClock(timeframe: Timeframe, nowUtc: String): LocalDateTime =
        clock.toBroker(CandleClock.nextClose(timeframe, utc(nowUtc), clock))

    // --- Broker clock -------------------------------------------------------------------

    @Test
    fun brokerIsGmtPlus3InSummer() {
        val now = utc("2026-10-14T12:34:00Z")
        assertEquals(3, clock.offsetHours(now))
        assertEquals("GMT+3", clock.label(now))
        assertEquals(broker("2026-10-14T15:34"), clock.toBroker(now))
    }

    @Test
    fun brokerIsGmtPlus2InWinter() {
        val now = utc("2026-12-01T10:00:00Z")
        assertEquals(2, clock.offsetHours(now))
        assertEquals(broker("2026-12-01T12:00"), clock.toBroker(now))
    }

    @Test
    fun brokerFollowsUsDaylightSavingDatesNotEurope() {
        // Europe goes back to winter time on 25 Oct 2026, the US only on 1 Nov 2026.
        assertEquals(3, clock.offsetHours(utc("2026-10-27T12:00:00Z")))
        assertEquals(2, clock.offsetHours(utc("2026-11-02T12:00:00Z")))
        // The US goes to summer time on 8 Mar 2026, Europe only on 29 Mar 2026.
        assertEquals(2, clock.offsetHours(utc("2026-03-06T12:00:00Z")))
        assertEquals(3, clock.offsetHours(utc("2026-03-09T12:00:00Z")))
    }

    @Test
    fun brokerClockRoundTrips() {
        val now = utc("2026-10-14T12:34:56Z")
        assertEquals(now, clock.toInstant(clock.toBroker(now)))
        val fixed = BrokerClock.Fixed(3)
        assertEquals(now, fixed.toInstant(fixed.toBroker(now)))
    }

    // --- Weekday closes -----------------------------------------------------------------

    @Test
    fun intradayClosesOnAWednesday() {
        val now = "2026-10-14T12:34:00Z" // broker Wed 15:34
        assertEquals(broker("2026-10-14T15:35"), closeOnBrokerClock(Timeframe.M5, now))
        assertEquals(broker("2026-10-14T15:45"), closeOnBrokerClock(Timeframe.M15, now))
        assertEquals(broker("2026-10-14T16:00"), closeOnBrokerClock(Timeframe.M30, now))
        assertEquals(broker("2026-10-14T16:00"), closeOnBrokerClock(Timeframe.H1, now))
        assertEquals(broker("2026-10-14T16:00"), closeOnBrokerClock(Timeframe.H2, now))
        assertEquals(broker("2026-10-14T18:00"), closeOnBrokerClock(Timeframe.H3, now))
        assertEquals(broker("2026-10-14T16:00"), closeOnBrokerClock(Timeframe.H4, now))
        assertEquals(broker("2026-10-14T18:00"), closeOnBrokerClock(Timeframe.H6, now))
        assertEquals(broker("2026-10-14T16:00"), closeOnBrokerClock(Timeframe.H8, now))
        assertEquals(broker("2026-10-15T00:00"), closeOnBrokerClock(Timeframe.H12, now))
        assertEquals(broker("2026-10-15T00:00"), closeOnBrokerClock(Timeframe.D1, now))
    }

    @Test
    fun h4CloseInWinterIsAnHourLaterInUtc() {
        // Exactly on a boundary (broker 12:00) the next close is the following one.
        val close = CandleClock.nextClose(Timeframe.H4, utc("2026-12-01T10:00:00Z"), clock)
        assertEquals(utc("2026-12-01T14:00:00Z"), close)
        assertEquals(broker("2026-12-01T16:00"), clock.toBroker(close))
        assertEquals(utc("2026-12-01T11:00:00Z"), CandleClock.nextClose(Timeframe.H1, utc("2026-12-01T10:00:00Z"), clock))
    }

    @Test
    fun mondayDailyCandleClosesTuesdayMidnight() {
        assertEquals(broker("2026-10-20T00:00"), closeOnBrokerClock(Timeframe.D1, "2026-10-19T10:00:00Z"))
    }

    // --- Weekend ------------------------------------------------------------------------

    @Test
    fun fridayEveningEverythingClosesAtTheWeeklyClose() {
        val now = utc("2026-10-16T20:30:00Z") // Fri 16:30 New York, broker 23:30
        val fridayClose = utc("2026-10-16T21:00:00Z")
        for (timeframe in listOf(Timeframe.H1, Timeframe.H4, Timeframe.D1, Timeframe.W1)) {
            assertEquals(timeframe.label, fridayClose, CandleClock.nextClose(timeframe, now, clock))
        }
    }

    @Test
    fun saturdayCountsToMondayCandles() {
        val now = "2026-10-17T12:00:00Z"
        assertEquals(broker("2026-10-19T01:00"), closeOnBrokerClock(Timeframe.H1, now))
        assertEquals(broker("2026-10-19T04:00"), closeOnBrokerClock(Timeframe.H4, now))
        assertEquals(utc("2026-10-19T01:00:00Z"), CandleClock.nextClose(Timeframe.H4, utc(now), clock))
        assertEquals(broker("2026-10-20T00:00"), closeOnBrokerClock(Timeframe.D1, now))
        assertEquals(utc("2026-10-23T21:00:00Z"), CandleClock.nextClose(Timeframe.W1, utc(now), clock))
    }

    @Test
    fun sundayBeforeAndAfterTheOpen() {
        // 16:00 New York: still closed.
        assertEquals(utc("2026-10-18T22:00:00Z"), CandleClock.nextClose(Timeframe.H1, utc("2026-10-18T20:00:00Z"), clock))
        // 17:30 New York = broker Mon 00:30: open.
        assertEquals(broker("2026-10-19T01:00"), closeOnBrokerClock(Timeframe.H1, "2026-10-18T21:30:00Z"))
        assertEquals(broker("2026-10-19T04:00"), closeOnBrokerClock(Timeframe.H4, "2026-10-18T21:30:00Z"))
    }

    @Test
    fun firstWeekAfterTheClocksChange() {
        // Friday 30 Oct after the close; the US goes to winter time on Sunday 1 Nov.
        val close = CandleClock.nextClose(Timeframe.H4, utc("2026-10-30T22:00:00Z"), clock)
        assertEquals(utc("2026-11-02T02:00:00Z"), close)
        assertEquals(broker("2026-11-02T04:00"), clock.toBroker(close))
    }

    // --- Month --------------------------------------------------------------------------

    @Test
    fun monthEndingOnAWeekendClosesOnFriday() {
        // 1 Nov 2026 is a Sunday, so October's candle ends at the Friday 30 Oct close.
        assertEquals(utc("2026-10-30T21:00:00Z"), CandleClock.nextClose(Timeframe.MN1, utc("2026-10-14T12:34:00Z"), clock))
    }

    @Test
    fun monthEndingMidweekClosesAtBrokerMidnight() {
        // 1 Oct 2026 is a Thursday.
        assertEquals(broker("2026-10-01T00:00"), closeOnBrokerClock(Timeframe.MN1, "2026-09-15T12:00:00Z"))
    }

    @Test
    fun afterTheMonthsLastFridayTheNextMonthCounts() {
        // Saturday 31 Oct: October has already closed.
        assertEquals(broker("2026-12-01T00:00"), closeOnBrokerClock(Timeframe.MN1, "2026-10-31T12:00:00Z"))
    }

    // --- Fixed broker clock -------------------------------------------------------------

    @Test
    fun fixedGmtPlus3InWinterCutsTheLastCandleAtTheFridayClose() {
        // Fri 4 Dec 2026, 16:30 New York = broker Sat 00:30 on a fixed GMT+3 clock.
        val fixed = BrokerClock.Fixed(3)
        assertEquals(utc("2026-12-04T22:00:00Z"), CandleClock.nextClose(Timeframe.H4, utc("2026-12-04T21:30:00Z"), fixed))
    }

    // --- Market hours -------------------------------------------------------------------

    @Test
    fun marketHours() {
        assertTrue(Market.isOpen(utc("2026-10-16T20:59:00Z")))
        assertFalse(Market.isOpen(utc("2026-10-16T21:00:00Z")))
        assertFalse(Market.isOpen(utc("2026-10-18T20:59:00Z")))
        assertTrue(Market.isOpen(utc("2026-10-18T21:00:00Z")))
        assertEquals(utc("2026-10-18T21:00:00Z"), Market.nextOpen(utc("2026-10-17T12:00:00Z")))
    }

    // --- Alerts -------------------------------------------------------------------------

    private val bells = listOf(Timeframe.H2, Timeframe.H3, Timeframe.H4)

    @Test
    fun alertIsNotDueBeforeItsTime() {
        val now = utc("2026-10-14T12:54:00Z") // broker 15:54, H2 and H4 close at 16:00
        assertTrue(AlertPlan.due(bells, 5, now, clock) { 0L }.isEmpty())
        assertEquals(utc("2026-10-14T12:55:00Z"), AlertPlan.next(bells, 5, now, clock) { 0L })
    }

    @Test
    fun timeframesClosingTogetherShareOneAlert() {
        val due = AlertPlan.due(bells, 5, utc("2026-10-14T12:55:00Z"), clock) { 0L }
        assertEquals(mapOf(utc("2026-10-14T13:00:00Z") to listOf(Timeframe.H2, Timeframe.H4)), due)
    }

    @Test
    fun anAlertIsNeverRepeated() {
        val close = utc("2026-10-14T13:00:00Z").toEpochMilli()
        val sent: (Timeframe) -> Long = { if (it == Timeframe.H2 || it == Timeframe.H4) close else 0L }
        val now = utc("2026-10-14T12:55:01Z")
        assertTrue(AlertPlan.due(bells, 5, now, clock, sent).isEmpty())
        // Next: H2 and H3 both close at broker 18:00.
        assertEquals(utc("2026-10-14T14:55:00Z"), AlertPlan.next(bells, 5, now, clock, sent))
    }

    @Test
    fun noAlertAfterTheCandleHasClosed() {
        assertTrue(AlertPlan.due(listOf(Timeframe.H4), 5, utc("2026-10-14T13:00:30Z"), clock) { 0L }.isEmpty())
    }

    @Test
    fun noBellsMeansNoAlarm() {
        assertNull(AlertPlan.next(emptyList(), 5, utc("2026-10-14T12:54:00Z"), clock) { 0L })
    }

    @Test
    fun bellCyclesOffNotificationAlarm() {
        assertEquals(AlertMode.NOTIFY, AlertMode.OFF.next())
        assertEquals(AlertMode.ALARM, AlertMode.NOTIFY.next())
        assertEquals(AlertMode.OFF, AlertMode.ALARM.next())
    }

    // --- Quiet hours --------------------------------------------------------------------

    @Test
    fun quietHoursAcrossMidnight() {
        val start = 22 * 60
        val end = 7 * 60
        assertTrue(AlertPlan.inQuietHours(start, end, LocalTime.of(22, 0)))
        assertTrue(AlertPlan.inQuietHours(start, end, LocalTime.of(23, 30)))
        assertTrue(AlertPlan.inQuietHours(start, end, LocalTime.of(2, 0)))
        assertTrue(AlertPlan.inQuietHours(start, end, LocalTime.of(6, 59)))
        assertFalse(AlertPlan.inQuietHours(start, end, LocalTime.of(7, 0)))
        assertFalse(AlertPlan.inQuietHours(start, end, LocalTime.of(12, 0)))
        assertFalse(AlertPlan.inQuietHours(start, end, LocalTime.of(21, 59)))
    }

    @Test
    fun quietHoursWithinOneDay() {
        assertTrue(AlertPlan.inQuietHours(13 * 60, 14 * 60, LocalTime.of(13, 30)))
        assertFalse(AlertPlan.inQuietHours(13 * 60, 14 * 60, LocalTime.of(14, 0)))
        // Same start and end means no quiet hours at all.
        assertFalse(AlertPlan.inQuietHours(13 * 60, 13 * 60, LocalTime.of(13, 0)))
    }

    // --- Countdown text -----------------------------------------------------------------

    @Test
    fun countdownText() {
        assertEquals("00:00:00", Countdown.full(0))
        assertEquals("00:00:01", Countdown.full(1))
        assertEquals("01:02:03", Countdown.full(3_723_000))
        assertEquals("1d 01:01:01", Countdown.full(90_061_000))
        assertEquals("1d 3h", Countdown.coarse(97_200_000))
    }
}
