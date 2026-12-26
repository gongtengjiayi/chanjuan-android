package com.chanyuan.android;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 与婵娟服务端 JSON 对应的数据模型与解析工具 */
public final class Models {

    private Models() {}

    public static class Song {
        public String initial = "";
        public String id = "";
        public String title = "";
        public String artist = "";
        public String fileName = "";
        public String ext = "";
        public long size;
        public long durationMs;

        public static Song from(JSONObject o) {
            Song s = new Song();
            if (o == null) return s;
            s.id = o.optString("id", "");
            s.initial = o.optString("initial", "");
            s.title = o.optString("title", "");
            s.artist = o.optString("artist", "");
            s.fileName = o.optString("fileName", "");
            s.ext = o.optString("ext", "");
            s.size = o.optLong("size", 0);
            s.durationMs = o.optLong("durationMs", 0);
            return s;
        }

        public static List<Song> list(JSONArray a) {
            List<Song> out = new ArrayList<>();
            if (a == null) return out;
            for (int i = 0; i < a.length(); i++) out.add(from(a.optJSONObject(i)));
            return out;
        }
    }

    public static class ChatMsg {
        public String id = "";
        public String name = "";
        public String text = "";
        public long time;
        public String songId = "";
        public String songTitle = "";
        public long positionMs;

        public static ChatMsg from(JSONObject o) {
            ChatMsg m = new ChatMsg();
            if (o == null) return m;
            m.id = o.optString("id", "");
            m.name = o.optString("name", "");
            m.text = o.optString("text", "");
            m.time = o.optLong("time", 0);
            m.songId = o.optString("songId", "");
            m.songTitle = o.optString("songTitle", "");
            m.positionMs = o.optLong("positionMs", 0);
            return m;
        }

        public static List<ChatMsg> list(JSONArray a) {
            List<ChatMsg> out = new ArrayList<>();
            if (a == null) return out;
            for (int i = 0; i < a.length(); i++) out.add(from(a.optJSONObject(i)));
            return out;
        }
    }

    /** Room.snapshot() 的结果 */
    public static class RoomState {
        public String code = "";
        public String name = "";
        public String currentSongId = "";
        public String mode = "";
        public String nextSongId = "";
        public boolean playing;
        public boolean frozen;
        public long positionMs;
        public long durationMs;
        public int currentIndex;
        public List<String> queue = new ArrayList<>();
        /** 服务端已确定的未来播放顺序；不是歌单副本，也不能由客户端自行重新洗牌。 */
        public List<String> upcoming = new ArrayList<>();
        /** 旧版服务端不返回 upcoming；客户端显示只读的兼容预览，不向旧服务端发送重排指令。 */
        public boolean legacyQueue;
        public List<String> users = new ArrayList<>();

        public static RoomState from(JSONObject o) {
            RoomState s = new RoomState();
            if (o == null) return s;
            s.code = o.optString("code", "");
            s.name = o.optString("name", "");
            s.currentSongId = o.optString("currentSongId", "");
            s.mode = o.optString("mode", "");
            // 服务端用真正的 JSON null 表示“没有手动指定下一首”；org.json 的
            // optString 会把它读成字面量 "null"，会被误判成一次真实指定。
            s.nextSongId = o.isNull("nextSongId") ? "" : o.optString("nextSongId", "");
            s.playing = o.optBoolean("playing", false);
            s.frozen = o.optBoolean("frozen", false);
            s.positionMs = o.optLong("positionMs", 0);
            s.durationMs = o.optLong("durationMs", 0);
            s.currentIndex = o.optInt("currentIndex", -1);
            JSONArray q = o.optJSONArray("queue");
            if (q != null) {
                for (int i = 0; i < q.length(); i++) {
                    String id = q.optString(i, "");
                    if (!id.isEmpty()) s.queue.add(id);
                }
            }
            JSONArray up = o.optJSONArray("upcoming");
            s.legacyQueue = up == null;
            if (up != null) {
                for (int i = 0; i < up.length(); i++) {
                    String id = up.optString(i, "");
                    if (!id.isEmpty()) s.upcoming.add(id);
                }
            }
            JSONArray u = o.optJSONArray("users");
            if (u != null) {
                for (int i = 0; i < u.length(); i++) {
                    JSONObject one = u.optJSONObject(i);
                    if (one != null) s.users.add(one.optString("name", "听友"));
                }
            }
            if (s.legacyQueue) s.upcoming = s.legacyUpcomingPreview();
            return s;
        }

        /**
         * 兼容未升级的后端（state 没有 upcoming 字段）。真随机计划只有新版服务端才知道，
         * 这里只给出按当前曲目与模式推算的只读顺序，界面会明确标注“旧版服务端预览”。
         */
        private List<String> legacyUpcomingPreview() {
            List<String> out = new ArrayList<>();
            if (queue.isEmpty()) return out;
            int ci = currentSongId == null ? -1 : queue.indexOf(currentSongId);
            if (ci < 0 && currentIndex >= 0 && currentIndex < queue.size()) ci = currentIndex;
            String current = ci >= 0 ? queue.get(ci) : queue.get(0);
            boolean override = nextSongId != null && !nextSongId.isEmpty() && queue.contains(nextSongId);
            if ("SINGLE".equals(mode)) {
                out.add(override ? nextSongId : current);
                return out;
            }
            if (override) out.add(nextSongId);
            int n = queue.size();
            int start = override ? queue.indexOf(nextSongId) : Math.max(0, ci);
            for (int k = 1; k <= n; k++) {
                String id = queue.get((start + k) % n);
                if (out.contains(id)) continue;
                // 无下一首覆盖时当前曲不提前重复；有覆盖时预告整轮，与新版服务端一致。
                if (!override && id.equals(current)) continue;
                out.add(id);
            }
            return out;
        }
    }

    /** /api/rooms 菜单里的一项 */
    public static class RoomInfo {
        public String code = "";
        public String name = "";
        public int count;
        public int listeners;

        public static RoomInfo from(JSONObject o) {
            RoomInfo r = new RoomInfo();
            if (o == null) return r;
            r.code = o.optString("code", "");
            r.name = o.optString("name", "");
            r.count = o.optInt("count", 0);
            r.listeners = o.optInt("listeners", 0);
            return r;
        }

        public static List<RoomInfo> list(JSONArray a) {
            List<RoomInfo> out = new ArrayList<>();
            if (a == null) return out;
            for (int i = 0; i < a.length(); i++) out.add(from(a.optJSONObject(i)));
            return out;
        }
    }

    public static String fmtTime(long ms) {
        long t = Math.max(0, ms / 1000);
        long h = t / 3600, m = (t % 3600) / 60, s = t % 60;
        if (h > 0) return String.format("%d:%02d:%02d", h, m, s);
        return String.format("%02d:%02d", m, s);
    }

    public static String fmtClock(long ms) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.CHINA);
        return f.format(new java.util.Date(ms));
    }
}
