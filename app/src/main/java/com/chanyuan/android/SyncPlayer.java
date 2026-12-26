package com.chanyuan.android;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

/** 用 ExoPlayer 播放服务端音频流，并按服务端状态把进度对齐到「同一首歌的同一位置」 */
public class SyncPlayer {

    public interface Callback {
        void onEnded(String songId);
        void onDuration(String songId, long durationMs);
    }

    private final ExoPlayer player;
    private final String audioBase;
    private final Callback callback;
    private final Handler main = new Handler(Looper.getMainLooper());

    private Models.RoomState state;
    private long stateServerTime;
    private long offset;                 // 服务端时间 - 本地时间
    private String currentId = "";
    private String trackTitle = "";
    private String trackArtist = "";
    private float volume = 0.8f;
    private boolean muted;

    private final Runnable alignTask = new Runnable() {
        @Override public void run() {
            align();
            main.postDelayed(this, 1500);
        }
    };

    public SyncPlayer(Context ctx, String server, Callback callback) {
        this.audioBase = ChanjuanClient.normalize(server) + "/api/audio/";
        this.callback = callback;
        this.player = new ExoPlayer.Builder(ctx).build();
        // A foreground MediaSessionService keeps the process alive; the wake lock keeps decoding while the screen is off.
        this.player.setWakeMode(C.WAKE_MODE_NETWORK);
        this.player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_ENDED) {
                    callback.onEnded(currentId);
                } else if (playbackState == Player.STATE_READY) {
                    long d = player.getDuration();
                    if (d > 0 && !currentId.isEmpty()) callback.onDuration(currentId, d);
                }
            }
        });
        main.postDelayed(alignTask, 1500);
    }

    public void setOffset(long v) { this.offset = v; }

    /** Text shown in the media notification / lock screen for the next loaded item. */
    public void setTrackInfo(String title, String artist) {
        trackTitle = title == null ? "" : title;
        trackArtist = artist == null ? "" : artist;
    }

    public void setVolume(float v, boolean m) {
        this.volume = v;
        this.muted = m;
        player.setVolume(m ? 0f : v);
    }

    /** 服务端下发新状态时调用；serverTime 为该条消息的 serverTime */
    public void apply(Models.RoomState st, long serverTime) {
        this.state = st;
        this.stateServerTime = serverTime;
        align();
    }

    public long currentPosition() { return player.getCurrentPosition(); }

    /** Raw player for MediaSession; external transport commands are intercepted by PlaybackService. */
    public ExoPlayer getPlayer() { return player; }

    private long serverNow() { return System.currentTimeMillis() + offset; }

    private void align() {
        if (state == null) return;
        String id = state.currentSongId == null ? "" : state.currentSongId;
        if (id.isEmpty()) {
            player.setPlayWhenReady(false);
            return;
        }
        long target = state.positionMs + (state.playing ? (serverNow() - stateServerTime) : 0);
        if (target < 0) target = 0;

        if (!id.equals(currentId)) {
            currentId = id;
            MediaMetadata.Builder metadata = new MediaMetadata.Builder().setTitle(trackTitle);
            if (!trackArtist.isEmpty()) metadata.setArtist(trackArtist);
            player.setMediaItem(new MediaItem.Builder()
                    .setMediaId(id)
                    .setUri(audioBase + id)
                    .setMediaMetadata(metadata.build())
                    .build());
            player.prepare();
            player.seekTo(target);
            player.setPlaybackSpeed(1f);
            player.setPlayWhenReady(state.playing);
            return;
        }

        if (!state.playing) {
            player.setPlaybackSpeed(1f);
            player.setPlayWhenReady(false);
            long diff = target - player.getCurrentPosition();
            if (diff > 900 || diff < -900) player.seekTo(target);
            return;
        }

        long diff = target - player.getCurrentPosition();
        if (diff > 900 || diff < -900) {
            player.seekTo(target);
            player.setPlaybackSpeed(1f);
        } else if (diff > 130) {
            player.setPlaybackSpeed(1f + clamp(diff / 3000f, 0.02f, 0.06f));
        } else if (diff < -130) {
            player.setPlaybackSpeed(1f - clamp(-diff / 3000f, 0.02f, 0.06f));
        } else {
            player.setPlaybackSpeed(1f);
        }
        player.setPlayWhenReady(true);
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    public void release() {
        main.removeCallbacksAndMessages(null);
        try { player.release(); } catch (Exception ignored) {}
    }
}
