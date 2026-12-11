package ru.practice.variant6;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public final class MainActivity extends Activity {
    private static final int INK = 0xff172c29;
    private static final int MUTED = 0xff45625b;
    private static final int BACKGROUND = 0xffeff6f2;
    private static final int GREEN = 0xff176345;

    private ChatStore store;
    private ChatStore.Subscription subscription;
    private String uid;
    private String dialogId;
    private String dialogName;
    private LinearLayout screen;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(GREEN);
        getWindow().setNavigationBarColor(INK);
        store = new Backend(this);
        if (state != null) {
            dialogId = state.getString("dialog");
            dialogName = state.getString("name");
        }
        connect();
    }

    private void connect() {
        page("Мои чаты");
        screen.addView(label("Подключение…", 16, MUTED));
        store.start(id -> {
            if (isFinishing() || isDestroyed()) return;
            uid = id;
            showCurrentScreen();
        }, message -> {
            if (isFinishing() || isDestroyed()) return;
            page("Мои чаты");
            screen.addView(label(message, 16, MUTED));
            screen.addView(button("Повторить", this::connect));
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putString("dialog", dialogId);
        state.putString("name", dialogName);
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (uid != null && subscription == null) showCurrentScreen();
    }

    @Override
    protected void onStop() {
        unsubscribe();
        super.onStop();
    }

    @Override
    public void onBackPressed() {
        if (dialogId == null) {
            super.onBackPressed();
            return;
        }
        dialogId = null;
        dialogName = null;
        showChats();
    }

    private void showCurrentScreen() {
        if (dialogId == null) showChats();
        else showMessages();
    }

    private void unsubscribe() {
        if (subscription == null) return;
        subscription.close();
        subscription = null;
    }

    private void page(String title) {
        unsubscribe();
        screen = column();
        screen.setPadding(dp(20), dp(14), dp(20), dp(14));
        screen.setBackgroundColor(BACKGROUND);
        setContentView(screen);
        TextView heading = label(title, 30, INK);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setPadding(0, dp(8), 0, dp(12));
        screen.addView(heading);
    }

    private void showChats() {
        page("Мои чаты");
        if (uid.isEmpty()) {
            screen.addView(label("Демонстрационные чаты", 15, MUTED));
        } else {
            LinearLayout actions = new LinearLayout(this);
            actions.addView(button("Новый чат", this::addChat));
            actions.addView(button("Мой код", this::showCode));
            screen.addView(actions);
        }

        TextView empty = label("Диалогов пока нет", 16, MUTED);
        screen.addView(empty);
        ListView list = listView();
        ArrayAdapter<ChatStore.Chat> adapter = new ArrayAdapter<ChatStore.Chat>(
                this, android.R.layout.simple_list_item_1, new ArrayList<>()) {
            @Override
            public View getView(int position, View recycled, ViewGroup parent) {
                ChatStore.Chat chat = getItem(position);
                LinearLayout row = column();
                row.setPadding(dp(16), dp(12), dp(16), dp(12));
                GradientDrawable background = new GradientDrawable();
                background.setColor(chat.pinned ? 0xffd7efe3 : Color.WHITE);
                background.setCornerRadius(dp(14));
                row.setBackground(background);
                TextView name = label(chat.name, 18, INK);
                name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                row.addView(name);
                if (chat.pinned) row.addView(label("Закреплён", 14, GREEN));
                TextView preview = label(chat.preview.isEmpty() ? "Нет сообщений" : chat.preview, 15, MUTED);
                preview.setMaxLines(1);
                preview.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(preview);
                if (chat.lastTime > 1000) {
                    row.addView(label(DateFormat.getDateTimeInstance(DateFormat.SHORT,
                            DateFormat.SHORT).format(new Date(chat.lastTime)), 12, MUTED));
                }
                return row;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, itemId) -> {
            ChatStore.Chat chat = adapter.getItem(position);
            dialogId = chat.id;
            dialogName = chat.name;
            showMessages();
        });
        list.setOnItemLongClickListener((parent, view, position, itemId) -> {
            ChatStore.Chat chat = adapter.getItem(position);
            String action = chat.pinned ? "Открепить" : "Закрепить";
            new AlertDialog.Builder(this).setTitle(chat.name)
                    .setItems(new String[]{action}, (dialog, index) ->
                            store.setPinned(chat.id, !chat.pinned,
                                    () -> toast(chat.pinned ? "Чат откреплён" : "Чат закреплён"),
                                    this::toast))
                    .show();
            return true;
        });
        subscription = store.chats(chats -> {
            List<ChatStore.Chat> sorted = new ArrayList<>(chats);
            sorted.sort(ChatStore.Chat.ORDER);
            adapter.setNotifyOnChange(false);
            adapter.clear();
            adapter.addAll(sorted);
            adapter.notifyDataSetChanged();
            empty.setVisibility(sorted.isEmpty() ? View.VISIBLE : View.GONE);
        }, this::toast);
    }

    private void addChat() {
        EditText code = new EditText(this);
        code.setSingleLine(true);
        code.setHint("Код собеседника");
        AlertDialog form = new AlertDialog.Builder(this).setTitle("Новый чат")
                .setView(code).setNegativeButton("Отмена", null)
                .setPositiveButton("Открыть", null).create();
        form.setOnShowListener(dialog -> form.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {
                    view.setEnabled(false);
                    store.open(code.getText().toString().trim(), id -> {
                        if (!form.isShowing()) return;
                        form.dismiss();
                        dialogId = id;
                        dialogName = "Переписка";
                        showMessages();
                    }, message -> {
                        view.setEnabled(true);
                        code.setError(message);
                    });
                }));
        form.show();
    }

    private void showCode() {
        new AlertDialog.Builder(this).setTitle("Мой код").setMessage(uid)
                .setPositiveButton("Скопировать", (dialog, which) -> {
                    ClipboardManager clipboard = getSystemService(ClipboardManager.class);
                    clipboard.setPrimaryClip(ClipData.newPlainText("Код чата", uid));
                }).setNegativeButton("Закрыть", null).show();
    }

    private void showMessages() {
        String currentId = dialogId;
        page(dialogName);
        screen.addView(button("К чатам", this::onBackPressed));
        ListView list = listView();
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_1, new ArrayList<>());
        list.setAdapter(adapter);
        EditText input = new EditText(this);
        input.setHint("Сообщение");
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(2000)});
        screen.addView(input);
        Button send = new Button(this);
        send.setText("Отправить");
        send.setOnClickListener(view -> {
            String text = input.getText().toString().trim();
            if (text.isEmpty()) return;
            send.setEnabled(false);
            input.setEnabled(false);
            store.send(currentId, text, () -> {
                input.setText("");
                input.setEnabled(true);
                send.setEnabled(true);
            }, message -> {
                input.setEnabled(true);
                send.setEnabled(true);
                toast(message);
            });
        });
        screen.addView(send);
        subscription = store.messages(currentId, messages -> {
            adapter.setNotifyOnChange(false);
            adapter.clear();
            adapter.addAll(messages);
            adapter.notifyDataSetChanged();
            if (!messages.isEmpty()) list.setSelection(messages.size() - 1);
        }, this::toast);
    }

    private ListView listView() {
        ListView list = new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        list.setDividerHeight(dp(8));
        screen.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        return list;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private TextView label(String text, int size, int color) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private Button button(String text, Runnable click) {
        Button view = new Button(this);
        view.setText(text);
        view.setOnClickListener(button -> click.run());
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
