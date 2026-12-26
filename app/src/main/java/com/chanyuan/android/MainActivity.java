package com.chanyuan.android;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.widget.NestedScrollView;

import org.json.JSONObject;

import java.util.List;

/** 主界面：名称 / 房间号加入、输入 0924 显示房间菜单、输入已存在的房间号提示房间名 */
public class MainActivity extends AppCompatActivity {

    private static final int REQ_ROOM = 100;

    private EditText serverInput, nameInput, roomInput;
    private TextView roomNameHint, entryHint, menuOnline;
    private View secretPanel, historyPanel;
    private NestedScrollView mainRoot;
    private LinearLayout roomList, historyList;
    private TextView historyTitle;
    private RoomAdapter roomAdapter;

    private final Handler main = new Handler(Looper.getMainLooper());
    private ChanjuanClient client;
    private String currentServer = "";
    private String secret = "0924";
    private int lookupSeq;
    private boolean menuOpen;
    private Runnable lookupTask;
    private final Runnable saveRecentTask = new Runnable() {
        @Override public void run() {
            rememberCurrentRoomInput();
        }
    };
    private final Runnable menuTask = new Runnable() {
        @Override public void run() {
            if (!menuOpen) return;
            refreshMenu();
            main.postDelayed(this, 2000);
        }
    };

    private final ChanjuanClient.Listener emptyListener = new ChanjuanClient.Listener() {
        @Override public void onConnected() {}
        @Override public void onMessage(JSONObject msg) {}
        @Override public void onClosed(String reason) {}
        @Override public void onFailure(String message) {}
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);
        mainRoot = findViewById(R.id.mainRoot);
        applySystemBarInsets();

        serverInput = findViewById(R.id.serverInput);
        nameInput = findViewById(R.id.nameInput);
        roomInput = findViewById(R.id.roomInput);
        roomNameHint = findViewById(R.id.roomNameHint);
        entryHint = findViewById(R.id.entryHint);
        menuOnline = findViewById(R.id.menuOnline);
        secretPanel = findViewById(R.id.secretPanel);
        roomList = findViewById(R.id.roomList);
        historyPanel = findViewById(R.id.historyPanel);
        historyList = findViewById(R.id.historyList);
        historyTitle = findViewById(R.id.historyTitle);
        Button clearHistoryBtn = findViewById(R.id.clearHistoryBtn);
        Button joinBtn = findViewById(R.id.joinBtn);

        roomAdapter = new RoomAdapter(roomList, r -> fillRoomCode(r.code));

        String savedServer = Prefs.server(this);
        if (savedServer.isEmpty()) savedServer = "http://192.168.1.10:8090";
        serverInput.setText(savedServer);
        nameInput.setText(Prefs.name(this));
        String recentRoom = Prefs.recentRoom(this);
        if (!recentRoom.isEmpty()) {
            roomInput.setText(recentRoom);
            roomInput.setSelection(recentRoom.length());
        }
        renderHistory();

        roomInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                // Wait until typing settles, so intermediate prefixes of the 0924 password are never saved.
                main.removeCallbacks(saveRecentTask);
                main.postDelayed(saveRecentTask, 450);
                scheduleLookup();
            }
        });
        serverInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                entryHint.setText("");
                roomNameHint.setVisibility(View.GONE);
                scheduleLookup();
            }
        });

        joinBtn.setOnClickListener(v -> doJoin());
        clearHistoryBtn.setOnClickListener(v -> {
            Prefs.clearRoomHistory(this);
            renderHistory();
        });

        // 启动时探一次服务器，顺便取菜单口令
        client().health(new ChanjuanClient.Cb() {
            @Override public void ok(JSONObject body) {
                String c = body.optString("secretCode", "");
                if (!c.isEmpty()) secret = c;
            }
            @Override public void fail(String message) {}
        });
    }

    @Override protected void onPause() {
        main.removeCallbacks(saveRecentTask);
        rememberCurrentRoomInput();
        super.onPause();
    }

    private void rememberCurrentRoomInput() {
        String entered = roomInput.getText().toString().trim();
        if (!entered.equals(secret) && !secret.startsWith(entered) && Prefs.isRecordableRoom(entered)) {
            Prefs.setRecentRoom(this, entered);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        renderHistory();
        // A room can be renamed or its playlist changed while RoomActivity is open.
        scheduleLookup();
        // The old WebSocket's leave event can reach the server just after this screen resumes.
        main.postDelayed(() -> {
            if (!isFinishing() && !isDestroyed()) doLookup();
        }, 900);
        if (menuOpen) { main.removeCallbacks(menuTask); main.post(menuTask); }
    }

    private void applySystemBarInsets() {
        View root = mainRoot;
        final int left = root.getPaddingLeft(), top = root.getPaddingTop();
        final int right = root.getPaddingRight(), bottom = root.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            // decorFitsSystemWindows=false: add IME height ourselves so the form and the 0924 menu
            // have real scrollable space above the keyboard instead of hiding under it.
            v.setPadding(left + bars.left, top + bars.top, right + bars.right,
                    bottom + Math.max(bars.bottom, ime.bottom));
            return insets;
        });
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), root);
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);
        ViewCompat.requestApplyInsets(root);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        main.removeCallbacksAndMessages(null);
        if (client != null) client.shutdown();
    }

    private ChanjuanClient client() {
        String s = ChanjuanClient.normalize(serverInput.getText().toString());
        if (client == null || !s.equals(currentServer)) {
            if (client != null) client.shutdown();
            currentServer = s;
            client = new ChanjuanClient(s, emptyListener);
        }
        return client;
    }

    private void doJoin() {
        String server = serverInput.getText().toString().trim();
        String name = nameInput.getText().toString().trim();
        String code = roomInput.getText().toString().trim();
        if (server.isEmpty()) { entryHint.setText("请先填写服务器地址"); return; }
        if (code.isEmpty()) { entryHint.setText("请输入房间号"); return; }
        if (code.equals(secret)) { entryHint.setText("请先从房间菜单中选择一个房间"); return; }
        if (name.isEmpty()) name = "听友";
        Prefs.setServer(this, ChanjuanClient.normalize(server));
        Prefs.setName(this, name);
        if (!code.equals(secret)) Prefs.setRecentRoom(this, code);
        Intent i = new Intent(this, RoomActivity.class);
        i.putExtra("server", ChanjuanClient.normalize(server));
        i.putExtra("name", name);
        i.putExtra("code", code);
        startActivityForResult(i, REQ_ROOM);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_ROOM && resultCode == Activity.RESULT_OK && data != null) {
            String newCode = data.getStringExtra("code");
            if (newCode != null && !newCode.isEmpty()
                    && !newCode.equals(roomInput.getText().toString())) {
                fillRoomCode(newCode);
            }
            renderHistory();
        }
    }

    /** Shared by the 0924 room menu and the joined-room history chips. */
    private void fillRoomCode(String value) {
        roomInput.setText(value);
        roomInput.setSelection(roomInput.getText().length());
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(roomInput.getWindowToken(), 0);
        roomInput.clearFocus();
        mainRoot.post(() -> mainRoot.smoothScrollTo(0, 0));
    }

    // ------------------------------------------------------------ 房间号提示 / 0924 菜单

    private void scheduleLookup() {
        main.removeCallbacks(lookupTask);
        lookupTask = this::doLookup;
        main.postDelayed(lookupTask, 220);
    }

    private void doLookup() {
        String code = roomInput.getText().toString().trim();
        // Invalidate every in-flight lookup, including when the field is cleared or 0924 is entered.
        final int seq = ++lookupSeq;
        roomNameHint.setVisibility(View.GONE);
        if (code.equals(secret)) { openMenu(); return; }
        closeMenu();
        if (code.isEmpty()) return;
        client().roomName(code, new ChanjuanClient.Cb() {
            @Override public void ok(JSONObject o) {
                if (seq != lookupSeq) return;
                String text;
                if (o.optBoolean("exists", false)) {
                    text = "房间名 · " + o.optString("name", "") + " · "
                            + o.optInt("count", 0) + " 首 · " + o.optInt("listeners", 0) + " 人在听";
                } else {
                    text = "没有找到这个房间号";
                }
                roomNameHint.setText(text);
                roomNameHint.setVisibility(View.VISIBLE);
            }
            @Override public void fail(String message) {
                if (seq != lookupSeq) return;
                roomNameHint.setText("无法连接服务器：" + message);
                roomNameHint.setVisibility(View.VISIBLE);
            }
        });
    }

    private void openMenu() {
        if (!menuOpen) {
            menuOpen = true;
            secretPanel.setVisibility(View.VISIBLE);
            renderHistory();
            revealMenu();
        }
        main.removeCallbacks(menuTask);
        main.post(menuTask);
    }

    private void closeMenu() {
        menuOpen = false;
        secretPanel.setVisibility(View.GONE);
        main.removeCallbacks(menuTask);
        renderHistory();
    }

    /** Bring the freshly opened menu above the keyboard; the page remains freely scrollable afterwards. */
    private void revealMenu() {
        mainRoot.post(() -> {
            if (!menuOpen) return;
            int top = secretPanel.getTop() - Math.round(8 * getResources().getDisplayMetrics().density);
            mainRoot.smoothScrollTo(0, Math.max(0, top));
        });
    }

    /** Recent joins are stored newest-first and rendered as compact, tappable pills. */
    private void renderHistory() {
        historyList.removeAllViews();
        List<String> history = Prefs.roomHistory(this);
        boolean show = !menuOpen && !history.isEmpty();
        historyPanel.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        historyTitle.setText(getString(R.string.history_title) + " · " + history.size());
        float density = getResources().getDisplayMetrics().density;
        for (String code : history) {
            TextView chip = new TextView(this);
            chip.setText(code);
            chip.setTextColor(getColor(R.color.gold2));
            chip.setTextSize(13);
            chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            chip.setGravity(Gravity.CENTER);
            chip.setBackgroundResource(R.drawable.bg_chip);
            chip.setPadding(Math.round(14 * density), 0, Math.round(14 * density), 0);
            chip.setMinWidth(Math.round(56 * density));
            chip.setMinHeight(Math.round(40 * density));
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setContentDescription("回填最近加入的房间号 " + code);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(Math.round(8 * density));
            historyList.addView(chip, lp);
            chip.setOnClickListener(v -> fillRoomCode(code));
        }
    }

    private void refreshMenu() {
        client().rooms(secret, new ChanjuanClient.Cb() {
            @Override public void ok(JSONObject o) {
                roomAdapter.setData(Models.RoomInfo.list(o.optJSONArray("rooms")));
                menuOnline.setText("实时在线 " + roomAdapter.totalListeners() + " 人");
            }
            @Override public void fail(String message) {
                menuOnline.setText("服务器不可用");
            }
        });
    }
}
