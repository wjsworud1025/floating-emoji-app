package app.local.floatingemoji;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Folder picker and image grid share one non-focusable overlay window. */
final class FloatingFolderPanel extends LinearLayout {
    private final Map<String, List<EmojiImage>> contents = new LinkedHashMap<>();
    private final Widgets.Pick paste, manage;
    private final Runnable resize;
    private final FolderListView folderList;
    private final FrameLayout body;
    private final Button back;
    private final ImageView smile;
    private final TextView title;
    private int heightDp;

    FloatingFolderPanel(Context c, FloatingIcon icon, EmojiFolders folders, List<EmojiImage> images,
            Widgets.Pick paste, Widgets.Pick manage, Widgets.FolderPick manageFolder, Runnable close, Runnable resize) {
        super(c);
        this.paste = paste;
        this.manage = manage;
        this.resize = resize;
        for (String name : folders.names()) contents.put(name, new ArrayList<>());
        for (EmojiImage image : images) {
            List<EmojiImage> group = contents.get(folders.folderOf(image));
            if (group != null) group.add(image);
        }
        contents.put(EmojiFolders.ALL, images);

        setOrientation(VERTICAL);
        GradientDrawable paper = Widgets.shape(c, Color.WHITE, 14);
        int border = Widgets.dp(c, 1);
        paper.setStroke(border, 0xffd6d8da);
        setBackground(paper);
        setPadding(border, border, border, border);
        setClipToOutline(true);
        LinearLayout header = new LinearLayout(c);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int touch = Widgets.dp(c, 48);
        smile = new ImageView(c);
        setIcon(icon);
        smile.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int inset = Widgets.dp(c, 12);
        smile.setPadding(inset, inset, inset, inset);
        header.addView(smile, touch, touch);
        back = LibraryViews.action(c, "‹", LibraryViews.INK);
        back.setTextSize(27);
        back.setContentDescription("폴더 목록으로 돌아가기");
        back.setOnClickListener(v -> { showFolders(); resize.run(); });
        header.addView(back, touch, touch);
        title = LibraryViews.label(c, "", 19, true);
        title.setAccessibilityHeading(true);
        header.addView(title, new LayoutParams(0, -2, 1));
        Button dismiss = LibraryViews.action(c, "×", LibraryViews.INK);
        dismiss.setContentDescription("보관함 닫기");
        dismiss.setTextSize(25);
        dismiss.setOnClickListener(v -> close.run());
        header.addView(dismiss, touch, touch);
        addView(header);
        addView(LibraryViews.divider(c), -1, border);
        body = new FrameLayout(c);
        body.setPadding(inset, 0, inset, 0);
        addView(body, new LayoutParams(-1, 0, 1));
        folderList = new FolderListView(c);
        folderList.setDivider(new ColorDrawable(0xffe2e4e7));
        folderList.setDividerHeight(border);
        List<String> names = new ArrayList<>(contents.keySet());
        folderList.setAdapter(new BaseAdapter() {
            public int getCount() { return names.size(); }
            public String getItem(int position) { return names.get(position); }
            public long getItemId(int position) { return position; }
            public View getView(int position, View recycled, ViewGroup parent) {
                LibraryViews.LibraryRow row = recycled == null ? new LibraryViews.LibraryRow(c, true)
                        : (LibraryViews.LibraryRow) recycled;
                String name = getItem(position);
                List<EmojiImage> files = contents.get(name);
                row.title.setText(name);
                row.detail.setText(files.size() + "개");
                row.cover.setImageBitmap(files.isEmpty() ? null : files.get(0).thumbnail(Widgets.dp(c, 36)));
                row.cover.setVisibility(files.isEmpty() ? View.INVISIBLE : View.VISIBLE);
                return row;
            }
        });
        folderList.setOnItemClickListener((p, v, i, id) -> showGrid(names.get(i)));
        folderList.enableFolders(names, folders, manageFolder);
        showFolders();
    }

    void setIcon(FloatingIcon icon) {
        smile.setImageResource(icon.drawable);
    }

    int preferredHeightDp() { return heightDp; }

    private void showFolders() {
        smile.setVisibility(VISIBLE);
        back.setVisibility(GONE);
        title.setText("폴더");
        body.removeAllViews();
        body.addView(folderList);
        heightDp = Math.min(300, 52 + contents.size() * 69);
    }

    private void showGrid(String name) {
        List<EmojiImage> files = contents.get(name);
        smile.setVisibility(GONE);
        back.setVisibility(VISIBLE);
        title.setText(name);
        body.removeAllViews();
        if (files.isEmpty()) {
            TextView empty = LibraryViews.label(getContext(), "이 폴더에 이미지가 없습니다.", 14, false);
            empty.setGravity(Gravity.CENTER);
            body.addView(empty);
        } else {
            body.addView(LibraryViews.grid(getContext(), files, paste, manage));
        }
        heightDp = files.size() <= 3 ? 180 : 300;
        resize.run();
    }
}
