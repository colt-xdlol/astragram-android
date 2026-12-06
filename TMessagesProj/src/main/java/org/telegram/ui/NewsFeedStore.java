package org.telegram.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_feed;
import java.util.ArrayList;

final class NewsFeedStore {
    private static final NewsFeedStore[] instances = new NewsFeedStore[UserConfig.MAX_ACCOUNT_COUNT];
    static synchronized NewsFeedStore getInstance(int account) {
        if (instances[account] == null) instances[account] = new NewsFeedStore(account);
        return instances[account];
    }
    static final class Cache {
        final ArrayList<TLRPC.User> users = new ArrayList<>();
        final ArrayList<TLRPC.Chat> chats = new ArrayList<>();
        final ArrayList<TLRPC.Message> messages = new ArrayList<>();
        TL_feed.FeedPosition offset, readPosition;
    }
    private final int account;
    private NewsFeedStore(int account) { this.account = account; }
    private SharedPreferences preferences() {
        long userId = UserConfig.getInstance(account).getClientUserId();
        return ApplicationLoader.applicationContext.getSharedPreferences("astragram_original_news_" + userId, Context.MODE_PRIVATE);
    }
    private static void position(SerializedData stream, TL_feed.FeedPosition position) {
        stream.writeBool(position != null);
        if (position != null) position.serializeToStream(stream);
    }
    private static TL_feed.FeedPosition position(SerializedData stream) {
        return stream.readBool(true) ? TL_feed.FeedPosition.TLdeserialize(stream, stream.readInt32(true), true) : null;
    }
    void putNewsFeedCache(int page, ArrayList<TLRPC.Message> messages, TL_feed.FeedPosition offset, TL_feed.FeedPosition readPosition) {
        SharedPreferences preferences = preferences();
        ArrayList<TLRPC.Message> snapshot = new ArrayList<>(messages.subList(0, Math.min(300, messages.size())));
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() -> {
            SerializedData stream = new SerializedData();
            try {
                stream.writeInt32(snapshot.size());
                for (TLRPC.Message message : snapshot) message.serializeToStream(stream);
                position(stream, offset);
                position(stream, readPosition);
                preferences.edit()
                    .putString("page_" + page, Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP))
                    .putString("state_" + page, encodeState(offset, readPosition)).apply();
            } catch (Exception error) { FileLog.e(error); }
            finally { stream.cleanup(); }
        });
    }
    void updateNewsFeedState(int page, TL_feed.FeedPosition offset, TL_feed.FeedPosition readPosition) {
        SharedPreferences preferences = preferences();
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() ->
            preferences.edit().putString("state_" + page, encodeState(offset, readPosition)).apply());
    }
    private static String encodeState(TL_feed.FeedPosition offset, TL_feed.FeedPosition readPosition) {
        SerializedData stream = new SerializedData();
        try {
            position(stream, offset);
            position(stream, readPosition);
            return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP);
        } finally { stream.cleanup(); }
    }
    void getNewsFeedCache(int page, Utilities.Callback<Cache> callback) {
        SharedPreferences preferences = preferences();
        long userId = UserConfig.getInstance(account).getClientUserId();
        MessagesStorage storage = MessagesStorage.getInstance(account);
        storage.getStorageQueue().postRunnable(() -> {
            Cache cache = null;
            try {
                String encoded = preferences.getString("page_" + page, null);
                if (encoded != null && encoded.length() < 16 * 1024 * 1024) {
                    cache = new Cache();
                    SerializedData stream = new SerializedData(Base64.decode(encoded, Base64.DEFAULT));
                    try {
                        int count = stream.readInt32(true);
                        if (count < 0 || count > 300) throw new IllegalStateException("Invalid News cache");
                        for (int i = 0; i < count; i++) cache.messages.add(TLRPC.Message.TLdeserialize(stream, stream.readInt32(true), true));
                        cache.offset = position(stream);
                        cache.readPosition = position(stream);
                    } finally { stream.cleanup(); }
                    String encodedState = preferences.getString("state_" + page, null);
                    if (encodedState != null && encodedState.length() < 1024) {
                        SerializedData state = new SerializedData(Base64.decode(encodedState, Base64.DEFAULT));
                        try {
                            cache.offset = position(state);
                            cache.readPosition = position(state);
                        } finally { state.cleanup(); }
                    }
                    ArrayList<Long> users = new ArrayList<>(), chats = new ArrayList<>();
                    for (TLRPC.Message message : cache.messages) MessagesStorage.addUsersAndChatsFromMessage(message, users, chats, null);
                    if (!users.isEmpty()) storage.getUsersInternal(users, cache.users);
                    if (!chats.isEmpty()) storage.getChatsInternal(android.text.TextUtils.join(",", chats), cache.chats);
                }
            } catch (Exception error) { FileLog.e(error); cache = null; }
            Cache result = cache;
            AndroidUtilities.runOnUIThread(() -> callback.run(UserConfig.getInstance(account).getClientUserId() == userId ? result : null));
        });
    }
}
