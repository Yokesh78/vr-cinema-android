package com.lumiere.vrcinema.media

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.view.Surface
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import com.lumiere.vrcinema.audio.AudioEngineMode
import com.lumiere.vrcinema.audio.SpatialBinauralAudioProcessor
import com.lumiere.vrcinema.cinema.AudioTrackMeta
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MediaUiState(
    val title: String = "Demo Reel — Orbital Dawn",
    val specs: String = "3840 × 2160 · Real-time Wall GI",
    val badge: String = "4K HDR",
    val isPlaying: Boolean = true,
    val isDemoMode: Boolean = true,
    val isAudioMode: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 90_000L,
    val volume: Float = 0.85f,
    val isMuted: Boolean = false
)

@UnstableApi
class CinemaMediaController(
    private val context: Context,
    private val onSwitchToVideoTexture: (Boolean) -> Unit,
    private val onAudioTrackLoaded: (AudioTrackMeta) -> Unit
) {
    val spatialAudioProcessor = SpatialBinauralAudioProcessor()

    private val renderersFactory = object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean
        ): AudioSink {
            // Low-latency 35-65ms AudioTrack buffer so head-tracked spatial audio reacts immediately
            val bufferProvider = DefaultAudioTrackBufferSizeProvider.Builder()
                .setMinPcmBufferDurationUs(35_000)
                .setMaxPcmBufferDurationUs(65_000)
                .setPcmBufferMultiplicationFactor(1)
                .build()
            return DefaultAudioSink.Builder(context)
                .setAudioTrackBufferSizeProvider(bufferProvider)
                .setAudioProcessors(arrayOf(spatialAudioProcessor))
                .build()
        }
    }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

    val player: ExoPlayer = ExoPlayer.Builder(context, renderersFactory).build()

    private val _uiState = MutableStateFlow(MediaUiState())
    val uiState: StateFlow<MediaUiState> = _uiState.asStateFlow()

    private var demoPositionMs = 0L
    private var lastDemoTickMs = System.currentTimeMillis()

    init {
        player.volume = 0.85f
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!_uiState.value.isDemoMode) {
                    _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (!_uiState.value.isDemoMode && !_uiState.value.isAudioMode && videoSize.width > 0) {
                    val w = videoSize.width
                    val h = videoSize.height
                    val badge = when {
                        w >= 3800 -> "4K UHD"
                        w >= 1900 -> "1080p"
                        else -> "HD"
                    }
                    _uiState.value = _uiState.value.copy(
                        specs = "$w × $h · Real-time Wall GI",
                        badge = badge
                    )
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (!_uiState.value.isDemoMode && playbackState == Player.STATE_READY) {
                    _uiState.value = _uiState.value.copy(
                        durationMs = player.duration.coerceAtLeast(1L)
                    )
                }
            }
        })
    }

    fun attachVideoSurface(surface: Surface) {
        player.setVideoSurface(surface)
    }

    fun openUri(uri: Uri) {
        val fileName = resolveFileName(uri)
        val mime = context.contentResolver.getType(uri) ?: ""
        val isAudio = mime.startsWith("audio/") ||
            fileName.matches(Regex(".*\\.(flac|wav|mp3|m4a|aac|ogg|opus)$", RegexOption.IGNORE_CASE))

        if (isAudio) {
            val meta = extractAudioMetadata(uri, fileName)
            onAudioTrackLoaded(meta)
            onSwitchToVideoTexture(false)
            val ext = fileName.substringAfterLast('.', "AUDIO").uppercase()
            _uiState.value = _uiState.value.copy(
                title = meta.title,
                specs = "${meta.artist}${if (meta.album.isNotEmpty()) " · ${meta.album}" else ""} · IMAX Spatial Audio",
                badge = ext,
                isDemoMode = false,
                isAudioMode = true,
                isPlaying = true
            )
        } else {
            onSwitchToVideoTexture(true)
            _uiState.value = _uiState.value.copy(
                title = fileName,
                specs = "Loading 4K hardware stream…",
                badge = "HD",
                isDemoMode = false,
                isAudioMode = false,
                isPlaying = true
            )
        }

        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
        player.play()
    }

    fun togglePlayPause(): Boolean {
        val state = _uiState.value
        return if (state.isDemoMode) {
            val next = !state.isPlaying
            _uiState.value = state.copy(isPlaying = next)
            lastDemoTickMs = System.currentTimeMillis()
            next
        } else {
            if (player.isPlaying) {
                player.pause()
                false
            } else {
                player.play()
                true
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val state = _uiState.value
        if (state.isDemoMode) {
            demoPositionMs = positionMs.coerceIn(0L, state.durationMs)
            _uiState.value = state.copy(positionMs = demoPositionMs)
        } else {
            player.seekTo(positionMs.coerceIn(0L, player.duration.coerceAtLeast(1L)))
        }
    }

    fun seekBy(deltaMs: Long) {
        val state = _uiState.value
        val cur = if (state.isDemoMode) demoPositionMs else player.currentPosition
        seekTo(cur + deltaMs)
    }

    fun setVolume(vol: Float) {
        val clamped = vol.coerceIn(0f, 1f)
        val muted = _uiState.value.isMuted
        player.volume = if (muted) 0f else clamped
        _uiState.value = _uiState.value.copy(volume = clamped)
    }

    fun toggleMute() {
        val nextMuted = !_uiState.value.isMuted
        player.volume = if (nextMuted) 0f else _uiState.value.volume
        _uiState.value = _uiState.value.copy(isMuted = nextMuted)
    }

    fun setAudioMode(mode: AudioEngineMode) {
        spatialAudioProcessor.mode = mode
    }

    fun tickProgress() {
        val state = _uiState.value
        if (state.isDemoMode) {
            val now = System.currentTimeMillis()
            if (state.isPlaying) {
                demoPositionMs = (demoPositionMs + (now - lastDemoTickMs)) % state.durationMs
            }
            lastDemoTickMs = now
            _uiState.value = state.copy(positionMs = demoPositionMs)
        } else {
            val dur = player.duration.coerceAtLeast(1L)
            val pos = player.currentPosition.coerceIn(0L, dur)
            _uiState.value = state.copy(positionMs = pos, durationMs = dur)
        }
    }

    private fun resolveFileName(uri: Uri): String {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIdx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(nameIdx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "Media Stream"
    }

    private fun extractAudioMetadata(uri: Uri, fallbackName: String): AudioTrackMeta {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?: fallbackName.substringBeforeLast('.')
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: "Audio Track"
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?: ""
            val artBytes = retriever.embeddedPicture
            val cover = artBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            AudioTrackMeta(title = title, artist = artist, album = album, coverArt = cover)
        } catch (_: Exception) {
            AudioTrackMeta(title = fallbackName.substringBeforeLast('.'))
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun release() {
        player.release()
    }
}
