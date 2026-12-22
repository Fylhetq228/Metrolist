package com.metrolist.music.geras.audio

import androidx.media3.common.Player
import com.metrolist.music.playback.SleepTimer
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerTest {
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val player = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Player::class.java)) { _, method, _ ->
        when (method.name) {
            "getDuration" -> 120_000L
            "getCurrentPosition" -> 90_000L
            else -> error(method.name)
        }
    } as Player
    private var volume = 1f
    private val timer = SleepTimer(scope, player) { volume = it }

    @After fun finish() = scope.cancel()

    @Test fun extensionPreservesTheExactDeadlineAndMode() {
        timer.start(10, stopAfterCurrentSong = true, fadeOut = true)
        val deadline = timer.triggerTime
        timer.extendByMinutes(5)
        timer.updateFadeOut(false)
        assertEquals(deadline + 300_000L, timer.triggerTime)
        assertTrue(timer.stopAfterCurrentSongOnTimeout)
        assertFalse(timer.fadeOutEnabled)
    }

    @Test fun togglingFadeWhileWaitingForTrackEndUpdatesVolumeImmediately() {
        timer.start(-1)
        timer.updateFadeOut(true)
        assertEquals(.5f, volume, .001f)
        timer.extendByMinutes(5)
        assertTrue(timer.pauseWhenSongEnd)
        assertEquals(-1L, timer.triggerTime)
        timer.updateFadeOut(false)
        assertEquals(1f, volume, .001f)
    }

    @Test fun controlsCannotReviveClearedTimer() {
        timer.start(5)
        timer.clear()
        timer.extendByMinutes(5)
        timer.updateFadeOut(true)
        assertFalse(timer.isActive)
        assertFalse(timer.fadeOutEnabled)
    }
}
