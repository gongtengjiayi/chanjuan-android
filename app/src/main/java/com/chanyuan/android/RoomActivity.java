package com.chanyuan.android;

import android.Manifest;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 房间界面：只负责展示和交互；播放、WebSocket 与后台上传由 PlaybackService 托管。 */
public class RoomActivity extends AppCompatActivity
        implements SongAdapter.OnAction, PlaybackService.UiListener {

    private static final int REQ_FILES = 11;
    private static final int REQ_ZIP = 12;
    private static final int REQ_NOTIFICATIONS = 21;
    private static final String MODE_LOOP = "LOOP";
    private static final String MODE_SINGLE = "SINGLE";
    private static final String MODE_SHUFFLE = "SHUFFLE";

    private String server, name, code;
    private PlaybackService service;
    private boolean bound;
    private final Handler main = new Handler(Looper.getMainLooper());

    private final List<Models.Song> songs = new ArrayList<>();
    private final Map<String, Models.Song> byId = new HashMap<>();
    private final List<Models.ChatMsg> chats = new ArrayList<>();
    private Models.RoomState state = new Models.RoomState();
    private String tab = "songs";
    private boolean muted, seeking;

    private SongAdapter songAdapter;
    private ChatAdapter chatAdapter;
    private RecyclerView recycler;
    private TextView roomTitle, onlineText, songTitle, songArtist, timeText, durationText,
            roomHint, queueInfo;
    private SeekBar progressSeek, volumeSeek;
    private Button playBtn, muteBtn, modeBtn, tabSongs, tabQueue, tabChat, resetOrderBtn;
    private EditText searchInput, chatInput;
    private View searchRow, chatInputRow, playerCard, uploadRow;

    private final Runnable progressTick = new Runnable() {
        @Override public void run() {
            updateProgress();
            main.postDelayed(this, 1000);
        }
    };

    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName className, IBinder binder) {
            service = ((PlaybackService.LocalBinder) binder).getService();
            bound = true;
            service.register(server, name, code, RoomActivity.this);
            service.setVolume(volumeSeek.getProgress() / 100f, muted);
            requestNotificationPermission();
        }

        @Override public void onServiceDisconnected(ComponentName className) {
            service = null;
            bound = false;
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_room);
        Intent it = getIntent();
        server = it.getStringExtra("server");
        name = it.getStringExtra("name");
        code = it.getStringExtra("code");
        if (server == null) server = "";
        if (name == null) name = "听友";
        if (code == null) code = "";

        bindViews();
        applySystemBarInsets();

        songAdapter = new SongAdapter(this);
        LetterBar letters = findViewById(R.id.letterBar);
        letters.onJump = position -> {
            recycler.stopScroll();
            ((LinearLayoutManager) recycler.getLayoutManager()).scrollToPositionWithOffset(position, 0);
        };
        songAdapter.onGroups = letters::setGroups;
        chatAdapter = new ChatAdapter();
        recycler.setLayoutManager(new LinearLayoutManager(this));
        recycler.setAdapter(songAdapter);

        muted = Prefs.muted(this);
        float vol = Prefs.volume(this);
        volumeSeek.setProgress(Math.round(vol * 100));
        muteBtn.setText(muted ? "恢复" : "静音");

        setTab("songs");
        bindActions();
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                // Back is an explicit exit. System-driven destruction in the background must leave the media service running.
                leaveRoom();
            }
        });
        startService(new Intent(this, PlaybackService.class));
        bindService(new Intent(this, PlaybackService.class), connection, Context.BIND_AUTO_CREATE);
        main.postDelayed(progressTick, 1000);
    }

    private void bindViews() {
        roomTitle = findViewById(R.id.roomTitle);
        onlineText = findViewById(R.id.onlineText);
        songTitle = findViewById(R.id.songTitle);
        songArtist = findViewById(R.id.songArtist);
        timeText = findViewById(R.id.timeText);
        durationText = findViewById(R.id.durationText);
        roomHint = findViewById(R.id.roomHint);
        progressSeek = findViewById(R.id.progressSeek);
        volumeSeek = findViewById(R.id.volumeSeek);
        playBtn = findViewById(R.id.playBtn);
        muteBtn = findViewById(R.id.muteBtn);
        modeBtn = findViewById(R.id.modeBtn);
        resetOrderBtn = findViewById(R.id.resetOrderBtn);
        tabSongs = findViewById(R.id.tabSongs);
        tabQueue = findViewById(R.id.tabQueue);
        tabChat = findViewById(R.id.tabChat);
        searchInput = findViewById(R.id.searchInput);
        chatInput = findViewById(R.id.chatInput);
        searchRow = findViewById(R.id.searchRow);
        chatInputRow = findViewById(R.id.chatInputRow);
        playerCard = findViewById(R.id.playerCard);
        uploadRow = findViewById(R.id.uploadRow);
        recycler = findViewById(R.id.recycler);
        queueInfo = findViewById(R.id.queueInfo);
    }

    private void applySystemBarInsets() {
        View root = findViewById(R.id.roomRoot);
        final int left = root.getPaddingLeft(), top = root.getPaddingTop();
        final int right = root.getPaddingRight(), bottom = root.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            boolean keyboard = insets.isVisible(WindowInsetsCompat.Type.ime());
            v.setPadding(left + bars.left, top + bars.top, right + bars.right,
                    bottom + Math.max(bars.bottom, ime.bottom));
            // Give search results / chat history room while typing instead of hiding it behind the IME.
            int focusMode = keyboard ? View.GONE : View.VISIBLE;
            if (playerCard.getVisibility() != focusMode) playerCard.setVisibility(focusMode);
            if (uploadRow.getVisibility() != focusMode) uploadRow.setVisibility(focusMode);
            if (keyboard && tab.equals("chat") && !chats.isEmpty()) {
                recycler.post(() -> {
                    if (tab.equals("chat")) recycler.scrollToPosition(chats.size() - 1);
                });
            }
            return insets;
        });
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), root);
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);
        ViewCompat.requestApplyInsets(root);
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
        }
    }

    private void bindActions() {
        findViewById(R.id.playBtn).setOnClickListener(v -> { if (service != null) service.togglePlay(); });
        findViewById(R.id.prevBtn).setOnClickListener(v -> { if (service != null) service.control("prev"); });
        findViewById(R.id.nextBtn).setOnClickListener(v -> { if (service != null) service.control("next"); });
        findViewById(R.id.leaveBtn).setOnClickListener(v -> leaveRoom());
        findViewById(R.id.changeCodeBtn).setOnClickListener(v -> showChangeCode());
        findViewById(R.id.sendBtn).setOnClickListener(v -> sendChat());
        findViewById(R.id.uploadBtn).setOnClickListener(v -> pickFiles(REQ_FILES));
        findViewById(R.id.uploadZipBtn).setOnClickListener(v -> pickFiles(REQ_ZIP));
        findViewById(R.id.resetOrderBtn).setOnClickListener(v -> {
            if (service != null) service.control("resetOrder");
        });

        tabSongs.setOnClickListener(v -> setTab("songs"));
        tabQueue.setOnClickListener(v -> setTab("queue"));
        tabChat.setOnClickListener(v -> setTab("chat"));
        modeBtn.setOnClickListener(v -> showModePicker());

        muteBtn.setOnClickListener(v -> {
            muted = !muted;
            Prefs.setMuted(this, muted);
            muteBtn.setText(muted ? "恢复" : "静音");
            if (service != null) service.setVolume(volumeSeek.getProgress() / 100f, muted);
        });

        volumeSeek.setOnSeekBarChangeListener(new SimpleSeek() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (!fromUser) return;
                float v = p / 100f;
                Prefs.setVolume(RoomActivity.this, v);
                if (service != null) service.setVolume(v, muted);
            }
        });

        progressSeek.setOnSeekBarChangeListener(new SimpleSeek() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (fromUser && !state.currentSongId.isEmpty()) timeText.setText(Models.fmtTime((long) p * 1000));
            }
            @Override public void onStartTrackingTouch(SeekBar s) { seeking = true; }
            @Override public void onStopTrackingTouch(SeekBar s) {
                seeking = false;
                if (service != null) service.control("seek", "positionMs", (long) s.getProgress() * 1000);
            }
        });

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (songAdapter != null) songAdapter.setQuery(s.toString());
            }
        });

        chatInput.setOnEditorActionListener((v, action, event) -> {
            if (action == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) { sendChat(); return true; }
            return false;
        });
    }

    private void sendChat() {
        String t = chatInput.getText().toString().trim();
        if (t.isEmpty()) return;
        if (service != null) service.chat(t);
        chatInput.setText("");
    }

    private void pickFiles(int req) {
        if (service == null) { hint("尚未加入房间，无法上传"); return; }
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, req == REQ_FILES);
        try { startActivityForResult(i, req); }
        catch (Exception e) { hint("无法打开文件选择器"); }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        List<Uri> uris = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) uris.add(clip.getItemAt(i).getUri());
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (uris.isEmpty() || service == null) return;
        service.upload(uris, requestCode == REQ_ZIP);
    }

    private void showChangeCode() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        input.setTextSize(16);
        input.setHint("新的房间号（1~12 位数字）");
        input.setText(code);
        input.setSelection(input.getText().length());
        input.setTextColor(getColor(R.color.text));
        input.setHintTextColor(getColor(R.color.muted));
        float density = getResources().getDisplayMetrics().density;
        FrameLayout box = new FrameLayout(this);
        box.setPadding(Math.round(24 * density), Math.round(8 * density),
                Math.round(24 * density), 0);
        box.addView(input, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle("修改本房间号")
                .setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("确定", (d, w) -> {
                    String v = input.getText().toString().trim();
                    if (!v.isEmpty() && service != null) service.control("setCode", "newCode", v);
                })
                .show();
    }

    private void showModePicker() {
        final PlaybackService currentService = service;
        if (currentService == null) return;
        String[] keys = {MODE_LOOP, MODE_SINGLE, MODE_SHUFFLE};
        String[] labels = {"顺序播放", "单曲循环", "随机播放"};
        int checked = 0;
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].equals(state.mode)) { checked = i; break; }
        }
        new AlertDialog.Builder(this)
                .setTitle("播放模式")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    currentService.control("mode", "mode", keys[which]);
                    dialog.dismiss();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private static String modeLabel(String mode) {
        if (MODE_SINGLE.equals(mode)) return "单曲循环";
        if (MODE_SHUFFLE.equals(mode)) return "随机播放";
        return "顺序播放";
    }

    private void leaveRoom() {
        if (service != null) {
            service.unregister(this);
            service.leaveRoom();
            service = null;
        }
        finish();
    }

    // ------------------------------------------------------------ PlaybackService callbacks (main thread)

    @Override public void onRoomUpdate(Models.RoomState newState, long serverTime,
                                       @Nullable List<Models.Song> newSongs,
                                       @Nullable List<Models.ChatMsg> newChats, boolean full) {
        state = newState;
        if (newSongs != null) {
            songs.clear();
            songs.addAll(newSongs);
            rebuildById();
        }
        if (newChats != null) {
            chats.clear();
            chats.addAll(newChats);
            chatAdapter.setData(chats);
        }
        if (full && tab.equals("chat")) {
            recycler.scrollToPosition(Math.max(0, chats.size() - 1));
        }
        renderAll();
    }

    @Override public void onRoomChat(Models.ChatMsg message) {
        chats.add(message);
        chatAdapter.append(message);
        if (tab.equals("chat")) recycler.scrollToPosition(chats.size() - 1);
    }

    @Override public void onRoomHint(String text) {
        hint(text);
    }

    // ------------------------------------------------------------ 渲染

    private void rebuildById() {
        byId.clear();
        for (Models.Song s : songs) byId.put(s.id, s);
    }

    private void renderAll() {
        if (!state.code.isEmpty()) code = state.code;
        roomTitle.setText(state.name.isEmpty() ? "婵娟" : state.name + " · " + state.code);
        onlineText.setText(state.users.size() + " 人在听");
        Models.Song cur = byId.get(state.currentSongId);
        songTitle.setText(cur == null ? "尚未播放" : (cur.title.isEmpty() ? cur.fileName : cur.title));
        songArtist.setText(cur == null ? "" : cur.artist);
        durationText.setText(Models.fmtTime(state.durationMs));
        playBtn.setText(state.playing ? "暂停" : "播放");
        modeBtn.setText(modeLabel(state.mode));
        long maxSec = Math.max(1, state.durationMs / 1000);
        progressSeek.setMax((int) Math.min(maxSec, Integer.MAX_VALUE));
        renderList();
        updateProgress();
    }

    private void renderList() {
        if (tab.equals("chat")) return;
        List<Models.Song> list = new ArrayList<>();
        boolean queueTab = tab.equals("queue");
        if (queueTab) {
            // 只显示服务端播放计划中已经确定的“接下来”。不能自行打乱或复制整份歌单。
            for (String id : state.upcoming) {
                Models.Song s = byId.get(id);
                if (s != null) list.add(s);
            }
        } else {
            list.addAll(songs);
        }
        boolean reorderable = queueTab && !state.legacyQueue
                && !MODE_SINGLE.equals(state.mode) && state.upcoming.size() > 1;
        songAdapter.setData(list, queueTab, reorderable);
        songAdapter.setCurrent(state.currentSongId);
        songAdapter.setNextUpcoming(queueTab && !state.upcoming.isEmpty() ? state.upcoming.get(0) : "");
        songAdapter.setQuery(searchInput.getText().toString());
        queueInfo.setVisibility(queueTab ? View.VISIBLE : View.GONE);
        if (queueTab) queueInfo.setText(queueSummary());
        resetOrderBtn.setVisibility(reorderable ? View.VISIBLE : View.GONE);
        searchInput.setHint(queueTab ? "搜索接下来将播放的歌曲" : "搜索歌单");
    }

    private String queueSummary() {
        int n = state.upcoming.size();
        if (n == 0) return "接下来没有待播放的歌曲";
        // 兼容旧版后端：仍展示待播预览，避免整页空白；不把推测顺序伪装成真实随机计划。
        if (state.legacyQueue) return "旧版服务端未提供真实待播队列 · 以下为按歌单推算的只读预览";
        if (!state.nextSongId.isEmpty()) {
            if (MODE_SINGLE.equals(state.mode)) return "下一首已指定 · 随后单曲循环";
            if (MODE_SHUFFLE.equals(state.mode)) return "下一首已指定 · 随后按随机顺序继续";
            return "下一首已指定 · 共 " + n + " 首待播";
        }
        if (MODE_SINGLE.equals(state.mode)) return "单曲循环 · 播完后重播当前曲（手动下一首会跳歌）";
        if (MODE_SHUFFLE.equals(state.mode)) return "本轮随机顺序已确定 · 接下来 " + n + " 首";
        return "接下来播放 · 共 " + n + " 首";
    }

    private void updateProgress() {
        if (seeking) return;
        long pos = service == null ? 0 : service.currentPosition();
        timeText.setText(Models.fmtTime(pos));
        progressSeek.setProgress((int) Math.min(Integer.MAX_VALUE, pos / 1000));
    }

    private void setTab(String t) {
        tab = t;
        boolean chat = t.equals("chat");
        if (chat) ((LetterBar) findViewById(R.id.letterBar)).setGroups(java.util.Collections.emptyMap());
        recycler.setAdapter(chat ? chatAdapter : songAdapter);
        searchRow.setVisibility(chat ? View.GONE : View.VISIBLE);
        chatInputRow.setVisibility(chat ? View.VISIBLE : View.GONE);
        tint(tabSongs, t.equals("songs"));
        tint(tabQueue, t.equals("queue"));
        tint(tabChat, chat);
        if (!chat) {
            renderList();
            if (t.equals("queue")) recycler.scrollToPosition(0);
        } else {
            queueInfo.setVisibility(View.GONE);
            recycler.scrollToPosition(Math.max(0, chats.size() - 1));
        }
    }

    private void tint(Button b, boolean active) {
        b.setBackgroundTintList(ColorStateList.valueOf(
                active ? getColor(R.color.gold) : getColor(R.color.panel)));
        b.setTextColor(active ? getColor(R.color.dark) : getColor(R.color.gold));
    }

    private void hint(String text) {
        roomHint.setText(text);
    }

    // ------------------------------------------------------------ 歌单动作

    @Override public void playNow(Models.Song s) {
        if (service != null) service.control("playNow", "songId", s.id);
    }

    @Override public void playNext(Models.Song s) {
        if (service != null) service.control("playNext", "songId", s.id);
    }

    @Override public void moveUp(Models.Song s) {
        if (service == null) return;
        List<String> q = new ArrayList<>(state.upcoming);
        int i = q.indexOf(s.id);
        if (i <= 0) return;
        int target = i - 1;
        String filter = searchInput.getText().toString().trim().toLowerCase(Locale.ROOT);
        if (!filter.isEmpty()) {
            // 搜索过滤下越过不匹配的隐藏项，保证上移后该行在可见列表里确实向前一步。
            while (target >= 0) {
                Models.Song previous = byId.get(q.get(target));
                if (previous != null && (previous.title + " " + previous.artist + " " + previous.fileName)
                        .toLowerCase(Locale.ROOT).contains(filter)) break;
                target--;
            }
        }
        if (target < 0) return;
        Collections.swap(q, i, target);
        // 只调整已经展示给用户的待播计划；随机模式不会因此重新抽签。
        service.control("reorderUpcoming", "queue", new JSONArray(q));
    }

    @Override public void finish() {
        if (code != null && !code.isEmpty()) {
            Intent data = new Intent();
            data.putExtra("code", code);
            setResult(RESULT_OK, data);
        }
        super.finish();
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        if (service != null) {
            service.unregister(this);
            service = null;
        }
        if (bound) {
            try { unbindService(connection); } catch (Exception ignored) {}
            bound = false;
        }
        super.onDestroy();
    }

    private abstract static class SimpleSeek implements SeekBar.OnSeekBarChangeListener {
        @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {}
        @Override public void onStartTrackingTouch(SeekBar s) {}
        @Override public void onStopTrackingTouch(SeekBar s) {}
    }
}
