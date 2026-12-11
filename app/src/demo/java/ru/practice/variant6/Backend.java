package ru.practice.variant6;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

final class Backend implements ChatStore {
    private final SharedPreferences preferences;
    private Runnable refreshChats = () -> {};
    private Runnable refreshMessages = () -> {};

    Backend(Context context) {
        preferences = context.getSharedPreferences("demo_chats", Context.MODE_PRIVATE);
    }

    @Override
    public void start(Result<String> ready, Result<String> error) {
        ready.receive("");
    }

    @Override
    public Subscription chats(Result<List<Chat>> update, Result<String> error) {
        refreshChats = () -> update.receive(java.util.Arrays.asList(
                chat("anna", "Анна", "Встречаемся после занятий?", 3),
                chat("max", "Максим", "Спасибо за материалы!", 2),
                chat("group", "Учебная группа", "Задание выложено", 1)));
        refreshChats.run();
        return () -> refreshChats = () -> {};
    }

    private Chat chat(String id, String name, String initial, long order) {
        long time = preferences.getLong(id + "_time", 0);
        long pinTime = preferences.getLong(id + "_pin", 0);
        JSONArray history = history(id);
        String preview = history.length() == 0 ? initial : history.optString(history.length() - 1);
        return new Chat(id, name, pinTime > 0, pinTime, preview, time == 0 ? order : time);
    }

    @Override
    public Subscription messages(String id, Result<List<String>> update, Result<String> error) {
        refreshMessages = () -> {
            List<String> messages = new ArrayList<>();
            switch (id) {
                case "anna": messages.add("Собеседник: Встречаемся после занятий?"); break;
                case "max": messages.add("Собеседник: Спасибо за материалы!"); break;
                case "group": messages.add("Собеседник: Задание выложено"); break;
            }
            JSONArray history = history(id);
            for (int i = 0; i < history.length(); i++) {
                messages.add("Вы: " + history.optString(i));
            }
            update.receive(messages);
        };
        refreshMessages.run();
        return () -> refreshMessages = () -> {};
    }

    @Override
    public void open(String companion, Result<String> complete, Result<String> error) {
        error.receive("В демонстрации доступны три готовых чата.");
    }

    @Override
    public void send(String id, String text, Runnable complete, Result<String> error) {
        JSONArray history = history(id).put(text);
        preferences.edit().putString(id + "_messages", history.toString())
                .putLong(id + "_time", System.currentTimeMillis()).apply();
        refreshMessages.run();
        refreshChats.run();
        complete.run();
    }

    @Override
    public void setPinned(String id, boolean pinned, Runnable complete, Result<String> error) {
        preferences.edit().putLong(id + "_pin", pinned ? System.currentTimeMillis() : 0).apply();
        refreshChats.run();
        complete.run();
    }

    private JSONArray history(String id) {
        try {
            return new JSONArray(preferences.getString(id + "_messages", "[]"));
        } catch (JSONException exception) {
            return new JSONArray();
        }
    }
}
