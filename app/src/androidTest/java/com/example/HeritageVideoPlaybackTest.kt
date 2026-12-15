package com.example

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.view.View
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.platform.app.InstrumentationRegistry
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import com.example.data.HeritageCatalog
import com.example.data.HeritageVideos
import com.example.model.VideoPlaybackState
import com.example.ui.components.HeritageVideoPlayer
import org.hamcrest.Matcher
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class HeritageVideoPlaybackTest {
    @get:Rule val compose = createComposeRule()

    private fun playerAction(block: (Player) -> Unit) {
        onView(isAssignableFrom(PlayerView::class.java)).perform(object : ViewAction {
            override fun getConstraints(): Matcher<View> = isAssignableFrom(PlayerView::class.java)
            override fun getDescription() = "Inspect the active heritage video session"
            override fun perform(controller: UiController, view: View) { block((view as PlayerView).player!!) }
        })
    }

    @Test
    fun actualAssets_loopMutePauseAndReleaseWithoutPlayerChrome() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val index = mutableStateOf(0)
        val visible = mutableStateOf(true)
        var saved: VideoPlaybackState? = null
        val evidence = File(context.getExternalFilesDir(null), "video-validation").apply { mkdirs() }
        compose.setContent {
            MaterialTheme {
                if (visible.value) HeritageVideoPlayer(HeritageVideos.resolve(context, HeritageCatalog.landmarks[index.value].id)!!,
                    VideoPlaybackState(muted = true), { saved = it }, Modifier.fillMaxSize())
            }
        }
        HeritageCatalog.landmarks.forEachIndexed { i, landmark ->
            compose.runOnIdle { index.value = i }
            var ready = false
            compose.waitUntil(30_000) {
                playerAction { ready = it.playbackState == Player.STATE_READY && it.currentPosition > 300 }
                ready
            }
            var session: Player? = null
            val loops = java.util.concurrent.atomic.AtomicInteger(0)
            playerAction {
                session = it
                assertEquals(Player.REPEAT_MODE_ONE, it.repeatMode)
                it.addListener(object : Player.Listener {
                    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                        if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) loops.incrementAndGet()
                    }
                })
                assertTrue(it.duration > 20_000)
                assertTrue(it.videoSize.width > 0)
                assertEquals(0f, it.volume, 0f)
                it.pause()
                it.seekTo(5000)
            }
            compose.waitUntil(10_000) {
                playerAction { ready = it.playbackState == Player.STATE_READY && it.currentPosition >= 4900 }
                ready
            }
            compose.onNodeWithTag("video_pause").performClick()
            playerAction { assertFalse(it.playWhenReady) }
            compose.onNodeWithTag("video_pause").performClick()
            playerAction { assertTrue(it.playWhenReady); assertSame(session, it) }
            compose.onNodeWithTag("video_mute").performClick()
            playerAction { assertEquals(1f, it.volume, 0f) }
            compose.onNodeWithTag("video_mute").performClick()
            playerAction { assertEquals(0f, it.volume, 0f) }
            onView(isAssignableFrom(PlayerView::class.java)).perform(object : ViewAction {
                override fun getConstraints(): Matcher<View> = isAssignableFrom(PlayerView::class.java)
                override fun getDescription() = "Capture decoded heritage footage"
                override fun perform(controller: UiController, view: View) {
                    assertFalse((view as PlayerView).useController)
                    val bitmap = (view.videoSurfaceView as android.view.TextureView).bitmap!!
                    File(evidence, "${landmark.id}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                }
            })
            compose.onRoot().captureToImage().asAndroidBitmap().let { bitmap ->
                File(evidence, "${landmark.id}_player.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
            context.assets.openFd(HeritageVideos.assetPath(landmark.id)!!).use { asset ->
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(asset.fileDescriptor, asset.startOffset, asset.length)
                    val metadata = listOf(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH, MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT,
                        MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION, MediaMetadataRetriever.METADATA_KEY_DURATION,
                        MediaMetadataRetriever.METADATA_KEY_BITRATE).map { retriever.extractMetadata(it) }
                    File(evidence, "${landmark.id}.txt").writeText("width,height,rotation,durationMs,bitrate=$metadata")
                } finally { retriever.release() }
            }
            playerAction { it.seekTo(it.duration - 200); it.play() }
            compose.waitUntil(10_000) {
                playerAction { ready = loops.get() > 0 && it.currentPosition < 2000 && it.playWhenReady }
                ready
            }

        }
        compose.runOnIdle { visible.value = false }
        compose.waitForIdle()
        assertNotNull(saved)
        assertTrue(saved!!.muted)
    }
    @Test
    fun backgroundPausesAudioAndReturnsToTheSameSession_thenDetachesOnExit() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val visible = mutableStateOf(true)
        var activity: androidx.activity.ComponentActivity? = null
        var saved: VideoPlaybackState? = null
        compose.setContent {
            val current = androidx.compose.ui.platform.LocalContext.current
            activity = generateSequence(current) { (it as? android.content.ContextWrapper)?.baseContext }
                .filterIsInstance<androidx.activity.ComponentActivity>().first()
            MaterialTheme {
                if (visible.value) HeritageVideoPlayer(HeritageVideos.resolve(context, "bangui_windmills")!!,
                    VideoPlaybackState(), { saved = it }, Modifier.fillMaxSize())
            }
        }
        var ready = false
        compose.waitUntil(30_000) { playerAction { ready = it.isPlaying }; ready }
        lateinit var session: Player
        val paused = java.util.concurrent.CountDownLatch(1)
        playerAction {
            session = it
            it.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) { if (!isPlaying) paused.countDown() }
            })
        }
        compose.onNodeWithTag("video_mute").performClick()
        playerAction { assertEquals(1f, it.volume, 0f) }
        assertTrue(instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME))
        assertTrue(paused.await(5, java.util.concurrent.TimeUnit.SECONDS))
        instrumentation.runOnMainSync { assertFalse(session.isPlaying); assertFalse(session.playWhenReady) }
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
            "am start -W --activity-reorder-to-front --activity-single-top -n ${context.packageName}/${activity!!.javaClass.name}"
        )).use { it.readBytes() }
        compose.waitUntil(10_000) { playerAction { ready = it.isPlaying; assertSame(session, it) }; ready }
        compose.onNodeWithTag("video_pause").performClick()
        val resumed = java.util.concurrent.CountDownLatch(1)
        val pausedAgain = java.util.concurrent.CountDownLatch(1)
        instrumentation.runOnMainSync {
            activity!!.lifecycle.addObserver(androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) pausedAgain.countDown()
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && pausedAgain.count == 0L) resumed.countDown()
            })
        }
        assertTrue(instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME))
        assertTrue(pausedAgain.await(5, java.util.concurrent.TimeUnit.SECONDS))
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
            "am start -W --activity-reorder-to-front --activity-single-top -n ${context.packageName}/${activity!!.javaClass.name}"
        )).use { it.readBytes() }
        assertTrue(resumed.await(5, java.util.concurrent.TimeUnit.SECONDS))
        playerAction { assertSame(session, it); assertFalse(it.playWhenReady) }
        lateinit var surface: PlayerView
        onView(isAssignableFrom(PlayerView::class.java)).perform(object : ViewAction {
            override fun getConstraints(): Matcher<View> = isAssignableFrom(PlayerView::class.java)
            override fun getDescription() = "Inspect surface cleanup"
            override fun perform(controller: UiController, view: View) { surface = view as PlayerView }
        })
        compose.runOnIdle { visible.value = false }
        compose.waitForIdle()
        instrumentation.runOnMainSync { assertNull(surface.player) }
        assertNotNull(saved)
        assertFalse(saved!!.playWhenReady)
    }

}
