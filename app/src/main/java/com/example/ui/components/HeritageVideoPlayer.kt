package com.example.ui.components

import android.net.Uri
import android.view.LayoutInflater
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.model.VideoPlaybackState
import kotlinx.coroutines.delay

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun HeritageVideoPlayer(uri: Uri, saved: VideoPlaybackState, onSaved: (VideoPlaybackState) -> Unit,
    modifier: Modifier = Modifier, active: Boolean = true, information: @Composable () -> Unit = {}) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val save by rememberUpdatedState(onSaved)
    val isActive by rememberUpdatedState(active)
    var error by remember(uri) { mutableStateOf(false) }
    var buffering by remember(uri) { mutableStateOf(true) }
    var playRequested by remember(uri) { mutableStateOf(true) }
    var muted by remember(uri) { mutableStateOf(saved.muted) }
    val views = remember(uri) { arrayOfNulls<PlayerView>(1) }
    val player = remember(uri) {
        ExoPlayer.Builder(context.applicationContext).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            setHandleAudioBecomingNoisy(true)
            repeatMode = Player.REPEAT_MODE_ONE
            volume = if (saved.muted) 0f else 1f
            setMediaItem(MediaItem.fromUri(uri))
            seekTo(saved.positionMs.coerceAtLeast(0))
        }
    }
    fun snapshot() = VideoPlaybackState(player.currentPosition.coerceAtLeast(0), playRequested, player.volume == 0f)
    DisposableEffect(player, lifecycle) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) { buffering = playbackState == Player.STATE_BUFFERING }
            override fun onPlayerError(playbackError: PlaybackException) { error = true; buffering = false }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> { save(snapshot()); player.pause() }
                Lifecycle.Event.ON_RESUME -> if (isActive && playRequested && !error) player.play()
                else -> Unit
            }
        }
        player.addListener(listener)
        lifecycle.addObserver(observer)
        player.prepare()
        player.playWhenReady = isActive && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        onDispose {
            save(snapshot())
            lifecycle.removeObserver(observer)
            views[0]?.player = null
            views[0] = null
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player, active) {
        if (active) {
            playRequested = true
            if (!error && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) player.play()
        } else {
            save(snapshot())
            player.pause()
        }
    }
    LaunchedEffect(player, buffering) {
        if (buffering) {
            delay(20_000)
            if (player.playbackState == Player.STATE_BUFFERING) {
                player.pause()
                error = true
                buffering = false
            }
        }
    }
    Box(modifier.background(Color.Black).testTag("heritage_video_player")) {
        androidx.compose.runtime.key(uri) {
            AndroidView(factory = {
                (LayoutInflater.from(it).inflate(R.layout.heritage_video_player, null) as PlayerView).also { view ->
                    views[0] = view
                    view.useController = false
                    view.player = player
                }
            }, update = { it.player = player }, onRelease = { it.player = null }, modifier = Modifier.fillMaxSize())
        }
        information()
        if (buffering && !error) CircularProgressIndicator(Modifier.align(Alignment.Center))
        if (error) Surface(Modifier.align(Alignment.Center).padding(12.dp), shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Video unavailable", style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = { error = false; playRequested = true; player.prepare(); player.play() }) { Text("Retry") }
            }
        }
        Row(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Surface(color = Color.Black.copy(alpha = 0.5f), shape = MaterialTheme.shapes.large) {
                IconButton(onClick = { muted = !muted; player.volume = if (muted) 0f else 1f }, modifier = Modifier.testTag("video_mute")) {
                    Icon(if (muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                        contentDescription = if (muted) "Unmute video" else "Mute video", tint = Color.White)
                }
            }
            Surface(color = Color.Black.copy(alpha = 0.5f), shape = MaterialTheme.shapes.large) {
                IconButton(onClick = {
                    playRequested = !playRequested
                    player.playWhenReady = playRequested && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                }, modifier = Modifier.testTag("video_pause")) {
                    Icon(if (playRequested) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (playRequested) "Pause video" else "Resume video", tint = Color.White)
                }
            }
        }
    }
}
