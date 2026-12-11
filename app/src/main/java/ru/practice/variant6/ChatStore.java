package ru.practice.variant6;

import java.util.Comparator;
import java.util.List;

interface ChatStore {
    interface Result<T> {
        void receive(T value);
    }

    interface Subscription {
        void close();
    }

    class Chat {
        static final Comparator<Chat> ORDER = Comparator
                .comparing((Chat chat) -> chat.pinned).reversed()
                .thenComparing(Comparator.comparingLong((Chat chat) -> chat.pinTime).reversed())
                .thenComparing(Comparator.comparingLong((Chat chat) -> chat.lastTime).reversed())
                .thenComparing(chat -> chat.id);

        final String id;
        final String name;
        final boolean pinned;
        final long pinTime;
        final String preview;
        final long lastTime;

        Chat(String id, String name, boolean pinned, long pinTime, String preview, long lastTime) {
            this.id = id;
            this.name = name;
            this.pinned = pinned;
            this.pinTime = pinned ? pinTime : 0;
            this.preview = preview;
            this.lastTime = lastTime;
        }
    }

    void start(Result<String> ready, Result<String> error);

    Subscription chats(Result<List<Chat>> update, Result<String> error);

    Subscription messages(String id, Result<List<String>> update, Result<String> error);

    void open(String companion, Result<String> complete, Result<String> error);

    void send(String id, String text, Runnable complete, Result<String> error);

    void setPinned(String id, boolean pinned, Runnable complete, Result<String> error);
}
