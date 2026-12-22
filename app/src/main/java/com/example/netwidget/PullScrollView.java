package com.example.netwidget;

import android.content.Context;
import android.view.MotionEvent;
import android.widget.ScrollView;
import android.widget.TextView;

// Обновление потягиванием вниз без внешних библиотек
class PullScrollView extends ScrollView {
    private final TextView hint;
    private final Runnable action;
    private final float threshold;
    private float startX, startY;
    private boolean tracking;

    private final Runnable hide;

    PullScrollView(Context c, TextView hint, Runnable action) {
        super(c);
        this.hint = hint;
        this.action = action;
        threshold = 110 * c.getResources().getDisplayMetrics().density;
        hide = () -> hint.setVisibility(GONE);
    }

    // Смотрим на все касания, не отбирая их у кнопок и прокрутки
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                tracking = getScrollY() == 0;
                startX = e.getX();
                startY = e.getY();
                break;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) break;
                float dy = e.getY() - startY;
                if (getScrollY() > 0 || e.getPointerCount() > 1) {
                    tracking = false;
                    hint.setVisibility(GONE);
                } else if (dy > threshold / 3 && dy > Math.abs(e.getX() - startX)) {
                    removeCallbacks(hide);
                    hint.setText(dy > threshold ? R.string.pull_release : R.string.pull_down);
                    hint.setVisibility(VISIBLE);
                } else {
                    hint.setVisibility(GONE);
                }
                break;
            case MotionEvent.ACTION_UP:
                float total = e.getY() - startY;
                if (tracking && getScrollY() == 0 && total > threshold
                        && total > Math.abs(e.getX() - startX)) {
                    hint.setText(R.string.pull_refreshing);
                    hint.setVisibility(VISIBLE);
                    action.run();
                    postDelayed(hide, 1500);
                } else if (tracking) {
                    hint.setVisibility(GONE);
                }
                tracking = false;
                break;
            case MotionEvent.ACTION_CANCEL:
                tracking = false;
                hint.setVisibility(GONE);
                break;
        }
        return super.dispatchTouchEvent(e);
    }
}
