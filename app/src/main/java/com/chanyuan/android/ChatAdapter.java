package com.chanyuan.android;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class ChatAdapter extends RecyclerView.Adapter<ChatAdapter.VH> {

    private final List<Models.ChatMsg> data = new ArrayList<>();

    public void setData(List<Models.ChatMsg> list) {
        data.clear();
        if (list != null) data.addAll(list);
        notifyDataSetChanged();
    }

    public void append(Models.ChatMsg m) {
        data.add(m);
        notifyItemInserted(data.size() - 1);
    }

    @NonNull @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_chat, parent, false);
        return new VH(v);
    }

    @Override public void onBindViewHolder(@NonNull VH h, int position) {
        Models.ChatMsg m = data.get(position);
        h.name.setText(m.name);
        h.time.setText(Models.fmtClock(m.time));
        String ctx = "《" + (m.songTitle.isEmpty() ? "尚未播放" : m.songTitle) + "》 "
                + Models.fmtTime(m.positionMs) + " 时";
        h.context.setText(ctx);
        h.message.setText(m.text);
    }

    @Override public int getItemCount() { return data.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView name, time, context, message;
        VH(View v) {
            super(v);
            name = v.findViewById(R.id.nameText);
            time = v.findViewById(R.id.timeText);
            context = v.findViewById(R.id.contextText);
            message = v.findViewById(R.id.messageText);
        }
    }
}
