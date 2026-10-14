package com.gahmed.candletimer

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import java.time.Instant

/**
 * Rings the phone's alarm sound on the alarm stream, so silent/vibrate mode doesn't mute it,
 * until the user stops it. It stops by itself after 5 minutes or at the candle close, whichever
 * is first. Runs as a foreground service so Android doesn't cut the alarm short.
 */
class AlarmService : Service() {

    private class Ringing(val timeframes: List<Timeframe>, val close: Instant, val test: Boolean)

    private val handler = Handler(Looper.getMainLooper())
    private val cutOff = Runnable { stopRinging() }
    private var player: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null
    private var ringing: Ringing? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RING) startRinging(intent) else stopRinging()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(cutOff)
        releasePlayer()
        isRinging = false
        super.onDestroy()
    }

    private fun startRinging(intent: Intent) {
        val names = intent.getStringArrayExtra(EXTRA_TIMEFRAMES).orEmpty().toSet()
        val timeframes = Timeframe.entries.filter { it.name in names }.ifEmpty { listOf(Timeframe.H4) }
        val close = Instant.ofEpochMilli(intent.getLongExtra(EXTRA_CLOSE, System.currentTimeMillis()))
        val test = intent.getBooleanExtra(EXTRA_TEST, false)
        val now = Instant.now()

        // A new alarm while one is still ringing: the older one stays in the shade, silently.
        ringing?.let { leaveInShade(it, now) }
        ringing = Ringing(timeframes, close, test)
        startForeground(Notifier.ID_RINGING, Notifier.ringing(this, timeframes, close, now, test, stopIntent(this)))

        if (player == null) {
            player = createPlayer()?.also {
                requestFocus()
                it.start()
            }
        }
        isRinging = true
        handler.removeCallbacks(cutOff)
        val untilClose = close.toEpochMilli() - now.toEpochMilli()
        handler.postDelayed(cutOff, untilClose.coerceIn(MIN_RING_MS, MAX_RING_MS))
    }

    private fun stopRinging() {
        handler.removeCallbacks(cutOff)
        releasePlayer()
        isRinging = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        ringing?.let { leaveInShade(it, Instant.now()) }
        ringing = null
        stopSelf()
    }

    /** Keeps the alert in the notification shade (without the alarm) until the candle closes. */
    private fun leaveInShade(alarm: Ringing, now: Instant) {
        if (alarm.close.isAfter(now)) {
            Notifier.postAlert(this, alarm.timeframes, alarm.close, now, quiet = true, test = alarm.test)
        }
    }

    /** Tries the phone's alarm sound first, then other default sounds, so there is always something to ring. */
    private fun createPlayer(): MediaPlayer? {
        val candidates = listOfNotNull(
            RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
        )
        for (uri in candidates) {
            val candidate = MediaPlayer()
            try {
                candidate.setAudioAttributes(attributes)
                candidate.setDataSource(this, uri)
                candidate.isLooping = true
                candidate.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
                candidate.prepare()
                return candidate
            } catch (e: Exception) {
                candidate.release()
            }
        }
        return null
    }

    private fun releasePlayer() {
        val current = player ?: return
        player = null
        try {
            current.stop()
        } catch (e: Exception) {
            // Already stopped.
        }
        current.release()
        focusRequest?.let { systemService<AudioManager>().abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    /** Pauses music or videos while the alarm rings. */
    private fun requestFocus() {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .build()
        try {
            systemService<AudioManager>().requestAudioFocus(request)
            focusRequest = request
        } catch (e: Exception) {
            // Ring anyway.
        }
    }

    companion object {
        private const val ACTION_RING = "com.gahmed.candletimer.RING"
        private const val ACTION_STOP = "com.gahmed.candletimer.STOP"
        private const val EXTRA_TIMEFRAMES = "timeframes"
        private const val EXTRA_CLOSE = "close"
        private const val EXTRA_TEST = "test"
        private const val MAX_RING_MS = 5 * 60_000L
        private const val MIN_RING_MS = 30_000L

        private val attributes: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        @Volatile
        var isRinging = false
            private set

        /** Starts ringing. Returns false if Android wouldn't allow it, so the caller can post a notification instead. */
        fun ring(context: Context, timeframes: List<Timeframe>, close: Instant, test: Boolean = false): Boolean {
            val intent = Intent(context, AlarmService::class.java)
                .setAction(ACTION_RING)
                .putExtra(EXTRA_TIMEFRAMES, timeframes.map { it.name }.toTypedArray())
                .putExtra(EXTRA_CLOSE, close.toEpochMilli())
                .putExtra(EXTRA_TEST, test)
            return try {
                context.startForegroundService(intent)
                true
            } catch (e: Exception) {
                false
            }
        }

        fun stop(context: Context) {
            if (!isRinging) return
            try {
                context.startService(Intent(context, AlarmService::class.java).setAction(ACTION_STOP))
            } catch (e: Exception) {
                // The service is gone, and with it the sound.
            }
        }

        /** "Stop alarm" on the notification, and swiping the notification away. */
        fun stopIntent(context: Context): PendingIntent =
            PendingIntent.getService(
                context, 20,
                Intent(context, AlarmService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        fun alarmVolumeIsOff(context: Context): Boolean =
            context.systemService<AudioManager>().getStreamVolume(AudioManager.STREAM_ALARM) == 0
    }
}
