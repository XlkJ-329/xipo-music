package icu.xinbio.xipo.music.audio

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import icu.xinbio.xipo.music.MainActivity

/**
 * Pure AndroidX Media3 MediaSessionService backing system lock-screen controls,
 * notification shade artwork, Bluetooth AVRCP track skip, and uninterrupted background FLAC playback.
 */
@OptIn(UnstableApi::class)
class XipoPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val corePlayer = XipoAudioCore.getOrCreatePlayer(applicationContext)

        // Intercept Next/Prev commands from Bluetooth / Notification / Lock-Screen and route to our queue
        val wrappedPlayer = object : ForwardingPlayer(corePlayer) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build()
            }

            override fun hasNextMediaItem(): Boolean = true
            override fun hasPreviousMediaItem(): Boolean = true

            override fun seekToNext() {
                XipoAudioCore.dispatchNext()
            }

            override fun seekToNextMediaItem() {
                XipoAudioCore.dispatchNext()
            }

            override fun seekToPrevious() {
                XipoAudioCore.dispatchPrev()
            }

            override fun seekToPreviousMediaItem() {
                XipoAudioCore.dispatchPrev()
            }
        }

        val activityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, wrappedPlayer)
            .setSessionActivity(activityIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }
}
