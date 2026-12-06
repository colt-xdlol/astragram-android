package org.telegram.tgnet.tl;

import org.telegram.tgnet.InputSerializedData;
import org.telegram.tgnet.OutputSerializedData;
import org.telegram.tgnet.TLMethod;
import org.telegram.tgnet.SerializedData;
import android.util.Base64;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import java.util.ArrayList;

/** AstraGram's restored Telegram News protocol. IDs match the shared iOS/server schema. */
public final class AstraNewsApi {
    /** News extension envelope understood by the server's fixed SessionServer protocol. */
    public static TLObject transport(TLObject request) {
        return new TLObject() {
            @Override public void serializeToStream(OutputSerializedData stream) {
                SerializedData payload = new SerializedData();
                try {
                    request.serializeToStream(payload);
                    stream.writeInt32(0x735787a8);
                    stream.writeString("astragram-news-v1:" + Base64.encodeToString(payload.toByteArray(), Base64.NO_WRAP));
                    stream.writeInt32(0x4e455753);
                } finally { payload.cleanup(); }
            }
            @Override public TLObject deserializeResponse(InputSerializedData stream, int constructor, boolean exception) {
                return request.deserializeResponse(stream, constructor, exception);
            }
        };
    }

    /** Bound every feed request, including responses rejected by the legacy transport parser. */
    public static int sendRequest(org.telegram.tgnet.ConnectionsManager manager, TLObject request,
                                  org.telegram.tgnet.RequestDelegate completion) {
        java.util.concurrent.atomic.AtomicBoolean finished = new java.util.concurrent.atomic.AtomicBoolean();
        int[] token = new int[1];
        Runnable[] deadline = new Runnable[1];
        deadline[0] = () -> {
            if (!finished.compareAndSet(false, true)) return;
            manager.cancelRequest(token[0], true);
            TLRPC.TL_error error = new TLRPC.TL_error();
            error.code = -1000;
            error.text = "NEWS_REQUEST_TIMEOUT";
            completion.run(null, error);
        };
        token[0] = manager.sendRequest(request, (response, error) -> {
            if (!finished.compareAndSet(false, true)) return;
            org.telegram.messenger.AndroidUtilities.cancelRunOnUIThread(deadline[0]);
            completion.run(response, error);
        });
        if (!finished.get()) org.telegram.messenger.AndroidUtilities.runOnUIThread(deadline[0], 25000);
        return token[0];
    }

    public static boolean isTransport(TLObject request) {
        return request != null && request.getClass().getEnclosingClass() == AstraNewsApi.class;
    }

