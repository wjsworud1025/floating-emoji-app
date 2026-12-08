package app.local.floatingemoji;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.*;
import java.io.IOException;
import java.util.List;

/** One dialog shared by the home list and the floating picker. */
public final class FileActionsActivity extends Activity {
    private enum Page { MENU, RENAME, MOVE, DELETE }
    private Page page;
    private Library library;
    private EmojiFolders folders;
    private EmojiImage image;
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
        Page initial = getIntent().getBooleanExtra("move", false) ? Page.MOVE : Page.MENU;
        show(state == null ? initial : Page.valueOf(state.getString("page", initial.name())));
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
        body = Widgets.column(this, 16);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        setContentView(scroll);
        setTitle(image.name());
        switch (page) {
            case MENU:
                button("이름 편집", () -> show(Page.RENAME));
                button("폴더 이동", () -> show(Page.MOVE));
                button("파일 삭제", () -> show(Page.DELETE));
                break;
            case RENAME:
                String stem = ImageName.stem(image.name());
                body.addView(Widgets.text(this, "파일 이름 · 확장자 " + image.name().substring(stem.length()), 16, true));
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
                body.addView(Widgets.text(this, "현재 폴더 · " + current, 16, true));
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
                body.addView(Widgets.text(this, "보관함의 이 파일과 전송용 변환본을 삭제할까요? 갤러리 원본은 유지됩니다.", 16, false));
                button("삭제 확인", () -> submit(() -> library.delete(image, folders), "보관함 파일을 삭제했습니다."));
                break;
        }
        button("취소", this::finish);
    }

    private void button(String label, Runnable click) {
        Button b = Widgets.button(this, label, false);
        body.addView(b);
        b.setOnClickListener(v -> click.run());
    }

    private interface Change { void apply() throws IOException; }

    private void submit(Change change, String success) {
        if (submitting) return;
        submitting = true;
        for (int i = 0; i < body.getChildCount(); i++) body.getChildAt(i).setEnabled(false);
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
                for (int i = 0; i < body.getChildCount(); i++) body.getChildAt(i).setEnabled(true);
                if (input != null) input.setError(error);
            });
        });
    }
}
