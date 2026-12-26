package com.chanyuan.android;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/** 与婵娟服务端通信：OkHttp WebSocket 实时通道 + REST 接口 + multipart 上传 */
public class ChanjuanClient {

    public interface Listener {
        void onConnected();
        void onMessage(JSONObject msg);
        void onClosed(String reason);
        void onFailure(String message);
    }

    public interface Cb {
        void ok(JSONObject body);
        void fail(String message);
    }

    private final String server;
    private final String wsUrl;
    private final OkHttpClient http;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Listener listener;
    private WebSocket ws;

    public ChanjuanClient(String server, Listener listener) {
        this.server = normalize(server);
        this.wsUrl = this.server.replaceFirst("^http", "ws") + "/ws";
        this.listener = listener;
        this.http = new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .writeTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(25, TimeUnit.SECONDS)
                .build();
    }

    public String server() { return server; }

    public static String normalize(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return "";
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://" + s;
        while (s.length() > 8 && s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static JSONObject make(Object... kv) {
        JSONObject o = new JSONObject();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            try { o.put(String.valueOf(kv[i]), kv[i + 1]); } catch (Exception ignored) {}
        }
        return o;
    }

    // ------------------------------------------------------------ WebSocket

    public void connect() {
        Request req;
        try { req = new Request.Builder().url(wsUrl).build(); }
        catch (Exception e) {
            main.post(() -> listener.onFailure("服务器地址无效：" + wsUrl));
            return;
        }
        ws = http.newWebSocket(req, new WebSocketListener() {
            @Override public void onOpen(WebSocket w, Response r) {
                main.post(listener::onConnected);
            }
            @Override public void onMessage(WebSocket w, String text) {
                try {
                    JSONObject o = new JSONObject(text);
                    main.post(() -> listener.onMessage(o));
                } catch (Exception ignored) {}
            }
            @Override public void onClosing(WebSocket w, int code, String reason) { w.close(code, reason); }
            @Override public void onClosed(WebSocket w, int code, String reason) {
                main.post(() -> listener.onClosed(reason));
            }
            @Override public void onFailure(WebSocket w, Throwable t, Response r) {
                String m = t.getMessage() == null ? "连接失败" : t.getMessage();
                main.post(() -> listener.onFailure(m));
            }
        });
    }

    public boolean send(JSONObject o) {
        WebSocket w = ws;
        return w != null && w.send(o.toString());
    }

    public void join(String name, String code) {
        send(make("type", "join", "name", name, "room", code));
    }

    public void control(String action, Object... kv) {
        JSONObject o = make("type", "control", "action", action);
        for (int i = 0; i + 1 < kv.length; i += 2) {
            try { o.put(String.valueOf(kv[i]), kv[i + 1]); } catch (Exception ignored) {}
        }
        send(o);
    }

    public void chat(String text) { send(make("type", "chat", "text", text)); }

    public void ping(long t) { send(make("type", "ping", "t", t)); }

    public void trackEnded(String songId) { send(make("type", "trackEnded", "songId", songId)); }

    public void reportDuration(String songId, long durationMs) {
        send(make("type", "reportDuration", "songId", songId, "durationMs", durationMs));
    }

    public void close() {
        if (ws != null) { try { ws.close(1000, "bye"); } catch (Exception ignored) {} }
        ws = null;
    }

    public void shutdown() { close(); pool.shutdownNow(); }

    // ------------------------------------------------------------ REST

    public void health(Cb cb) { get("/api/health", cb); }

    public void rooms(String key, Cb cb) {
        get("/api/rooms?key=" + Uri.encode(key == null ? "" : key), cb);
    }

    public void roomName(String code, Cb cb) {
        get("/api/room-name?code=" + Uri.encode(code == null ? "" : code), cb);
    }

    public void rescan(Cb cb) {
        postEmpty("/api/rescan", cb);
    }

    private void get(String path, Cb cb) {
        pool.execute(() -> {
            try (Response r = http.newCall(new Request.Builder().url(server + path).get().build()).execute()) {
                handle(r, cb);
            } catch (Exception e) {
                fail(cb, e.getMessage() == null ? "请求失败" : e.getMessage());
            }
        });
    }

    private void postEmpty(String path, Cb cb) {
        pool.execute(() -> {
            try (Response r = http.newCall(new Request.Builder().url(server + path)
                    .post(RequestBody.create(new byte[0], null)).build()).execute()) {
                handle(r, cb);
            } catch (Exception e) {
                fail(cb, e.getMessage() == null ? "请求失败" : e.getMessage());
            }
        });
    }

    private void handle(Response r, Cb cb) throws Exception {
        String body = r.body() == null ? "{}" : r.body().string();
        JSONObject parsed;
        try { parsed = new JSONObject(body); } catch (Exception e) { parsed = new JSONObject(); }
        if (!r.isSuccessful()) {
            String detail = parsed.optString("error", parsed.optString("message", ""));
            fail(cb, detail.isEmpty() ? "HTTP " + r.code() : detail);
            return;
        }
        final JSONObject o = parsed;
        main.post(() -> cb.ok(o));
    }

    private void fail(Cb cb, String m) { main.post(() -> cb.fail(m)); }

    // ------------------------------------------------------------ 上传

    /** zip=false 时一次传多首音频；zip=true 时只取第一个 Uri 作为压缩包 */
    public void upload(Context ctx, String token, String code, List<Uri> uris, boolean zip, Cb cb) {
        pool.execute(() -> {
            List<File> temps = new ArrayList<>();
            try {
                MultipartBody.Builder b = new MultipartBody.Builder().setType(MultipartBody.FORM);
                b.addFormDataPart("token", token);
                b.addFormDataPart("code", code);
                int limit = zip ? Math.min(1, uris.size()) : uris.size();
                for (int i = 0; i < limit; i++) {
                    Uri u = uris.get(i);
                    String name = displayName(ctx, u);
                    File f = copyToCache(ctx, u);
                    temps.add(f);
                    String part = zip ? "zip" : "files";
                    String mime = zip ? "application/zip" : "audio/*";
                    b.addFormDataPart(part, name, RequestBody.create(f, MediaType.parse(mime)));
                }
                Request req = new Request.Builder()
                        .url(server + (zip ? "/api/upload/zip" : "/api/upload"))
                        .post(b.build()).build();
                try (Response r = http.newCall(req).execute()) { handle(r, cb); }
            } catch (Exception e) {
                fail(cb, e.getMessage() == null ? "上传失败" : e.getMessage());
            } finally {
                for (File f : temps) { try { f.delete(); } catch (Exception ignored) {} }
            }
        });
    }

    private static String displayName(Context c, Uri u) {
        String n = u.getLastPathSegment();
        try (Cursor cur = c.getContentResolver().query(u, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int i = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0 && cur.getString(i) != null) n = cur.getString(i);
            }
        } catch (Exception ignored) {}
        if (n == null || n.isEmpty()) n = "song.mp3";
        return n.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private static File copyToCache(Context c, Uri u) throws Exception {
        File dir = new File(c.getCacheDir(), "upload");
        if (!dir.exists()) dir.mkdirs();
        File f = new File(dir, "up-" + System.nanoTime());
        try (InputStream in = c.getContentResolver().openInputStream(u);
             FileOutputStream out = new FileOutputStream(f)) {
            if (in == null) throw new Exception("无法读取所选文件");
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        return f;
    }
}
