package com.chanyuan.android;

import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders the 0924 menu as ordinary rows inside the page's single NestedScrollView.
 * Keeping the rows out of a nested RecyclerView lets every drag scroll the whole page,
 * including when the pointer starts on a room row and the keyboard is open.
 */
public class RoomAdapter {

    public interface OnClick { void pick(Models.RoomInfo r); }

    private final List<Models.RoomInfo> data = new ArrayList<>();
    private final LinearLayout container;
    private final LayoutInflater inflater;
    private final OnClick click;

    public RoomAdapter(LinearLayout container, OnClick click) {
        this.container = container;
        this.click = click;
        this.inflater = LayoutInflater.from(container.getContext());
    }

    public void setData(List<Models.RoomInfo> list) {
        data.clear();
        if (list != null) data.addAll(list);
        if (container.getChildCount() != data.size()) rebuild();
        else for (int i = 0; i < data.size(); i++) bind(container.getChildAt(i), data.get(i));
    }

    private void rebuild() {
        container.removeAllViews();
        for (Models.RoomInfo room : data) {
            View row = inflater.inflate(R.layout.item_room, container, false);
            container.addView(row);
            bind(row, room);
        }
    }

    private void bind(View row, Models.RoomInfo room) {
        ((TextView) row.findViewById(R.id.codeText)).setText(room.code);
        ((TextView) row.findViewById(R.id.nameText)).setText(room.name);
        ((TextView) row.findViewById(R.id.infoText))
                .setText(room.count + " 首 · " + room.listeners + " 人在听");
        row.setTag(room);
        row.setOnClickListener(v -> {
            Models.RoomInfo current = (Models.RoomInfo) v.getTag();
            if (current != null) click.pick(current);
        });
    }

    public int totalListeners() {
        int n = 0;
        for (Models.RoomInfo r : data) n += r.listeners;
        return n;
    }
}
