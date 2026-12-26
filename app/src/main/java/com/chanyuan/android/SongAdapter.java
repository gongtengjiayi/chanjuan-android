package com.chanyuan.android;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SongAdapter extends RecyclerView.Adapter<SongAdapter.VH> {

    public interface OnAction {
        void playNow(Models.Song s);
        void playNext(Models.Song s);
        void moveUp(Models.Song s);
    }

    private final List<Models.Song> all = new ArrayList<>();
    private final List<Models.Song> shown = new ArrayList<>();
    private final OnAction action;
    private String currentId = "";
    private String nextUpcomingId = "";
    private String query = "";
    private boolean queueMode;
    private boolean reorderable;

    public SongAdapter(OnAction action) { this.action = action; }

    public void setData(List<Models.Song> list, boolean queue, boolean canReorder) {
        all.clear();
        if (list != null) all.addAll(list);
        queueMode = queue;
        reorderable = canReorder;
        applyFilter();
    }

    public void setCurrent(String id) {
        currentId = id == null ? "" : id;
        notifyDataSetChanged();
    }

    public void setNextUpcoming(String id) {
        nextUpcomingId = id == null ? "" : id;
        notifyDataSetChanged();
    }

    public void setQuery(String q) {
        if (query.equals(q)) return;
        query = q == null ? "" : q;
        applyFilter();
    }

    java.util.function.Consumer<java.util.Map<String, Integer>> onGroups;

    private void applyFilter() {
        java.util.Map<String, Integer> groups = new java.util.LinkedHashMap<>();
        shown.clear();
        String q = query.trim().toLowerCase(Locale.ROOT);
        for (Models.Song s : all) {
            if (q.isEmpty() || (s.title + " " + s.artist + " " + s.fileName)
                    .toLowerCase(Locale.ROOT).contains(q)) {
                if (!queueMode && !s.initial.isEmpty()) groups.putIfAbsent(s.initial, shown.size());
                shown.add(s);
            }
        }
        if (onGroups != null) onGroups.accept(groups);
        notifyDataSetChanged();
    }

    @NonNull @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_song, parent, false);
        return new VH(v);
    }

    @Override public void onBindViewHolder(@NonNull VH h, int position) {
        Models.Song s = shown.get(position);
        boolean actualCurrent = s.id.equals(currentId);
        boolean cur = !queueMode && actualCurrent;
        // 队列页的序号代表真实待播次序；单曲循环时当前曲会作为第 1 条“下一次重播”，不能画成正在播放标记。
        boolean nextUpcoming = queueMode && s.id.equals(nextUpcomingId);
        h.index.setText(cur ? "♪" : String.valueOf(position + 1));
        h.index.setTextColor(cur || nextUpcoming ? 0xFFF4D8A4 : 0xFF93A2BB);
        h.title.setText(s.title.isEmpty() ? s.fileName : s.title);
        h.artist.setText(s.artist);
        h.playNow.setOnClickListener(v -> action.playNow(s));
        h.playNext.setOnClickListener(v -> action.playNext(s));
        // 当前正在播放的歌曲不能再设为“下一首”；在单曲循环的队列预览中它就是这一条。
        h.playNext.setEnabled(!actualCurrent);
        h.playNext.setAlpha(actualCurrent ? 0.35f : 1f);
        h.moveUp.setVisibility(queueMode && reorderable && position > 0 ? View.VISIBLE : View.GONE);
        h.moveUp.setOnClickListener(v -> action.moveUp(s));
    }

    @Override public int getItemCount() { return shown.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView index, title, artist, playNow, playNext, moveUp;
        VH(View v) {
            super(v);
            index = v.findViewById(R.id.indexText);
            title = v.findViewById(R.id.titleText);
            artist = v.findViewById(R.id.artistText);
            playNow = v.findViewById(R.id.playNowBtn);
            playNext = v.findViewById(R.id.playNextBtn);
            moveUp = v.findViewById(R.id.moveUpBtn);
        }
    }
}
