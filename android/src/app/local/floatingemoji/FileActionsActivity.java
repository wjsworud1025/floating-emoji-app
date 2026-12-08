package app.local.floatingemoji;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.IOException;
import java.util.List;

/** Photo management sheet shared by the library and the floating picker. */
public final class FileActionsActivity extends Activity {
    private static final int DELETE_RED = 0xffb42332;
    private enum Page { MENU, RENAME, MOVE, DELETE }
    private Page page;
    private Library library;
    private EmojiFolders folders;
    private EmojiImage image;
    private Bitmap thumbnail;
    private LinearLayout body;
    private EditText input;
    private boolean submitting;

    static void open(Context context, EmojiImage image, boolean move) {
        Intent intent = new Intent(context, FileActionsActivity.class).setData(image.uri())
                .putExtra("move", move);
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null && state.getBoolean("submitting")) { finish(); return; }
        library = new Library(this);
        folders = new EmojiFolders(this);
        try { image = library.selected(getIntent().getData()); }
        catch (IllegalArgumentException e) {
            Toast.makeText(this, "보관함에 파일이 없습니다.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        getWindow().setGravity(Gravity.BOTTOM);
        thumbnail = image.thumbnail(dp(56));
        Page initial = getIntent().getBooleanExtra("move", false) ? Page.MOVE : Page.MENU;
        show(state == null ? initial : Page.valueOf(state.getString("page", initial.name())));
        getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
        if (input != null && state != null) input.setText(state.getString("draft", input.getText().toString()));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (page != null) state.putString("page", page.name());
        state.putBoolean("submitting", submitting);
        if (input != null) state.putString("draft", input.getText().toString());
    }

    private void show(Page next) {
        page = next;
        input = null;
        body = Widgets.column(this, 0);
        body.setPadding(dp(20), 0, dp(20), dp(12));
        ScrollView scroll = new ScrollView(this);
        int radius = dp(20);
        GradientDrawable paper = Widgets.shape(this, Color.WHITE, 0);
        paper.setCornerRadii(new float[]{radius, radius, radius, radius, 0, 0, 0, 0});
        scroll.setBackground(paper);
        scroll.addView(body);
        setContentView(scroll);
        setTitle(image.name());
        addHeader();
        switch (page) {
            case MENU:
                menuAction("이름 편집", R.drawable.action_rename, LibraryViews.INK, Page.RENAME);
                menuAction("폴더 이동", R.drawable.action_move, LibraryViews.INK, Page.MOVE);
                menuAction("파일 삭제", R.drawable.action_delete, DELETE_RED, Page.DELETE);
                divider();
                break;
            case RENAME:
                String stem = ImageName.stem(image.name());
                body.addView(LibraryViews.label(this, "파일 이름 · 확장자 " + image.name().substring(stem.length()), 16, true));
                input = new EditText(this);
                input.setSingleLine();
                input.setText(stem);
                input.selectAll();
                body.addView(input);
                button("저장", () -> {
                    String draft = input.getText().toString();
                    submit(() -> library.rename(image, draft), "이름을 변경했습니다.");
                });
                break;
            case MOVE:
                String current = folders.folderOf(image);
                body.addView(LibraryViews.label(this, "이동할 폴더", 16, true));
                List<String> names = folders.names();
                for (String name : names) {
                    if (!name.equals(current)) button(name, () -> submit(() -> {
                        library.selected(image.uri());
                        folders.move(image, name);
                    }, name + " 폴더로 이동했습니다."));
                }
                if (names.size() == 1)
                    body.addView(Widgets.text(this, "홈의 ‘새 폴더’에서 이동할 폴더를 만들어 주세요.", 15, false));
                break;
            case DELETE:
                showDeleteConfirmation();
                return;
        }
        button("취소", this::finish);
    }

    private int dp(int value) { return Widgets.dp(this, value); }

    private void addHeader() {
        FrameLayout gripArea = new FrameLayout(this);
        View grip = new View(this);
        grip.setBackground(Widgets.shape(this, 0xffbfc1c4, 2));
        gripArea.addView(grip, new FrameLayout.LayoutParams(dp(36), dp(4), Gravity.CENTER));
        body.addView(gripArea, -1, dp(24));
        gripArea.setOnTouchListener(new View.OnTouchListener() {
            private float startY;
            public boolean onTouch(View view, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    startY = event.getRawY();
                    view.getParent().requestDisallowInterceptTouchEvent(true);
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP && !submitting
                        && event.getRawY() - startY >= dp(32)) finish();
                return true;
            }
        });

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, dp(4), 0, dp(14));
        ImageView photo = new ImageView(this);
        photo.setBackground(Widgets.shape(this, 0xfff3f4f5, 6));
        photo.setClipToOutline(true);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photo.setImageBitmap(thumbnail);
        int size = dp(page == Page.DELETE ? 44 : 56);
        header.addView(photo, size, size);
        LinearLayout labels = Widgets.column(this, 0);
        labels.setPadding(dp(12), 0, 0, 0);
        TextView filename = LibraryViews.label(this, image.name(), 19, true);
        filename.setAccessibilityHeading(true);
        labels.addView(filename);
        if (page != Page.DELETE) {
            TextView folder = LibraryViews.label(this, folders.folderOf(image), 14, false);
            folder.setTextColor(LibraryViews.GRAY);
            labels.addView(folder);
        }
        header.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(header);
        divider();
    }

    private void divider() {
        body.addView(LibraryViews.divider(this), -1, dp(1));
    }

    private void menuAction(String label, int icon, int color, Page destination) {
        Button row = LibraryViews.action(this, label, color);
        row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        row.setMinHeight(dp(52));
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
        row.setCompoundDrawablePadding(dp(16));
        row.setOnClickListener(v -> show(destination));
        body.addView(row, -1, -2);
    }

    private void showDeleteConfirmation() {
        TextView question = LibraryViews.label(this, "파일을 삭제할까요?", 20, true);
        question.setSingleLine(false);
        question.setPadding(0, dp(16), 0, dp(6));
        body.addView(question);
        TextView message = Widgets.text(this, "보관함 파일과 전송용 변환본이 삭제됩니다.\n갤러리 원본은 유지됩니다.", 15, false);
        message.setTextColor(LibraryViews.GRAY);
        message.setPadding(0, 0, 0, dp(16));
        body.addView(message);
        LinearLayout actions = new LinearLayout(this);
        Button cancel = confirmationButton("취소", false);
        cancel.setOnClickListener(v -> finish());
        actions.addView(cancel, new LinearLayout.LayoutParams(0, -2, 1));
        Button delete = confirmationButton("삭제 확인", true);
        delete.setOnClickListener(v -> submit(() -> library.delete(image, folders), "보관함 파일을 삭제했습니다."));
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, -2, 1);
        half.setMarginStart(dp(8));
        actions.addView(delete, half);
        body.addView(actions);
    }

    private Button confirmationButton(String label, boolean destructive) {
        Button button = LibraryViews.action(this, label, destructive ? Color.WHITE : LibraryViews.INK);
        GradientDrawable shape = Widgets.shape(this, destructive ? DELETE_RED : Color.WHITE, 8);
        if (!destructive) shape.setStroke(dp(1), 0xffc8cacf);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22000000), shape, null));
        return button;
    }

    private void button(String label, Runnable click) {
        Button b = LibraryViews.action(this, label, LibraryViews.INK);
        body.addView(b);
        b.setOnClickListener(v -> click.run());
    }

    private interface Change { void apply() throws IOException; }

    private void submit(Change change, String success) {
        if (submitting) return;
        submitting = true;
        setControlsEnabled(body, false);
        MainActivity.IO.execute(() -> {
            String problem = null;
            try { change.apply(); }
            catch (IOException e) { problem = e.getMessage(); }
            catch (IllegalArgumentException e) { problem = "보관함에 파일이 없습니다."; }
            final String error = problem;
            runOnUiThread(() -> {
                Toast.makeText(getApplicationContext(), error == null ? success : error, Toast.LENGTH_SHORT).show();
                if (isFinishing() || isDestroyed()) return;
                submitting = false;
                if (error == null || !image.exists()) { finish(); return; }
                setControlsEnabled(body, true);
                if (input != null) input.setError(error);
            });
        });
    }

    private void setControlsEnabled(View view, boolean enabled) {
        view.setEnabled(enabled);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) setControlsEnabled(group.getChildAt(i), enabled);
        }
    }
}
