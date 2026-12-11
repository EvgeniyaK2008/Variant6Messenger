package ru.practice.variant6;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;

import com.google.android.gms.tasks.Task;
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.Query;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class Backend implements ChatStore {
    private final Activity activity;
    private final Context context;
    private DatabaseReference root;
    private String uid;

    Backend(Activity activity) {
        this.activity = activity;
        this.context = activity.getApplicationContext();
    }

    @Override
    public void start(Result<String> ready, Result<String> error) {
        FirebaseApp app;
        try {
            app = firebaseApp();
            root = FirebaseDatabase.getInstance(app).getReference();
        } catch (Exception exception) {
            error.receive("Добавьте настройки Firebase по инструкции в README.");
            return;
        }

        FirebaseAuth auth = FirebaseAuth.getInstance(app);
        if (auth.getCurrentUser() != null) {
            uid = auth.getCurrentUser().getUid();
            publishProfile(ready, error);
            return;
        }
        showSignIn(auth, ready, error);
    }

    private void showSignIn(FirebaseAuth auth, Result<String> ready, Result<String> error) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(24 * activity.getResources().getDisplayMetrics().density);
        form.setPadding(padding, 0, padding, 0);

        EditText email = new EditText(activity);
        email.setHint("Электронная почта");
        email.setSingleLine(true);
        email.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        form.addView(email);

        EditText password = new EditText(activity);
        password.setHint("Пароль");
        password.setSingleLine(true);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        form.addView(password);

        AlertDialog signIn = new AlertDialog.Builder(activity)
                .setTitle("Аккаунт приложения").setView(form)
                .setPositiveButton("Войти", null)
                .setNeutralButton("Создать аккаунт", null)
                .setNegativeButton("Отмена", (dialog, button) -> error.receive("Войдите, чтобы открыть чаты."))
                .setOnCancelListener(dialog -> error.receive("Войдите, чтобы открыть чаты."))
                .create();
        signIn.setOnShowListener(dialog -> {
            signIn.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view ->
                    authenticate(auth, signIn, email, password, false, ready, error));
            signIn.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view ->
                    authenticate(auth, signIn, email, password, true, ready, error));
        });
        signIn.show();
    }

    private void authenticate(FirebaseAuth auth, AlertDialog dialog, EditText email, EditText password,
                              boolean create, Result<String> ready, Result<String> error) {
        String address = email.getText().toString().trim();
        String secret = password.getText().toString();
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(address).matches()) {
            email.setError("Введите адрес электронной почты.");
            return;
        }
        if (secret.isEmpty() || (create && secret.length() < 6)) {
            password.setError(create ? "Используйте минимум 6 символов." : "Введите пароль.");
            return;
        }

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(false);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
        dialog.setCancelable(false);
        Task<AuthResult> request = create ? auth.createUserWithEmailAndPassword(address, secret)
                : auth.signInWithEmailAndPassword(address, secret);
        request.addOnCompleteListener(activity, task -> {
            if (task.isSuccessful() && auth.getCurrentUser() != null) {
                uid = auth.getCurrentUser().getUid();
                dialog.dismiss();
                publishProfile(ready, error);
                return;
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(true);
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
            dialog.setCancelable(true);
            password.setError("Не удалось выполнить запрос. Проверьте данные и подключение.");
        });
    }

    private FirebaseApp firebaseApp() throws Exception {
        if (!FirebaseApp.getApps(context).isEmpty()) return FirebaseApp.getInstance();
        try (InputStream input = context.getAssets().open("google-services.json")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
            JSONObject json = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            JSONObject project = json.getJSONObject("project_info");
            JSONArray clients = json.getJSONArray("client");
            for (int i = 0; i < clients.length(); i++) {
                JSONObject client = clients.getJSONObject(i);
                JSONObject info = client.getJSONObject("client_info");
                if (!context.getPackageName().equals(info.getJSONObject("android_client_info")
                        .getString("package_name"))) continue;
                FirebaseOptions options = new FirebaseOptions.Builder()
                        .setApplicationId(info.getString("mobilesdk_app_id"))
                        .setProjectId(project.getString("project_id"))
                        .setDatabaseUrl(project.getString("firebase_url"))
                        .setApiKey(client.getJSONArray("api_key").getJSONObject(0).getString("current_key"))
                        .build();
                return FirebaseApp.initializeApp(context, options);
            }
            throw new IllegalStateException("Firebase configuration has no matching Android app");
        }
    }

    @Override
    public Subscription chats(Result<List<Chat>> update, Result<String> error) {
        Map<String, Subscription> previews = new HashMap<>();
        Map<String, DataSnapshot> latest = new HashMap<>();
        Map<String, DataSnapshot> entries = new HashMap<>();
        Runnable publish = () -> {
            List<Chat> chats = new ArrayList<>();
            for (DataSnapshot entry : entries.values()) {
                String companion = value(entry.child("companionId"));
                if (companion.isEmpty()) continue;
                String name = "Чат · " + companion.substring(0, Math.min(7, companion.length()));
                DataSnapshot message = latest.get(entry.getKey());
                chats.add(new Chat(entry.getKey(), name,
                        Boolean.TRUE.equals(entry.child("pinned").getValue(Boolean.class)),
                        time(entry.child("pinTime")),
                        message == null ? "" : value(message.child("text")),
                        message == null ? 0 : time(message.child("timestamp"))));
            }
            update.receive(chats);
        };
        Subscription list = observe(root.child("Chats").child(uid), snapshot -> {
            entries.clear();
            for (DataSnapshot entry : snapshot.getChildren()) entries.put(entry.getKey(), entry);
            for (String id : new ArrayList<>(previews.keySet())) {
                if (entries.containsKey(id)) continue;
                previews.remove(id).close();
                latest.remove(id);
            }
            for (String id : entries.keySet()) {
                if (previews.containsKey(id)) continue;
                Subscription preview = observe(messageQuery(id).limitToLast(1), result -> {
                    for (DataSnapshot item : result.getChildren()) latest.put(id, item);
                    publish.run();
                }, error);
                previews.put(id, preview);
            }
            publish.run();
        }, error);
        return () -> {
            list.close();
            for (Subscription preview : previews.values()) preview.close();
        };
    }

    @Override
    public Subscription messages(String id, Result<List<String>> update, Result<String> error) {
        return observe(messageQuery(id).limitToLast(200), snapshot -> {
            List<String> messages = new ArrayList<>();
            for (DataSnapshot message : snapshot.getChildren()) {
                boolean mine = uid.equals(value(message.child("senderId")));
                messages.add((mine ? "Вы: " : "Собеседник: ") + value(message.child("text")));
            }
            update.receive(messages);
        }, error);
    }

    @Override
    public void open(String companion, Result<String> complete, Result<String> error) {
        if (!companion.matches("[A-Za-z0-9_-]{20,128}") || uid.equals(companion)) {
            error.receive("Вставьте код другого устройства.");
            return;
        }

        root.child("Users").child(companion).get().addOnSuccessListener(profile -> {
            if (!profile.exists()) {
                error.receive("Пользователь с таким кодом не найден.");
                return;
            }
            String id = uid.compareTo(companion) < 0 ? uid + ":" + companion : companion + ":" + uid;
            Map<String, Object> updates = new HashMap<>();
            updates.put("Dialogs/" + id + "/members/" + uid, true);
            updates.put("Dialogs/" + id + "/members/" + companion, true);
            updates.put("Chats/" + uid + "/" + id + "/companionId", companion);
            updates.put("Chats/" + companion + "/" + id + "/companionId", uid);
            root.updateChildren(updates).addOnSuccessListener(ignored -> complete.receive(id))
                    .addOnFailureListener(exception -> error.receive("Не удалось открыть чат."));
        }).addOnFailureListener(exception -> error.receive("Не удалось проверить код."));
    }

    private void publishProfile(Result<String> ready, Result<String> error) {
        root.child("Users").child(uid).setValue(true)
                .addOnSuccessListener(ignored -> ready.receive(uid))
                .addOnFailureListener(exception -> error.receive("Не удалось зарегистрировать код чата."));
    }

    @Override
    public void send(String id, String text, Runnable complete, Result<String> error) {
        Map<String, Object> message = new HashMap<>();
        message.put("senderId", uid);
        message.put("text", text);
        message.put("timestamp", ServerValue.TIMESTAMP);
        root.child("Dialogs").child(id).child("messages").push().setValue(message)
                .addOnSuccessListener(ignored -> complete.run())
                .addOnFailureListener(exception -> error.receive("Не удалось отправить сообщение."));
    }

    @Override
    public void setPinned(String id, boolean pinned, Runnable complete, Result<String> error) {
        Map<String, Object> updates = new HashMap<>();
        updates.put("pinned", pinned);
        updates.put("pinTime", pinned ? ServerValue.TIMESTAMP : null);
        root.child("Chats").child(uid).child(id).updateChildren(updates)
                .addOnSuccessListener(ignored -> complete.run())
                .addOnFailureListener(exception -> error.receive("Не удалось изменить закрепление."));
    }

    private Query messageQuery(String id) {
        return root.child("Dialogs").child(id).child("messages").orderByChild("timestamp");
    }

    private Subscription observe(Query query, Result<DataSnapshot> update, Result<String> error) {
        ValueEventListener listener = query.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot snapshot) {
                update.receive(snapshot);
            }

            @Override
            public void onCancelled(DatabaseError failure) {
                error.receive("Не удалось загрузить данные. " + failure.getMessage());
            }
        });
        return () -> query.removeEventListener(listener);
    }

    private static String value(DataSnapshot snapshot) {
        String value = snapshot.getValue(String.class);
        return value == null ? "" : value;
    }

    private static long time(DataSnapshot snapshot) {
        Long time = snapshot.getValue(Long.class);
        return time == null ? 0 : time;
    }
}
