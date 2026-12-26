package com.chanyuan.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.Collections;
import java.util.Map;
import java.util.function.IntConsumer;

/** Index positions refer to the filtered catalog, never the playback queue. */
public final class LetterBar extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density = getResources().getDisplayMetrics().density;
    private Map<String, Integer> groups = Collections.emptyMap();
    private String[] letters = {};
    private int active = -1;
    private final TextView preview;
    private final Runnable fade = () -> fadePreview();
    IntConsumer onJump;

    public LetterBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        preview = new TextView(context);
        preview.setGravity(Gravity.CENTER);
        preview.setIncludeFontPadding(false);
        preview.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 32);
        preview.getPaint().setFakeBoldText(true);
        preview.setTextColor(context.getColor(R.color.dark));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(context.getColor(R.color.gold2));
        preview.setBackground(circle);
    }

    // The overlay belongs to the list container so it neither clips to the bar nor takes touches.
    private void showPreview(int index) {
        removeCallbacks(fade);
        preview.animate().cancel();
        ViewGroup host = (ViewGroup) getParent();
        int size = Math.min(getHeight(), Math.round(60 * density));
        int right = getLeft() - Math.round(24 * density);
        int center = Math.round(start() + (index + .5f) * step());
        int top = Math.max(0, Math.min(getHeight() - size, center - size / 2));
        preview.setText(letters[index]);
        preview.setAlpha(1f);
        if (preview.getParent() == null) host.getOverlay().add(preview);
        int spec = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY);
        preview.measure(spec, spec);
        preview.layout(right - size, top, right, top + size);
    }

    private void fadePreview() {
        preview.animate().alpha(0f).setDuration(140).withEndAction(this::hidePreview).start();
    }

    private void hidePreview() {
        removeCallbacks(fade);
        preview.animate().cancel();
        if (getParent() instanceof ViewGroup && preview.getParent() != null) {
            ((ViewGroup) getParent()).getOverlay().remove(preview);
        }
    }

    @Override protected void onDetachedFromWindow() {
        hidePreview();
        super.onDetachedFromWindow();
    }

    void setGroups(Map<String, Integer> next) {
        if (groups.equals(next)) return;
        hidePreview();
        groups = next;
        letters = groups.keySet().toArray(new String[0]);
        active = -1;
        setVisibility(letters.length == 0 ? GONE : VISIBLE);
        invalidate();
    }

    private float step() {
        return Math.min(26 * density, (float) getHeight() / letters.length);
    }

    private float start() {
        return (getHeight() - step() * letters.length) / 2;
    }

    @Override protected void onDraw(Canvas canvas) {
        if (letters.length == 0) return;
        float h = step(), x = getWidth() / 2f;
        paint.setTextSize(Math.min(12 * density, h * .9f));
        float baseline = -(paint.ascent() + paint.descent()) / 2;
        for (int i = 0; i < letters.length; i++) {
            float y = start() + (i + .5f) * h;
            paint.setColor(getContext().getColor(R.color.gold));
            if (i == active) {
                canvas.drawCircle(x, y, h * .5f, paint);
                paint.setColor(getContext().getColor(R.color.dark));
            }
            canvas.drawText(letters[i], x, y + baseline, paint);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (letters.length == 0) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            float y = event.getY() - start();
            if (action == MotionEvent.ACTION_DOWN && (y < 0 || y >= step() * letters.length)) return false;
            int index = Math.max(0, Math.min(letters.length - 1, (int) (y / step())));
            if (index != active || action == MotionEvent.ACTION_DOWN) {
                active = index;
                showPreview(index);
                onJump.accept(groups.get(letters[index]));
                invalidate();
            }
        } else if (action == MotionEvent.ACTION_UP) {
            postDelayed(fade, 240);
            performClick();
        } else if (action == MotionEvent.ACTION_CANCEL) {
            hidePreview();
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }
}