    private static int vector(InputSerializedData s, boolean e) {
        if (s.readInt32(e) != 0x1cb5c415) throw new IllegalStateException("Invalid News vector");
        int count = s.readInt32(e);
        if (count < 0 || count > 10000) throw new IllegalStateException("Invalid News vector length");
        return count;
    }
    public static final class Position extends TLObject {
        public int date, id;
        public TLRPC.Peer peer;
        public static Position read(InputSerializedData s, int constructor, boolean e) {
            if (constructor != 0x5059dc73) throw new IllegalStateException("Invalid News position");
            Position p = new Position(); p.date=s.readInt32(e);
            p.peer=TLRPC.Peer.TLdeserialize(s,s.readInt32(e),e); p.id=s.readInt32(e); return p;
        }
        @Override public void serializeToStream(OutputSerializedData s) {
            s.writeInt32(0x5059dc73); s.writeInt32(date); peer.serializeToStream(s); s.writeInt32(id);
        }
    }
    private static void peers(InputSerializedData s, boolean e, ArrayList<TLRPC.Chat> chats, ArrayList<TLRPC.User> users) {
        for(int i=vector(s,e);i>0;i--) chats.add(TLRPC.Chat.TLdeserialize(s,s.readInt32(e),e));
        for(int i=vector(s,e);i>0;i--) users.add(TLRPC.User.TLdeserialize(s,s.readInt32(e),e));
    }
    public static final class Page extends TLObject {
        public Position maxPosition,minPosition,readMaxPosition;
        public boolean notModified;
        public final ArrayList<TLRPC.Message> messages=new ArrayList<>();
        public final ArrayList<TLRPC.Chat> chats=new ArrayList<>();
        public final ArrayList<TLRPC.User> users=new ArrayList<>();
        static Page read(InputSerializedData s,int c,boolean e) {
            Page p=new Page(); if(c==0xdb1a3503){p.notModified=true;return p;}
            if(c!=0xdcf754b9) throw new IllegalStateException("Invalid News page");
            int f=s.readInt32(e);
            if((f&1)!=0)p.maxPosition=Position.read(s,s.readInt32(e),e);
            if((f&2)!=0)p.minPosition=Position.read(s,s.readInt32(e),e);
            if((f&4)!=0)p.readMaxPosition=Position.read(s,s.readInt32(e),e);
            for(int i=vector(s,e);i>0;i--)p.messages.add(TLRPC.Message.TLdeserialize(s,s.readInt32(e),e));
            peers(s,e,p.chats,p.users);return p;
        }
    }
    public static final class Item {
        public boolean interests;
        public final ArrayList<TLRPC.Message> messages=new ArrayList<>();
    }
    public static final class ForYou extends TLObject {
        public final ArrayList<Item> items=new ArrayList<>();
        public final ArrayList<TLRPC.Chat> chats=new ArrayList<>();
        public final ArrayList<TLRPC.User> users=new ArrayList<>();
        public static ForYou read(InputSerializedData s,int c,boolean e) {
            if(c!=0x52577805)throw new IllegalStateException("Invalid For You response");
            ForYou f=new ForYou();s.readInt32(e);
            for(int i=vector(s,e);i>0;i--){
                Item item=new Item();int type=s.readInt32(e);
                if(type==0x6be7187b)item.interests=true;
                else if(type==0x7e73b3a5)item.messages.add(TLRPC.Message.TLdeserialize(s,s.readInt32(e),e));
                else if(type==0x652f4c71)for(int j=vector(s,e);j>0;j--)item.messages.add(TLRPC.Message.TLdeserialize(s,s.readInt32(e),e));
                else throw new IllegalStateException("Invalid News item");
                f.items.add(item);
            }
            peers(s,e,f.chats,f.users);return f;
        }
        @Override public void serializeToStream(OutputSerializedData s) {
            s.writeInt32(0x52577805);s.writeInt32(0);s.writeInt32(0x1cb5c415);s.writeInt32(items.size());
            for(Item item:items) {
                if(item.interests)s.writeInt32(0x6be7187b);
                else if(item.messages.size()==1){s.writeInt32(0x7e73b3a5);item.messages.get(0).serializeToStream(s);}
                else {s.writeInt32(0x652f4c71);s.writeInt32(0x1cb5c415);s.writeInt32(item.messages.size());for(TLRPC.Message m:item.messages)m.serializeToStream(s);}
            }
            s.writeInt32(0x1cb5c415);s.writeInt32(chats.size());for(TLRPC.Chat c:chats)c.serializeToStream(s);
            s.writeInt32(0x1cb5c415);s.writeInt32(users.size());for(TLRPC.User u:users)u.serializeToStream(s);
        }
    }
    public static final class Category {
        public int id; public String title,emoji; public long emojiDocumentId;
    }
    public static final class Interests extends TLObject {
        public boolean notModified;
        public final ArrayList<Category> categories=new ArrayList<>();
        public final ArrayList<Integer> selected=new ArrayList<>();
        static Interests read(InputSerializedData s,int c,boolean e){
            Interests result=new Interests();if(c==0x79cf2195){result.notModified=true;return result;}
            if(c!=0xecb62fa0)throw new IllegalStateException("Invalid News interests");
            for(int i=vector(s,e);i>0;i--){
                if(s.readInt32(e)!=0x6c4666e3)throw new IllegalStateException("Invalid News category");
                int f=s.readInt32(e);Category cat=new Category();cat.id=s.readInt32(e);cat.title=s.readString(e);
                if((f&1)!=0)cat.emoji=s.readString(e);if((f&2)!=0)cat.emojiDocumentId=s.readInt64(e);
                result.categories.add(cat);
            }
            for(int i=vector(s,e);i>0;i--)result.selected.add(s.readInt32(e));return result;
        }
    }
    public static final class GetFeed extends TLMethod<Page> {
        public int filterId,addOffset,limit=40; public long hash; public Position offsetPosition;
        @Override public void serializeToStream(OutputSerializedData s){
            s.writeInt32(0x7e76d7d3);s.writeInt32(offsetPosition==null?0:1);s.writeInt32(filterId);
            if(offsetPosition!=null)offsetPosition.serializeToStream(s);s.writeInt32(addOffset);s.writeInt32(limit);s.writeInt64(hash);
        }
        @Override public Page deserializeResponseT(InputSerializedData s,int c,boolean e){return Page.read(s,c,e);}
    }
    public static final class GetForYou extends TLMethod<ForYou> {
        public int limit=30; public String query;
        @Override public void serializeToStream(OutputSerializedData s){
            s.writeInt32(0x33b8e5eb);s.writeInt32(query==null?0:1);if(query!=null)s.writeString(query);s.writeInt32(limit);
        }
        @Override public ForYou deserializeResponseT(InputSerializedData s,int c,boolean e){return ForYou.read(s,c,e);}
    }
    public static final class GetInterests extends TLMethod<Interests> {
        @Override public void serializeToStream(OutputSerializedData s){s.writeInt32(0xba7a1dba);s.writeInt64(0);}
        @Override public Interests deserializeResponseT(InputSerializedData s,int c,boolean e){return Interests.read(s,c,e);}
    }
    public static final class SetInterests extends TLMethod<TLRPC.Bool> {
        public final ArrayList<Integer> ids=new ArrayList<>();
        @Override public void serializeToStream(OutputSerializedData s){
            s.writeInt32(0x9f2958dc);s.writeInt32(0x1cb5c415);s.writeInt32(ids.size());for(int id:ids)s.writeInt32(id);
        }
        @Override public TLRPC.Bool deserializeResponseT(InputSerializedData s,int c,boolean e){return TLRPC.Bool.TLdeserialize(s,c,e);}
    }
    public static final class EditSubscription extends TLMethod<TLRPC.Updates> {
        public TLRPC.InputChannel channel;public boolean enabled;
        @Override public void serializeToStream(OutputSerializedData s){s.writeInt32(0xd704f985);channel.serializeToStream(s);s.writeBool(enabled);}
        @Override public TLRPC.Updates deserializeResponseT(InputSerializedData s,int c,boolean e){return TLRPC.Updates.TLdeserialize(s,c,e);}
    }
    public static final class ReadFeed extends TLMethod<TLRPC.Updates> {
        public Position position;
        @Override public void serializeToStream(OutputSerializedData s){s.writeInt32(0xb436c1ff);s.writeInt32(0);position.serializeToStream(s);}
        @Override public TLRPC.Updates deserializeResponseT(InputSerializedData s,int c,boolean e){return TLRPC.Updates.TLdeserialize(s,c,e);}
    }
    public static final class ReadUpdate extends TLRPC.Update {
        public int filterId,unreadCount,unreadMutedCount;public Position position;
        @Override public void readParams(InputSerializedData s,boolean e){
            int f=s.readInt32(e);filterId=s.readInt32(e);position=Position.read(s,s.readInt32(e),e);
            if((f&1)!=0){unreadCount=s.readInt32(e);unreadMutedCount=s.readInt32(e);}
        }
    }
}
