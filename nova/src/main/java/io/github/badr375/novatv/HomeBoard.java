package io.github.badr375.novatv;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * The scrolling part of the home screen: hero title, the glass Top Row and the grid. Children sit at exact positions
 * computed by the activity (no layout passes of nested views), and the whole board scrolls by translationY.
 */
final class HomeBoard extends ViewGroup {
    static final class Place extends ViewGroup.LayoutParams {
        int x;
        int y;

        Place(int x, int y, int w, int h) {
            super(w, h);
            this.x = x;
            this.y = y;
        }
    }

    private int boardHeight;

    HomeBoard(Context c) {
        super(c);
        setClipChildren(false);
        setClipToPadding(false);
    }

    void setBoardHeight(int h) {
        if (boardHeight != h) {
            boardHeight = h;
            requestLayout();
        }
    }

    /** Adds or moves a child to x, y at w x h pixels. */
    void place(View v, int x, int y, int w, int h) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (v.getParent() != this) {
            addView(v, new Place(x, y, w, h));
            return;
        }
        if (lp instanceof Place) {
            Place p = (Place) lp;
            if (p.x == x && p.y == y && p.width == w && p.height == h) return;
            p.x = x;
            p.y = y;
            p.width = w;
            p.height = h;
            v.setLayoutParams(p);
        } else {
            v.setLayoutParams(new Place(x, y, w, h));
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = Math.max(boardHeight, MeasureSpec.getSize(heightMeasureSpec));
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            ViewGroup.LayoutParams lp = child.getLayoutParams();
            int cw = Math.max(0, lp.width);
            int ch = Math.max(0, lp.height);
            child.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            ViewGroup.LayoutParams lp = child.getLayoutParams();
            if (!(lp instanceof Place)) continue;
            Place p = (Place) lp;
            child.layout(p.x, p.y, p.x + child.getMeasuredWidth(), p.y + child.getMeasuredHeight());
        }
    }

    @Override
    protected boolean checkLayoutParams(ViewGroup.LayoutParams p) {
        return p instanceof Place;
    }

    @Override
    protected ViewGroup.LayoutParams generateDefaultLayoutParams() {
        return new Place(0, 0, 0, 0);
    }

    @Override
    protected ViewGroup.LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) {
        return new Place(0, 0, p.width, p.height);
    }

    @Override
    public boolean shouldDelayChildPressedState() {
        return false;
    }
}
