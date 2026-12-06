package org.telegram.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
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
    void putPeers(ArrayList<TLRPC.User> users, ArrayList<TLRPC.Chat> chats) {
        SerializedData stream = new SerializedData();
        try {
            stream.writeInt32(users.size());
            for (TLRPC.User user : users) user.serializeToStream(stream);
            stream.writeInt32(chats.size());
            for (TLRPC.Chat chat : chats) chat.serializeToStream(stream);
            preferences().edit().putString("peers", Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)).apply();
        } finally { stream.cleanup(); }
    }
    private static void position(SerializedData stream, TL_feed.FeedPosition position) {
        stream.writeBool(position != null);
        if (position != null) position.serializeToStream(stream);
    }
    private static TL_feed.FeedPosition position(SerializedData stream) {
        return stream.readBool(true) ? TL_feed.FeedPosition.TLdeserialize(stream, stream.readInt32(true), true) : null;
    }
    void putNewsFeedCache(int page, ArrayList<TLRPC.Message> messages, TL_feed.FeedPosition offset, TL_feed.FeedPosition readPosition) {
        SerializedData stream = new SerializedData();
        try {
            int count = Math.min(300, messages.size());
            stream.writeInt32(count);
            for (int i = 0; i < count; i++) messages.get(i).serializeToStream(stream);
            position(stream, offset);
            position(stream, readPosition);
            preferences().edit().putString("page_" + page, Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)).apply();
        } finally { stream.cleanup(); }
    }
    void updateNewsFeedState(int page, TL_feed.FeedPosition offset, TL_feed.FeedPosition readPosition) {
        getNewsFeedCache(page, cache -> { if (cache != null) putNewsFeedCache(page, cache.messages, offset, readPosition); });
    }
    void getNewsFeedCache(int page, Utilities.Callback<Cache> callback) {
        Utilities.globalQueue.postRunnable(() -> {
            Cache cache = null;
            try {
                String encoded = preferences().getString("page_" + page, null);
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
                    String peers = preferences().getString("peers", null);
                    if (peers != null && peers.length() < 16 * 1024 * 1024) {
                        SerializedData data = new SerializedData(Base64.decode(peers, Base64.DEFAULT));
                        try {
                            int users = data.readInt32(true);
                            if (users < 0 || users > 10000) throw new IllegalStateException("Invalid News users");
                            for (int i = 0; i < users; i++) cache.users.add(TLRPC.User.TLdeserialize(data, data.readInt32(true), true));
                            int chats = data.readInt32(true);
                            if (chats < 0 || chats > 10000) throw new IllegalStateException("Invalid News chats");
                            for (int i = 0; i < chats; i++) cache.chats.add(TLRPC.Chat.TLdeserialize(data, data.readInt32(true), true));
                        } finally { data.cleanup(); }
                    }
                }
            } catch (Exception error) { FileLog.e(error); cache = null; }
            Cache result = cache;
            AndroidUtilities.runOnUIThread(() -> callback.run(result));
        });
    }
}
