package app.local.floatingemoji;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

/** Native list scrolling until a folder is held; only a completed drop changes storage. */
final class FolderListView extends ListView {
    private final int slop;
    private EmojiFolders folders;
    private List<String> names, before;
    private Widgets.FolderPick menu;
    private BaseAdapter adapter;
    private String held;
    private Bitmap shadow;
    private float fingerY, downY, offset;
    private boolean touching, dragging, cancelNative;

    FolderListView(Context c) {
        super(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
    }

    void enableFolders(List<String> names, EmojiFolders folders, Widgets.FolderPick menu) {
        this.names = names;
        this.folders = folders;
        this.menu = menu;
        ListAdapter installed = getAdapter();
        if (installed instanceof WrapperListAdapter) installed = ((WrapperListAdapter) installed).getWrappedAdapter();
        adapter = (BaseAdapter)installed;
        OnItemLongClickListener files = getOnItemLongClickListener();
        setOnItemLongClickListener((parent, row, index, id) -> {
            if (index >= names.size()) return files != null && files.onItemLongClick(parent, row, index, id);
            String name = names.get(index);
            if (EmojiFolders.ALL.equals(name)) return false;
            if (!touching) { menu.select(name); return true; } // Accessibility or keyboard long click.
            held = name;
            before = new ArrayList<>(names);
            offset = fingerY - row.getTop();
            downY = fingerY;
            cancelNative = true;
            getParent().requestDisallowInterceptTouchEvent(true);
            if (row.getWidth() > 0 && row.getHeight() > 0) {
                shadow = Bitmap.createBitmap(row.getWidth(), row.getHeight(), Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(shadow);
                canvas.drawColor(Color.WHITE);
                row.draw(canvas);
            }
            return true;
        });
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        fingerY = event.getY();
        if (action == MotionEvent.ACTION_DOWN) touching = true;
        if (held == null) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) touching = false;
            return super.onTouchEvent(event);
        }
        if (cancelNative) {
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.onTouchEvent(cancel);
            cancel.recycle();
            cancelNative = false;
        }
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
            finishHold(false);
        } else if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
            if (Math.abs(fingerY - downY) > slop) dragging = true;
            if (dragging) previewPosition();
            if (action == MotionEvent.ACTION_UP) {
                boolean inside = event.getX() >= 0 && event.getX() < getWidth()
                        && fingerY >= 0 && fingerY < getHeight();
                finishHold(inside);
            } else if (dragging) {
                removeCallbacks(edgeScroll);
                postOnAnimation(edgeScroll);
            }
        }
        return true;
    }

    private int firstFolder() { return EmojiFolders.ALL.equals(names.get(0)) ? 1 : 0; }
    private int lastFolder() {
        int last = names.size() - 1;
        return EmojiFolders.ALL.equals(names.get(last)) ? last - 1 : last;
    }
    private void previewPosition() {
        int y = Math.max(0, Math.min(getHeight() - 1, (int)fingerY));
        int hit = pointToPosition(getWidth() / 2, y);
        if (hit == INVALID_POSITION) hit = y < getHeight() / 2 ? getFirstVisiblePosition() : getLastVisiblePosition();
        int to = Math.max(firstFolder(), Math.min(lastFolder(), hit));
        int from = names.indexOf(held);
        if (from != to) {
            names.add(to, names.remove(from));
            adapter.notifyDataSetChanged();
        }
        invalidate();
    }

    private final Runnable edgeScroll = new Runnable() {
        @Override public void run() {
            if (!dragging) return;
            int edge = Math.min(Widgets.dp(getContext(), 32), getHeight() / 4);
            int step = Widgets.dp(getContext(), 8);
            int direction = fingerY < edge ? -1 : fingerY > getHeight() - edge ? 1 : 0;
            if (direction == 0 || !canScrollList(direction)) return;
            int index = names.indexOf(held);
            if ((direction < 0 && index == firstFolder()) || (direction > 0 && index == lastFolder())) return;
            scrollListBy(direction * step);
            previewPosition();
            postOnAnimation(this);
        }
    };

    private void finishHold(boolean accept) {
        removeCallbacks(edgeScroll);
        String name = held;
        boolean showMenu = accept && !dragging;
        if (dragging && accept && !before.equals(names)) {
            List<String> oldOrder = new ArrayList<>(before), newOrder = new ArrayList<>(names);
            oldOrder.remove(EmojiFolders.ALL);
            newOrder.remove(EmojiFolders.ALL);
            accept = folders.reorder(oldOrder, newOrder);
            if (!accept) Toast.makeText(getContext(), "폴더 목록이 변경됐습니다. 다시 열어 주세요.", Toast.LENGTH_SHORT).show();
        }
        if (dragging && !accept) {
            names.clear();
            names.addAll(before);
            adapter.notifyDataSetChanged();
        }
        held = null;
        shadow = null;
        before = null;
        touching = dragging = false;
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        invalidate();
        if (showMenu) menu.select(name);
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (dragging && shadow != null) canvas.drawBitmap(shadow, getPaddingLeft(), fingerY - offset, null);
    }

    @Override protected boolean drawChild(Canvas canvas, View child, long time) {
        if (dragging && shadow != null && getPositionForView(child) == names.indexOf(held)) return false;
        return super.drawChild(canvas, child, time);
    }

    @Override protected void onDetachedFromWindow() {
        if (held != null) finishHold(false);
        touching = false;
        super.onDetachedFromWindow();
    }
}
