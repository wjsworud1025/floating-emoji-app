package app.local.floatingemoji;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.view.*;
import android.widget.*;
import java.util.*;

/** White library surfaces used by the app activity. */
final class LibraryViews {
    static final int INK = 0xff191b1e, GRAY = 0xff60656d, BLUE = 0xff185cc5;
    private static final int LINE = 0xffe2e4e7, TILE = 0xfff4f5f6;

    static TextView label(Context c, String value, int sp, boolean bold) {
        TextView t = Widgets.text(c, value, sp, bold);
        t.setTextColor(INK);
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    static Button action(Context c, String value, int color) {
        Button b = new Button(c, null, android.R.attr.borderlessButtonStyle);
        b.setText(value);
        b.setTextSize(16);
        b.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{GRAY, color}));
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(Widgets.dp(c, 48));
        b.setMinHeight(Widgets.dp(c, 48));
        int gap = Widgets.dp(c, 8);
        b.setPadding(gap, 0, gap, 0);
        return b;
    }

    static View divider(Context c) {
        View line = new View(c);
        line.setBackgroundColor(LINE);
        return line;
    }

    static HorizontalScrollView tabs(Context c, List<String> names, String current, Widgets.FolderPick pick) {
        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(c);
        for (String name : names) {
            LinearLayout tab = Widgets.column(c, 0);
            boolean selected = name.equals(current);
            Button b = action(c, name, selected ? INK : GRAY);
            b.setSingleLine(true);
            b.setSelected(selected);
            b.setOnClickListener(v -> pick.select(name));
            if (EmojiFolders.custom(name)) b.setOnLongClickListener(v -> {
                FileActionsActivity.openFolder(c, name);
                return true;
            });
            tab.addView(b);
            View indicator = divider(c);
            indicator.setBackgroundColor(selected ? INK : Color.TRANSPARENT);
            tab.addView(indicator, -1, Widgets.dp(c, 2));
            row.addView(tab);
            if (selected) scroll.post(() -> scroll.scrollTo(tab.getLeft(), 0));
        }
        scroll.addView(row);
        return scroll;
    }

    static ListView home(Context c, EmojiFolders folders, List<String> names, List<EmojiImage> files,
            Widgets.FolderPick open, Widgets.Pick preview, Widgets.Pick manage) {
        Map<String, Integer> counts = new HashMap<>();
        for (EmojiImage file : files) {
            String folder = folders.folderOf(file);
            counts.put(folder, counts.getOrDefault(folder, 0) + 1);
        }
        counts.put(EmojiFolders.ALL, files.size());
        FolderListView list = new FolderListView(c);
        list.setDivider(new ColorDrawable(LINE));
        list.setDividerHeight(Widgets.dp(c, 1));
        list.setFooterDividersEnabled(false);
        if (files.isEmpty()) {
            TextView empty = label(c, "사진이나 GIF를 추가해 주세요.", 15, false);
            empty.setGravity(Gravity.CENTER);
            empty.setMinHeight(Widgets.dp(c, 88));
            list.addFooterView(empty, null, false);
        }
        list.setAdapter(new BaseAdapter() {
            public int getCount() { return names.size() + files.size(); }
            public Object getItem(int i) { return i < names.size() ? names.get(i) : files.get(i - names.size()); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View recycled, ViewGroup parent) {
                LibraryRow row = recycled instanceof LibraryRow ? (LibraryRow) recycled : new LibraryRow(c);
                if (i < names.size()) {
                    String name = names.get(i);
                    row.icon.setScaleType(ImageView.ScaleType.CENTER);
                    row.icon.setImageResource(R.drawable.library_folder);
                    row.title.setText(name);
                    row.detail.setText("이미지 " + counts.getOrDefault(name, 0) + "개");
                    row.chevron.setVisibility(View.VISIBLE);
                } else {
                    EmojiImage file = files.get(i - names.size());
                    row.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    row.icon.setImageBitmap(file.thumbnail(Widgets.dp(c, 52)));
                    row.title.setText(file.name());
                    String format = file.mimeType().substring("image/".length()).toUpperCase(Locale.ROOT);
                    row.detail.setText(format + " · " + Formatter.formatFileSize(c, file.size()));
                    row.chevron.setVisibility(View.GONE);
                }
                return row;
            }
        });
        list.setOnItemClickListener((p, v, i, id) -> {
            if (i < names.size()) open.select(names.get(i));
            else if (i < names.size() + files.size()) preview.select(files.get(i - names.size()));
        });
        list.setOnItemLongClickListener((p, v, i, id) -> {
            int index = i - names.size();
            if (index < 0 || index >= files.size()) return false;
            manage.select(files.get(index));
            return true;
        });
        list.enableFolders(names, folders, name -> FileActionsActivity.openFolder(c, name));
        return list;
    }

    static final class LibraryRow extends LinearLayout {
        final ImageView icon, cover;
        final TextView title, detail, chevron;
        LibraryRow(Context c) { this(c, false); }
        LibraryRow(Context c, boolean folderPreview) {
            super(c);
            int gap = Widgets.dp(c, 12);
            setPadding(0, gap, 0, gap);
            setGravity(Gravity.CENTER_VERTICAL);
            icon = new ImageView(c);
            icon.setBackground(Widgets.shape(c, TILE, 5));
            int side = Widgets.dp(c, folderPreview ? 36 : 52);
            addView(icon, side, side);
            LinearLayout captions = Widgets.column(c, 0);
            captions.setPadding(gap, 0, gap, 0);
            title = label(c, "", 17, true);
            detail = label(c, "", 13, false);
            detail.setTextColor(GRAY);
            captions.addView(title);
            captions.addView(detail);
            addView(captions, new LayoutParams(0, -2, 1));
            cover = folderPreview ? new ImageView(c) : null;
            if (folderPreview) {
                icon.setBackground(null);
                icon.setScaleType(ImageView.ScaleType.CENTER);
                icon.setImageResource(R.drawable.library_folder);
                cover.setBackground(Widgets.shape(c, TILE, 5));
                cover.setClipToOutline(true);
                cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
                LayoutParams photo = new LayoutParams(side, side);
                photo.setMarginEnd(gap);
                addView(cover, photo);
            }
            chevron = label(c, "›", 24, false);
            chevron.setTextColor(GRAY);
            chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(chevron);
        }
    }

    static GridView grid(Context c, List<EmojiImage> files, Widgets.Pick preview, Widgets.Pick manage) {
        GridView grid = new GridView(c);
        int gap = Widgets.dp(c, 8);
        grid.setNumColumns(3);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(gap);
        grid.setVerticalSpacing(gap);
        grid.setPadding(0, gap, 0, gap);
        grid.setAdapter(new BaseAdapter() {
            public int getCount() { return files.size(); }
            public EmojiImage getItem(int i) { return files.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View recycled, ViewGroup parent) {
                LinearLayout cell = (LinearLayout) recycled;
                if (cell == null) {
                    cell = Widgets.column(c, 0);
                    ImageView image = new ImageView(c) {
                        @Override protected void onMeasure(int width, int height) {
                            int side = MeasureSpec.getSize(width);
                            setMeasuredDimension(side, side);
                        }
                    };
                    image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    image.setBackground(Widgets.shape(c, TILE, 4));
                    cell.addView(image, -1, -2);
                    TextView title = label(c, "", 13, false);
                    title.setGravity(Gravity.CENTER);
                    title.setPadding(0, gap / 2, 0, gap / 2);
                    cell.addView(title, -1, -2);
                }
                EmojiImage file = getItem(i);
                int side = grid.getColumnWidth();
                ((ImageView) cell.getChildAt(0)).setImageBitmap(file.thumbnail(side > 0 ? side : Widgets.dp(c, 112)));
                ((TextView) cell.getChildAt(1)).setText(file.name());
                return cell;
            }
        });
        grid.setOnItemClickListener((p, v, i, id) -> preview.select(files.get(i)));
        if (manage != null)
            grid.setOnItemLongClickListener((p, v, i, id) -> { manage.select(files.get(i)); return true; });
        return grid;
    }
}
