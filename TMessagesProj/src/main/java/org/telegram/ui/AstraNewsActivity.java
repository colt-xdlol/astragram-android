package org.telegram.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.AstraNewsApi;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;

/** Native News reader backed by the same private feed protocol as AstraGram iOS. */
public final class AstraNewsActivity extends BaseFragment {
    private final ArrayList<AstraNewsApi.Item> forYou=new ArrayList<>(),added=new ArrayList<>(),searchResults=new ArrayList<>(),visible=new ArrayList<>();
    private final HashMap<Long,TLRPC.Chat> channels=new HashMap<>();
    private final HashMap<Long,TLRPC.User> users=new HashMap<>();
    private Adapter adapter;
    private TextView status;
    private SharedPreferences preferences;
    private AstraNewsApi.Position older;
    private boolean loading,destroyed,expanded=true,hasMore=true;
    private int tab,generation;
    private String query="";
    private Runnable search;
    private String text(int id){return LocaleController.getString(id);}

    @Override public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(text(R.string.AstraNews));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick(){@Override public void onItemClick(int id){if(id==-1)finishFragment();}});
        LinearLayout root=new LinearLayout(context);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        fragmentView=root;
        LinearLayout tabs=new LinearLayout(context);
        tabs.addView(button(context,R.string.AstraNewsForYou,()->switchTab(0)),LayoutHelper.createLinear(0,48,1));
        tabs.addView(button(context,R.string.AstraNewsAdded,()->switchTab(1)),LayoutHelper.createLinear(0,48,1));
        root.addView(tabs,LayoutHelper.createLinear(-1,48));
        android.widget.EditText field=new android.widget.EditText(context);
        field.setSingleLine(true);field.setTextSize(16);field.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        field.setHint(text(R.string.Search));field.setPadding(AndroidUtilities.dp(16),0,AndroidUtilities.dp(16),0);
        field.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                query=s.toString().trim();if(search!=null)AndroidUtilities.cancelRunOnUIThread(search);
                search=()->{if(!destroyed){if(tab==0&&!query.isEmpty())load(true);else filter();}};
                AndroidUtilities.runOnUIThread(search,400);
            }
            public void afterTextChanged(android.text.Editable e){}
        });
        root.addView(field,LayoutHelper.createLinear(-1,44));
        LinearLayout controls=new LinearLayout(context);
        controls.addView(button(context,R.string.AstraNewsInterests,this::interests),LayoutHelper.createLinear(0,44,1));
        controls.addView(button(context,R.string.AstraNewsReload,()->load(true)),LayoutHelper.createLinear(0,44,1));
        controls.addView(button(context,R.string.AstraNewsDisplayMode,()->{expanded=!expanded;adapter.notifyDataSetChanged();}),LayoutHelper.createLinear(0,44,1));
        root.addView(controls,LayoutHelper.createLinear(-1,44));
        status=new TextView(context);status.setGravity(Gravity.CENTER);status.setTextSize(14);status.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        root.addView(status,LayoutHelper.createLinear(-1,36));
        RecyclerListView list=new RecyclerListView(context);
        list.setLayoutManager(new LinearLayoutManager(context));list.setAdapter(adapter=new Adapter());
        root.addView(list,LayoutHelper.createLinear(-1,0,1));
        root.addView(button(context,R.string.AstraNewsMore,()->load(false)),LayoutHelper.createLinear(-1,48));
        preferences=context.getSharedPreferences("astragram_news_"+UserConfig.getInstance(currentAccount).getClientUserId(),Context.MODE_PRIVATE);
        restore();filter();if(forYou.isEmpty())load(true);
        return root;
    }
    private TextView button(Context c,int title,Runnable action){
        TextView v=new TextView(c);v.setText(text(title));v.setTextSize(14);v.setGravity(Gravity.CENTER);
        v.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));v.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector),2));
        v.setOnClickListener(x->action.run());return v;
    }
    private ArrayList<AstraNewsApi.Item> current(){return tab==0?(query.isEmpty()?forYou:searchResults):added;}
    private void switchTab(int value){if(tab==value)return;tab=value;generation++;loading=false;hasMore=true;filter();if(current().isEmpty())load(true);}
    private void filter(){
        visible.clear();String q=query.toLowerCase(Locale.ROOT);
        for(AstraNewsApi.Item item:current()){
            if(item.interests){if(q.isEmpty())visible.add(item);continue;}
            StringBuilder t=new StringBuilder();
            for(TLRPC.Message m:item.messages){t.append(m.message).append(' ');TLRPC.Chat c=channels.get(channel(m));if(c!=null)t.append(c.title).append(' ');}
            if(q.isEmpty()||t.toString().toLowerCase(Locale.ROOT).contains(q))visible.add(item);
        }
        adapter.notifyDataSetChanged();if(!loading)status.setText(visible.isEmpty()?text(R.string.AstraNewsEmpty):"");
    }
    private long channel(TLRPC.Message m){return m.peer_id==null?0:m.peer_id.channel_id;}
    private void storePeers(ArrayList<TLRPC.Chat> c,ArrayList<TLRPC.User> u){
        getMessagesController().putChats(c,false);getMessagesController().putUsers(u,false);
        for(TLRPC.Chat chat:c)channels.put(chat.id,chat);for(TLRPC.User user:u)users.put(user.id,user);
    }
    private void append(ArrayList<AstraNewsApi.Item> target,ArrayList<AstraNewsApi.Item> items){
        HashSet<String> ids=new HashSet<>();for(AstraNewsApi.Item i:target)if(!i.messages.isEmpty())ids.add(channel(i.messages.get(0))+":"+i.messages.get(0).id);
        for(AstraNewsApi.Item i:items){if(i.interests){if(target.isEmpty())target.add(i);}else if(!i.messages.isEmpty()&&ids.add(channel(i.messages.get(0))+":"+i.messages.get(0).id))target.add(i);}
    }
    private void load(boolean refresh){
        if(loading||(!refresh&&!hasMore))return;
        loading=true;status.setText(text(R.string.Loading));int requestGeneration=++generation,requestTab=tab;
        TLObject request;
        if(tab==0){AstraNewsApi.GetForYou r=new AstraNewsApi.GetForYou();if(!query.isEmpty())r.query=query;request=r;}
        else {AstraNewsApi.GetFeed r=new AstraNewsApi.GetFeed();if(!refresh){r.offsetPosition=older;r.addOffset=1;}request=r;}
        int id=getConnectionsManager().sendRequest(AstraNewsApi.transport(request),(response,error)->AndroidUtilities.runOnUIThread(()->{
            if(destroyed||generation!=requestGeneration||tab!=requestTab)return;loading=false;
            if(error!=null){status.setText(text(R.string.AstraNewsLoadError)+" ("+error.text+")");return;}
            if(response instanceof AstraNewsApi.ForYou){
                AstraNewsApi.ForYou f=(AstraNewsApi.ForYou)response;storePeers(f.chats,f.users);
                ArrayList<AstraNewsApi.Item> target=query.isEmpty()?forYou:searchResults;
                if(refresh&&(target==searchResults||!f.items.isEmpty()))target.clear();append(target,f.items);hasMore=!f.items.isEmpty();if(query.isEmpty())save();
            }else if(response instanceof AstraNewsApi.Page){
                AstraNewsApi.Page p=(AstraNewsApi.Page)response;storePeers(p.chats,p.users);older=p.minPosition;
                if(refresh)added.clear();ArrayList<AstraNewsApi.Item> items=new ArrayList<>();HashMap<String,AstraNewsApi.Item> groups=new HashMap<>();
                for(TLRPC.Message m:p.messages){String key=channel(m)+":"+(m.grouped_id!=0?"a"+m.grouped_id:"m"+m.id);AstraNewsApi.Item item=groups.get(key);if(item==null){groups.put(key,item=new AstraNewsApi.Item());items.add(item);}item.messages.add(m);}
                append(added,items);hasMore=!p.messages.isEmpty();
                if(p.maxPosition!=null){AstraNewsApi.ReadFeed read=new AstraNewsApi.ReadFeed();read.position=p.maxPosition;int mark=getConnectionsManager().sendRequest(AstraNewsApi.transport(read),(r,e)->{});getConnectionsManager().bindRequestToGuid(mark,classGuid);}
            }else{status.setText(text(R.string.AstraNewsLoadError));return;}
            filter();
        }));getConnectionsManager().bindRequestToGuid(id,classGuid);
    }
    private void interests(){
        int id=getConnectionsManager().sendRequest(AstraNewsApi.transport(new AstraNewsApi.GetInterests()),(response,error)->AndroidUtilities.runOnUIThread(()->{
            if(destroyed||getParentActivity()==null)return;
            if(error!=null||!(response instanceof AstraNewsApi.Interests)){status.setText(text(R.string.AstraNewsLoadError));return;}
            AstraNewsApi.Interests result=(AstraNewsApi.Interests)response;HashSet<Integer> selected=new HashSet<>(result.selected);
            LinearLayout content=new LinearLayout(getParentActivity());content.setOrientation(LinearLayout.VERTICAL);
            for(AstraNewsApi.Category category:result.categories){CheckBox box=new CheckBox(getParentActivity());box.setText((category.emoji==null?"":category.emoji+" ")+category.title);box.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));box.setPadding(AndroidUtilities.dp(16),0,AndroidUtilities.dp(16),0);box.setChecked(selected.contains(category.id));box.setOnCheckedChangeListener((b,on)->{if(on)selected.add(category.id);else selected.remove(category.id);});content.addView(box,LayoutHelper.createLinear(-1,48));}
            ScrollView scroll=new ScrollView(getParentActivity());scroll.addView(content);
            showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(text(R.string.AstraNewsInterests)).setView(scroll).setNegativeButton(text(R.string.Cancel),null).setPositiveButton(text(R.string.Save),(dialog,which)->{
                AstraNewsApi.SetInterests save=new AstraNewsApi.SetInterests();save.ids.addAll(selected);
                int task=getConnectionsManager().sendRequest(AstraNewsApi.transport(save),(r,e)->AndroidUtilities.runOnUIThread(()->{if(destroyed)return;if(e!=null)status.setText(text(R.string.AstraNewsLoadError));else{forYou.removeIf(i->i.interests);if(tab==0)load(true);}}));getConnectionsManager().bindRequestToGuid(task,classGuid);
            }).create());
        }));getConnectionsManager().bindRequestToGuid(id,classGuid);
    }
    private void subscription(TLRPC.Message message){
        TLRPC.Chat chat=channels.get(channel(message));if(chat==null)return;boolean on=(chat.flags2&(1<<21))==0;
        AstraNewsApi.EditSubscription r=new AstraNewsApi.EditSubscription();r.channel=MessagesController.getInputChannel(chat);r.enabled=on;
        int id=getConnectionsManager().sendRequest(AstraNewsApi.transport(r),(response,error)->AndroidUtilities.runOnUIThread(()->{
            if(destroyed)return;if(error!=null){status.setText(text(R.string.AstraNewsLoadError)+" ("+error.text+")");return;}
            chat.flags2=on?chat.flags2|(1<<21):chat.flags2&~(1<<21);adapter.notifyDataSetChanged();added.clear();older=null;hasMore=true;if(tab==1)load(true);
        }));getConnectionsManager().bindRequestToGuid(id,classGuid);
    }
    private void open(TLRPC.Message message){Bundle args=new Bundle();args.putLong("chat_id",channel(message));args.putInt("message_id",message.id);presentFragment(new ChatActivity(args));}
    private void restore(){
        String encoded=preferences.getString("feed",null);if(encoded==null||encoded.length()>3000000)return;
        try{SerializedData s=new SerializedData(Base64.decode(encoded,Base64.DEFAULT));try{AstraNewsApi.ForYou f=AstraNewsApi.ForYou.read(s,s.readInt32(true),true);storePeers(f.chats,f.users);append(forYou,f.items);}finally{s.cleanup();}}catch(Exception e){FileLog.e(e);preferences.edit().remove("feed").apply();}
    }
    private void save(){
        try{AstraNewsApi.ForYou f=new AstraNewsApi.ForYou();f.items.addAll(forYou.subList(Math.max(0,forYou.size()-60),forYou.size()));f.chats.addAll(channels.values());f.users.addAll(users.values());SerializedData s=new SerializedData();try{f.serializeToStream(s);byte[] bytes=s.toByteArray();if(bytes.length<2000000)preferences.edit().putString("feed",Base64.encodeToString(bytes,Base64.NO_WRAP)).apply();}finally{s.cleanup();}}catch(Exception e){FileLog.e(e);}
    }
    @Override public void onFragmentDestroy(){destroyed=true;if(search!=null)AndroidUtilities.cancelRunOnUIThread(search);super.onFragmentDestroy();}
    private final class Adapter extends RecyclerListView.SelectionAdapter {
        @Override public boolean isEnabled(RecyclerView.ViewHolder holder){return true;}
        @Override public int getItemCount(){return visible.size();}
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent,int type){LinearLayout row=new LinearLayout(parent.getContext());row.setOrientation(LinearLayout.VERTICAL);row.setPadding(AndroidUtilities.dp(16),AndroidUtilities.dp(12),AndroidUtilities.dp(16),AndroidUtilities.dp(12));row.setLayoutParams(new RecyclerView.LayoutParams(-1,-2));return new RecyclerListView.Holder(row);}
        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder,int position){
            LinearLayout row=(LinearLayout)holder.itemView;row.removeAllViews();AstraNewsApi.Item item=visible.get(position);Context c=row.getContext();
            if(item.interests){row.addView(button(c,R.string.AstraNewsChooseInterests,AstraNewsActivity.this::interests),LayoutHelper.createLinear(-1,60));return;}
            if(item.messages.isEmpty())return;TLRPC.Message first=item.messages.get(0);TLRPC.Chat channel=channels.get(channel(first));
            TextView title=new TextView(c);title.setText(channel==null?"":channel.title);title.setTextSize(16);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));row.addView(title);
            StringBuilder caption=new StringBuilder();for(TLRPC.Message m:item.messages)if(!TextUtils.isEmpty(m.message)){if(caption.length()>0)caption.append('\n');caption.append(m.message);}
            TextView body=new TextView(c);body.setText(caption);body.setTextSize(16);body.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));body.setMaxLines(expanded?100:3);body.setEllipsize(TextUtils.TruncateAt.END);row.addView(body,LayoutHelper.createLinear(-1,-2));
            if(expanded){HorizontalScrollView gallery=new HorizontalScrollView(c);LinearLayout pictures=new LinearLayout(c);
                for(TLRPC.Message m:item.messages){ImageLocation location=null;if(m.media!=null&&m.media.photo!=null){TLRPC.PhotoSize size=FileLoader.getClosestPhotoSizeWithSize(m.media.photo.sizes,640);if(size!=null)location=ImageLocation.getForPhoto(size,m.media.photo);}else if(m.media!=null&&m.media.document!=null){TLRPC.PhotoSize size=FileLoader.getClosestPhotoSizeWithSize(m.media.document.thumbs,640);if(size!=null)location=ImageLocation.getForDocument(size,m.media.document);}
                    if(location!=null){BackupImageView image=new BackupImageView(c);image.setImage(location,"320_240",(Drawable)null,m);image.setOnClickListener(v->open(m));pictures.addView(image,LayoutHelper.createLinear(280,210));}}
                if(pictures.getChildCount()>0){gallery.addView(pictures);row.addView(gallery,LayoutHelper.createLinear(-1,210));}}
            TextView date=new TextView(c);date.setText(LocaleController.formatDateChat(first.date));date.setTextSize(12);date.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));row.addView(date);
            LinearLayout actions=new LinearLayout(c);actions.addView(button(c,R.string.AstraNewsOpen,()->open(first)),LayoutHelper.createLinear(0,44,1));
            actions.addView(button(c,channel!=null&&(channel.flags2&(1<<21))!=0?R.string.AstraNewsRemove:R.string.AstraNewsAdd,()->subscription(first)),LayoutHelper.createLinear(0,44,1));row.addView(actions);
            row.setOnClickListener(v->open(first));
        }
    }
}
