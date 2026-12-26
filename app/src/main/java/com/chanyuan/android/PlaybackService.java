package com.chanyuan.android;

import android.app.PendingIntent;
import android.content.Intent;
import android.net.Uri;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.ForwardingPlayer;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.DefaultMediaNotificationProvider;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Owns the room WebSocket and ExoPlayer so music keeps playing when RoomActivity is in the background.
 * MediaSession supplies the foreground notification, lock-screen metadata and transport controls.
 */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)
public class PlaybackService extends MediaSessionService
        implements ChanjuanClient.Listener, SyncPlayer.Callback {

    /** UI callbacks are always delivered on the main thread. */
    public interface UiListener {
        void onRoomUpdate(Models.RoomState state, long serverTime, @Nullable List<Models.Song> songs,
                          @Nullable List<Models.ChatMsg> chats, boolean full);
        void onRoomChat(Models.ChatMsg message);
        void onRoomHint(String text);
    }

    public class LocalBinder extends Binder {
        public PlaybackService getService() { return PlaybackService.this; }
    }

    private static final long RECONNECT_DELAY_MS = 3000;

    private final LocalBinder binder = new LocalBinder();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<UiListener> listeners = new ArrayList<>();
    private final List<Models.Song> songs = new ArrayList<>();
    private final List<Models.ChatMsg> chats = new ArrayList<>();

    private ChanjuanClient client;
    private SyncPlayer syncPlayer;
    private MediaSession session;
    private Models.RoomState state = new Models.RoomState();
    private long stateServerTime;
    private long bestRtt = Long.MAX_VALUE;
    private long pingT;
    private boolean active, closedByUser, sessionReady, reconnectScheduled;
    private int connectionGeneration;
    private String server = "", name = "", code = "", entryCode = "";
    private String uploadToken = "";
    private String connectionHint = "", lastHint = "";

    private List<Uri> pendingUploadUris;
    private boolean pendingUploadZip;
    private int uploadRetryCount;

    private final Runnable pingTick = new Runnable() {
        @Override public void run() {
            if (!active) return;
            if (client != null) {
                pingT = System.currentTimeMillis();
                client.ping(pingT);
            }
            main.postDelayed(this, 20000);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        setMediaNotificationProvider(new DefaultMediaNotificationProvider.Builder(this)
                .setChannelId("chanjuan_playback")
                .setChannelName(R.string.playback_channel_name)
                .build());
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        return super.onStartCommand(intent, flags, startId);
    }

    @Override public IBinder onBind(Intent intent) {
        // MediaController / system media components bind with SERVICE_INTERFACE; RoomActivity uses our local binder.
        if (intent != null && MediaSessionService.SERVICE_INTERFACE.equals(intent.getAction())) {
            return super.onBind(intent);
        }
        return binder;
    }

    @Nullable @Override public MediaSession onGetSession(MediaSession.ControllerInfo controllerInfo) {
        return session;
    }

    // ------------------------------------------------------------ Activity binding

    /** Idempotent: a returning Activity attaches to the already running room instead of reconnecting. */
    public void register(String rawServer, String listenerName, String roomCode, UiListener listener) {
        String normalized = ChanjuanClient.normalize(rawServer);
        if (active && normalized.equals(server) && roomCode != null && roomCode.equals(entryCode)) {
            if (listener != null && !listeners.contains(listener)) listeners.add(listener);
            if (listener != null) {
                listener.onRoomUpdate(state, stateServerTime, new ArrayList<>(songs), new ArrayList<>(chats), true);
                if (!lastHint.isEmpty()) listener.onRoomHint(lastHint);
            }
            return;
        }
        resetSession();
        listeners.clear();
        if (listener != null) listeners.add(listener);
        server = normalized;
        name = listenerName == null ? "听友" : listenerName;
        entryCode = roomCode == null ? "" : roomCode;
        code = entryCode;
        state = new Models.RoomState();
        stateServerTime = 0;
        songs.clear();
        chats.clear();
        uploadToken = "";
        bestRtt = Long.MAX_VALUE;
        lastHint = "";
        connectionHint = "";
        pendingUploadUris = null;
        uploadRetryCount = 0;
        closedByUser = false;
        active = true;
        syncPlayer = new SyncPlayer(this, server, this);
        syncPlayer.setVolume(Prefs.volume(this), Prefs.muted(this));
        ensureMediaSession();
        openClient();
        main.removeCallbacks(pingTick);
        main.postDelayed(pingTick, 1000);
    }

    public void unregister(UiListener listener) {
        listeners.remove(listener);
    }

    /** Called when the listener explicitly leaves the room. Going to Home / locking the screen does not call this. */
    public void leaveRoom() {
        boolean wasActive = active;
        resetSession();
        active = false;
        listeners.clear();
        state = new Models.RoomState();
        songs.clear();
        chats.clear();
        if (wasActive) stopSelf();
    }

    private void resetSession() {
        closedByUser = true;
        connectionGeneration++;
        reconnectScheduled = false;
        sessionReady = false;
        main.removeCallbacksAndMessages(null);
        if (client != null) {
            client.shutdown();
            client = null;
        }
        releaseMediaSession();
        if (syncPlayer != null) {
            syncPlayer.release();
            syncPlayer = null;
        }
        uploadToken = "";
        pendingUploadUris = null;
        pendingUploadZip = false;
        uploadRetryCount = 0;
        connectionHint = "";
    }

    @Override public void onDestroy() {
        resetSession();
        active = false;
        listeners.clear();
        super.onDestroy();
    }

    // ------------------------------------------------------------ MediaSession / notification

    private void ensureMediaSession() {
        if (session != null || syncPlayer == null) return;
        Player raw = syncPlayer.getPlayer();
        ForwardingPlayer transport = new ForwardingPlayer(raw) {
            @Override public void play() { requestControl("play"); }
            @Override public void pause() { requestControl("pause"); }
            @Override public void setPlayWhenReady(boolean playWhenReady) {
                requestControl(playWhenReady ? "play" : "pause");
            }
            @Override public void seekTo(long positionMs) { requestSeek(positionMs); }
            @Override public void seekTo(int mediaItemIndex, long positionMs) { requestSeek(positionMs); }
            @Override public void seekToNext() { requestControl("next"); }
            @Override public void seekToNextMediaItem() { requestControl("next"); }
            @Override public void seekToPrevious() { requestControl("prev"); }
            @Override public void seekToPreviousMediaItem() { requestControl("prev"); }
            @Override public void seekBack() { requestControl("prev"); }
            @Override public void seekForward() { requestControl("next"); }
            @Override public void stop() { requestControl("pause"); }
            @Override public Player.Commands getAvailableCommands() {
                return super.getAvailableCommands().buildUpon()
                        .addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                                Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, Player.COMMAND_SEEK_BACK,
                                Player.COMMAND_SEEK_FORWARD, Player.COMMAND_SEEK_TO_DEFAULT_POSITION)
                        .build();
            }
        };
        Intent open = new Intent(this, RoomActivity.class)
                .putExtra("server", server)
                .putExtra("name", name)
                .putExtra("code", code)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openApp = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        session = new MediaSession.Builder(this, transport)
                .setId("ChanjuanPlayback")
                .setSessionActivity(openApp)
                .build();
        if (!isSessionAdded(session)) addSession(session);
    }

    private void releaseMediaSession() {
        if (session != null) {
            if (isSessionAdded(session)) removeSession(session);
            try { session.release(); } catch (Exception ignored) {}
            session = null;
        }
    }

    // ------------------------------------------------------------ Room commands / playback

    public void control(String action, Object... kv) {
        if (client != null) client.control(action, kv);
    }

    public void togglePlay() { control("toggle"); }

    public void chat(String text) {
        if (client != null) client.chat(text);
    }

    public void setVolume(float volume, boolean muted) {
        if (syncPlayer != null) syncPlayer.setVolume(volume, muted);
    }

    public long currentPosition() {
        return syncPlayer == null ? 0 : syncPlayer.currentPosition();
    }

    private void requestControl(String action) {
        if (active && client != null) client.control(action);
    }

    private void requestSeek(long positionMs) {
        if (active && client != null) client.control("seek", "positionMs", Math.max(0, positionMs));
    }

    private void applyPlaybackState() {
        if (syncPlayer == null || state == null) return;
        if (!state.code.isEmpty()) code = state.code;
        Models.Song current = null;
        for (Models.Song s : songs) {
            if (s.id.equals(state.currentSongId)) { current = s; break; }
        }
        String title = current == null ? "尚未播放"
                : (current.title.isEmpty() ? current.fileName : current.title);
        syncPlayer.setTrackInfo(title, current == null ? "" : current.artist);
        syncPlayer.apply(state, stateServerTime);
    }

    @Override public void onEnded(String songId) {
        if (client != null) client.trackEnded(songId);
    }

    @Override public void onDuration(String songId, long durationMs) {
        if (client != null) client.reportDuration(songId, durationMs);
    }

    // ------------------------------------------------------------ WebSocket callbacks

    @Override public void onConnected() {
        if (client != null) client.join(name, code);
    }

    @Override public void onMessage(JSONObject m) {
        String type = m.optString("type", "");
        long st = m.optLong("serverTime", System.currentTimeMillis());
        switch (type) {
            case "joined":
                uploadToken = m.optString("uploadToken", "");
                sessionReady = true;
                state = Models.RoomState.from(m.optJSONObject("state"));
                stateServerTime = st;
                // Only a server-confirmed join enters the history; failed attempts stay out.
                Prefs.addJoinedRoom(this, state.code.isEmpty() ? code : state.code);
                songs.clear();
                songs.addAll(Models.Song.list(m.optJSONArray("songs")));
                chats.clear();
                chats.addAll(Models.ChatMsg.list(m.optJSONArray("chat")));
                if (!connectionHint.isEmpty() && connectionHint.equals(lastHint)) notifyHint("");
                connectionHint = "";
                applyPlaybackState();
                for (UiListener l : new ArrayList<>(listeners)) {
                    l.onRoomUpdate(state, stateServerTime, new ArrayList<>(songs), new ArrayList<>(chats), true);
                }
                if (pendingUploadUris != null) main.post(this::startPendingUpload);
                break;
            case "state":
                String previousStateCode = code;
                state = Models.RoomState.from(m.optJSONObject("state"));
                stateServerTime = st;
                rememberRoomRename(previousStateCode, state.code);
                applyPlaybackState();
                for (UiListener l : new ArrayList<>(listeners)) {
                    l.onRoomUpdate(state, stateServerTime, null, null, false);
                }
                break;
            case "songs":
                songs.clear();
                songs.addAll(Models.Song.list(m.optJSONArray("songs")));
                JSONObject stObj = m.optJSONObject("state");
                if (stObj != null) {
                    String previousSongsCode = code;
                    state = Models.RoomState.from(stObj);
                    rememberRoomRename(previousSongsCode, state.code);
                }
                stateServerTime = st;
                applyPlaybackState();
                for (UiListener l : new ArrayList<>(listeners)) {
                    l.onRoomUpdate(state, stateServerTime, new ArrayList<>(songs), null, false);
                }
                break;
            case "chat":
                Models.ChatMsg cm = Models.ChatMsg.from(m.optJSONObject("message"));
                chats.add(cm);
                for (UiListener l : new ArrayList<>(listeners)) l.onRoomChat(cm);
                break;
            case "notice":
            case "error":
                notifyHint(m.optString("text", ""));
                break;
            case "pong":
                long t = m.optLong("t", pingT);
                long rtt = System.currentTimeMillis() - t;
                if (rtt >= 0 && rtt < bestRtt) {
                    bestRtt = rtt;
                    if (syncPlayer != null) {
                        syncPlayer.setOffset(m.optLong("serverTime", System.currentTimeMillis()) - (t + rtt / 2));
                    }
                }
                break;
            default:
                break;
        }
    }

    private void rememberRoomRename(String previousCode, String currentCode) {
        if (previousCode == null || previousCode.isEmpty() || currentCode == null
                || currentCode.isEmpty() || previousCode.equals(currentCode)) return;
        Prefs.replaceJoinedRoom(this, previousCode, currentCode);
    }

    @Override public void onClosed(String reason) {
        if (closedByUser) return;
        sessionReady = false;
        connectionHint = "连接已断开，正在重连…";
        notifyHint(connectionHint);
        scheduleReconnect();
    }

    @Override public void onFailure(String message) {
        if (closedByUser) return;
        sessionReady = false;
        connectionHint = "连接失败：" + message + "，正在重连…";
        notifyHint(connectionHint);
        scheduleReconnect();
    }

    private void openClient() {
        final int generation = ++connectionGeneration;
        sessionReady = false;
        uploadToken = "";
        if (client != null) client.shutdown();
        client = new ChanjuanClient(server, new ChanjuanClient.Listener() {
            @Override public void onConnected() {
                if (generation == connectionGeneration && !closedByUser) PlaybackService.this.onConnected();
            }
            @Override public void onMessage(JSONObject message) {
                if (generation == connectionGeneration && !closedByUser) PlaybackService.this.onMessage(message);
            }
            @Override public void onClosed(String reason) {
                if (generation == connectionGeneration && !closedByUser) PlaybackService.this.onClosed(reason);
            }
            @Override public void onFailure(String message) {
                if (generation == connectionGeneration && !closedByUser) PlaybackService.this.onFailure(message);
            }
        });
        client.connect();
    }

    private void scheduleReconnect() {
        if (closedByUser || reconnectScheduled || !active) return;
        reconnectScheduled = true;
        main.postDelayed(() -> {
            reconnectScheduled = false;
            if (!closedByUser && active) openClient();
        }, RECONNECT_DELAY_MS);
    }

    private void notifyHint(String text) {
        lastHint = text == null ? "" : text;
        for (UiListener l : new ArrayList<>(listeners)) l.onRoomHint(lastHint);
    }

    // ------------------------------------------------------------ Background-safe upload

    public void upload(List<Uri> uris, boolean zip) {
        if (!active || uris == null || uris.isEmpty()) return;
        pendingUploadUris = new ArrayList<>(uris);
        pendingUploadZip = zip;
        uploadRetryCount = 0;
        startPendingUpload();
    }

    /** The file picker can run long enough for Android to freeze the app and drop its WebSocket. */
    private void startPendingUpload() {
        if (pendingUploadUris == null || pendingUploadUris.isEmpty()) return;
        if (!sessionReady || uploadToken.isEmpty()) {
            notifyHint("正在恢复房间连接，连接成功后会自动上传…");
            if (!reconnectScheduled) scheduleReconnect();
            return;
        }
        List<Uri> uris = new ArrayList<>(pendingUploadUris);
        boolean zip = pendingUploadZip;
        notifyHint(zip ? "正在上传压缩包…" : "正在上传 " + uris.size() + " 首歌曲…");
        client.upload(this, uploadToken, code, uris, zip, new ChanjuanClient.Cb() {
            @Override public void ok(JSONObject o) { showUploadResult(o); }
            @Override public void fail(String message) {
                pendingUploadUris = null;
                notifyHint("上传失败：" + message);
            }
        });
    }

    private void showUploadResult(JSONObject o) {
        String error = o.optString("error", "");
        if (error.length() > 0) {
            if (error.contains("请先进入房间") && pendingUploadUris != null && uploadRetryCount < 2) {
                uploadRetryCount++;
                sessionReady = false;
                uploadToken = "";
                notifyHint("上传会话已过期，正在重连并自动重试…");
                if (!reconnectScheduled) scheduleReconnect();
                return;
            }
            pendingUploadUris = null;
            uploadRetryCount = 0;
            notifyHint(error);
            return;
        }
        pendingUploadUris = null;
        uploadRetryCount = 0;
        JSONArray added = o.optJSONArray("added");
        int n = added == null ? 0 : added.length();
        StringBuilder sb = new StringBuilder("成功上传 " + n + " 首");
        JSONObject skipped = o.optJSONObject("skipped");
        if (skipped != null) {
            Iterator<String> keys = skipped.keys();
            int c = 0;
            while (keys.hasNext() && c < 3) {
                String k = keys.next();
                sb.append("；").append(k).append("：").append(skipped.optString(k, ""));
                c++;
            }
            int more = o.optInt("skippedMore", 0);
            if (more > 0) sb.append("；另有 ").append(more).append(" 项被跳过");
        }
        String skippedPart = sb.indexOf("；") < 0 ? "" : sb.substring(sb.indexOf("；"));
        notifyHint(n == 0 ? "没有新歌加入（同名歌曲会被跳过）" + skippedPart : sb.toString());
    }
}
