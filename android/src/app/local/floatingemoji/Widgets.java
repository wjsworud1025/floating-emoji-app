package app.local.floatingemoji;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.List;

final class Widgets {
    static final int INK = 0xff173e39, PAPER = 0xfff6f8f1, MINT = 0xffddf4d3;
    static int dp(Context c, int value) { return Math.round(value * c.getResources().getDisplayMetrics().density); }
    static GradientDrawable shape(Context c, int fill, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, radius));
        return d;
    }
    static TextView text(Context c, String value, int size, boolean bold) {
        TextView t = new TextView(c);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(INK);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }
    static Button button(Context c, String value, boolean primary) {
        Button b = new Button(c);
        b.setText(value);
        b.setAllCaps(false);
        b.setTextColor(primary ? 0xffffffff : INK);
        b.setBackground(shape(c, primary ? INK : MINT, 14));
        b.setMinHeight(dp(c, 48));
        return b;
    }
    static LinearLayout column(Context c, int padding) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, padding);
        l.setPadding(p, p, p, p);
        return l;
    }
    interface Pick { void select(EmojiImage image); }

    interface FolderPick { void select(String folder); }

    static HorizontalScrollView folders(Context c, EmojiFolders folders, String current, FolderPick pick) {
        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(c);
        java.util.List<String> names = folders.names();
        names.add(0, EmojiFolders.ALL);
        for (String name : names) {
            Button b = button(c, name, current.equals(name));
            b.setMinWidth(dp(c, 56));
            b.setPadding(dp(c, 12), 0, dp(c, 12), 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(c, 48));
            lp.setMargins(0, 0, dp(c, 4), 0);
            row.addView(b, lp);
            b.setOnClickListener(v -> pick.select(name));
            if (current.equals(name)) scroll.post(() -> scroll.scrollTo(b.getLeft(), 0));
        }
        scroll.addView(row);
        return scroll;
    }

    static ListView files(Context c, List<EmojiImage> files, Pick pick, Pick manage) {
        ListView list = new ListView(c);
        list.setAdapter(new BaseAdapter() {
            public int getCount() { return files.size(); }
            public EmojiImage getItem(int position) { return files.get(position); }
            public long getItemId(int position) { return position; }
            public View getView(int position, View recycled, ViewGroup parent) {
                EmojiImage item = getItem(position);
                LinearLayout row = new LinearLayout(c);
                row.setGravity(Gravity.CENTER_VERTICAL);
                int gap = dp(c, 8);
                row.setPadding(gap, gap, gap, gap);
                ImageView image = new ImageView(c);
                int side = dp(c, 56);
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setImageBitmap(item.thumbnail(side));
                row.addView(image, side, side);
                TextView title = text(c, item.name(), 15, false);
                title.setPadding(gap * 2, 0, gap, 0);
                row.addView(title);
                return row;
            }
        });
        list.setOnItemClickListener((parent, view, position, id) -> pick.select(files.get(position)));
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            manage.select(files.get(position));
            return true;
        });
        return list;
    }
}
