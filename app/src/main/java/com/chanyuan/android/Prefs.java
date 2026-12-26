package com.chanyuan.android;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** 本地偏好：服务器地址、名称、最近输入 / 加入过的房间号、音量与静音状态 */
public final class Prefs {
    private static final String FILE = "chanjuan";
    private static final String K_SERVER = "server";
    private static final String K_NAME = "name";
    private static final String K_VOLUME = "volume";
    private static final String K_MUTED = "muted";
    private static final String K_RECENT_ROOM = "recent_room";
    private static final String K_ROOM_HISTORY = "joined_rooms";
    private static final String SECRET_ROOM = "0924";
    private static final int HISTORY_LIMIT = 20;

    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static String server(Context c) { return sp(c).getString(K_SERVER, ""); }
    public static void setServer(Context c, String v) { sp(c).edit().putString(K_SERVER, v).apply(); }

    public static String name(Context c) { return sp(c).getString(K_NAME, ""); }
    public static void setName(Context c, String v) { sp(c).edit().putString(K_NAME, v).apply(); }

    /** Room numbers are numeric strings (leading zeroes matter). The menu password is never a room number. */
    public static boolean isRecordableRoom(String v) {
        return v != null && v.matches("\\d{1,12}") && !SECRET_ROOM.equals(v);
    }

    /** Last number the user entered, even if it did not lead to a successful join. */
    public static String recentRoom(Context c) {
        String v = sp(c).getString(K_RECENT_ROOM, "");
        return isRecordableRoom(v) ? v : "";
    }

    public static void setRecentRoom(Context c, String v) {
        if (!isRecordableRoom(v)) return;
        sp(c).edit().putString(K_RECENT_ROOM, v).apply();
    }

    /** Successfully joined room numbers, newest first, without duplicates. */
    public static List<String> roomHistory(Context c) {
        List<String> result = new ArrayList<>();
        String raw = sp(c).getString(K_ROOM_HISTORY, "");
        if (raw.isEmpty()) return result;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length() && result.size() < HISTORY_LIMIT; i++) {
                String v = arr.optString(i, "");
                if (isRecordableRoom(v) && !result.contains(v)) result.add(v);
            }
        } catch (JSONException ignored) {
            // Ignore corrupted local history; it is only a convenience list.
        }
        return result;
    }

    /** Call only after the server confirms the room join, so failed attempts never enter history. */
    public static void addJoinedRoom(Context c, String v) {
        if (!isRecordableRoom(v)) return;
        List<String> history = roomHistory(c);
        history.remove(v);
        history.add(0, v);
        while (history.size() > HISTORY_LIMIT) history.remove(history.size() - 1);
        saveHistory(c, history);
        setRecentRoom(c, v);
    }

    /** Keep history truthful when an already joined room changes its number. */
    public static void replaceJoinedRoom(Context c, String oldCode, String newCode) {
        if (!isRecordableRoom(newCode)) return;
        List<String> history = roomHistory(c);
        if (history.contains(oldCode) || history.contains(newCode)) {
            history.remove(oldCode);
            history.remove(newCode);
            history.add(0, newCode);
            saveHistory(c, history);
        }
        setRecentRoom(c, newCode);
    }

    public static void clearRoomHistory(Context c) {
        sp(c).edit().remove(K_ROOM_HISTORY).apply();
    }

    private static void saveHistory(Context c, List<String> history) {
        JSONArray arr = new JSONArray();
        for (String v : history) arr.put(v);
        sp(c).edit().putString(K_ROOM_HISTORY, arr.toString()).apply();
    }

    public static float volume(Context c) { return sp(c).getFloat(K_VOLUME, 0.8f); }
    public static void setVolume(Context c, float v) { sp(c).edit().putFloat(K_VOLUME, v).apply(); }

    public static boolean muted(Context c) { return sp(c).getBoolean(K_MUTED, false); }
    public static void setMuted(Context c, boolean v) { sp(c).edit().putBoolean(K_MUTED, v).apply(); }
}
