package dev.spider.hypermorph;

import android.app.Dialog;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.function.BiConsumer;
import static dev.spider.hypermorph.CentreProfile.*;

/** Appearance controls are hosted exclusively by the app. */
final class CentreEditor {
    private final Dialog dialog;
    private final Context context;
    private final ScrollView scroll;
    private final LinearLayout root;
    private CentreProfile draft;
    private final String[] slots;
    private int confirm=-1;
    private boolean save;
    private int tab;
    private static final int INK=0xfff7f9ff,MUTED=0xffb4b9c4,PANEL=0xff17181d,WELL=0xff25272e,ACCENT=0xff9fc7ff;
    static void open(View anchor,CentreProfile start,String[] looks,BiConsumer<CentreProfile,String[]> done){
        new CentreEditor(anchor,start,looks,done);
    }
    private CentreEditor(View anchor,CentreProfile p,String[] looks,BiConsumer<CentreProfile,String[]> done){
        context=anchor.getContext();draft=p;slots=looks.clone();
        dialog=new Dialog(context,android.R.style.Theme_Material_Dialog_NoActionBar);
        Window w=dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(0));
        w.setDimAmount(.42f);
        w.setTitle("Control Centre Studio");
        dialog.setCanceledOnTouchOutside(true);
        root=new LinearLayout(context);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(bg(PANEL,34));
        root.setPadding(dp(20),dp(14),dp(20),dp(16));
        LinearLayout header=row();
        TextView heading=title("Control Centre",23,INK);heading.setLetterSpacing(-.03f);
        header.addView(heading,weight(50));
        header.addView(button("Reset",false,()->{draft=CentreProfile.read(DEFAULT);changed();}),dp(76),dp(36));
        root.addView(header);
        scroll=new ScrollView(context);scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout actions=row();actions.setPadding(0,dp(12),0,0);
        actions.addView(button("Cancel",false,dialog::dismiss),weight(48));
        actions.addView(new Space(context),dp(10),1);
        actions.addView(button("Apply",true,()->{save=true;dialog.dismiss();}),weight(48));
        root.addView(actions);
        dialog.setContentView(root);
        render();
        BroadcastReceiver close=new BroadcastReceiver(){
            public void onReceive(Context c,Intent i){dialog.dismiss();}
        };
        dialog.setOnDismissListener(d->{
            try{context.unregisterReceiver(close);}catch(IllegalArgumentException ignored){}
            done.accept(save?draft:null,slots);
        });
        dialog.show();
        int available=anchor.getRootView().getWidth(),height=anchor.getRootView().getHeight();
        int width=Math.min(dp(410),available-dp(32));
        w.setLayout(width,Math.min(dp(666),height-dp(76)));
        IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
        f.addAction(Intent.ACTION_CONFIGURATION_CHANGED);
        context.registerReceiver(close,f,Context.RECEIVER_NOT_EXPORTED);
    }
    int dp(float x){return Math.round(x*context.getResources().getDisplayMetrics().density);}
    GradientDrawable bg(int c,float radius){
        GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(radius));return d;
    }
    LinearLayout row(){LinearLayout l=new LinearLayout(context);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    LinearLayout.LayoutParams weight(int height){return new LinearLayout.LayoutParams(0,dp(height),1);}
    TextView title(String name,int size,int colour){
        TextView t=new TextView(context);t.setText(name);t.setTextSize(size);t.setTextColor(colour);
        t.setGravity(Gravity.CENTER_VERTICAL);t.setTypeface(Typeface.create("sans-serif-medium",0));return t;
    }
    TextView button(String name,boolean selected,Runnable task){
        TextView t=title(name,14,selected?0xff12213a:INK);
        t.setGravity(Gravity.CENTER);t.setClickable(true);t.setFocusable(true);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),bg(selected?ACCENT:WELL,34),null));
        t.setOnClickListener(v->{v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);task.run();});
        return t;
    }
    void changed(){render();}
    void group(LinearLayout parent,String text){
        TextView t=title(text,14,MUTED);t.setPadding(dp(3),dp(14),0,dp(8));parent.addView(t);
    }
    void options(LinearLayout parent,int field,String...labels){
        LinearLayout group=row();group.setPadding(dp(3),dp(3),dp(3),dp(3));
        group.setBackground(bg(WELL,26));parent.addView(group);
        for(int i=0;i<labels.length;i++){
            final int at=i;
            group.addView(button(labels[i],(field<0?tab:draft.get(field))==i,()->{
                if(field<0){tab=at;confirm=-1;scroll.scrollTo(0,0);render();}
                else{draft=draft.change(field,at);changed();}
            }),weight(38));
        }
    }
    void slider(LinearLayout parent,String text,int key,int min,int max){
        LinearLayout row=row();row.setPadding(dp(4),dp(7),0,0);
        row.addView(title(text,15,INK),weight(29));
        TextView value=title(draft.get(key)+"%",14,ACCENT);row.addView(value);
        parent.addView(row);
        SeekBar s=new SeekBar(context);s.setMin(min);s.setMax(max);s.setProgress(draft.get(key));
        s.setProgressTintList(ColorStateList.valueOf(ACCENT));s.setThumbTintList(ColorStateList.valueOf(INK));
        s.setContentDescription(text);s.setPadding(dp(11),0,dp(11),0);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int n,boolean user){
                if(user){draft=draft.change(key,n);value.setText(n+"%");}
            }
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
        });
        parent.addView(s,-1,dp(36));
    }
    void render(){
        int y=scroll.getScrollY();
        scroll.removeAllViews();
        LinearLayout content=new LinearLayout(context);content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0,dp(10),0,dp(14));scroll.addView(content);
        options(content,ON,"Original","Studio");
        if(!draft.enabled()){
            group(content,"Original HyperOS controls and animation. Your Studio settings are kept.");
            return;
        }
        content.addView(new Space(context),1,dp(10));
        options(content,-1,"Finish","Layout","Looks");
        if(tab==0){
            group(content,"Glass tint   ·   "+FINISH[draft.get(TONE)]);
            LinearLayout palette=row();
            for(int i=0;i<TINT.length;i++){
                final int at=i;
                TextView dot=button(i==draft.get(TONE)?"✓":"",true,()->{draft=draft.change(TONE,at);changed();});
                dot.setTextSize(21);dot.setContentDescription(FINISH[i]);
                GradientDrawable colour=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{TINT[i],CentreSurface.mix(BASE[i],TINT[i],.52f)});
                colour.setCornerRadius(dp(21));colour.setStroke(dp(1),i==draft.get(TONE)?Color.WHITE:0x23ffffff);
                dot.setBackground(colour);
                LinearLayout.LayoutParams lp=weight(44);lp.setMargins(dp(3),0,dp(3),0);
                palette.addView(dot,lp);
            }
            content.addView(palette);
            slider(content,"Glass opacity",OPACITY,10,95);
            if(!draft.color())slider(content,"Corner radius",RADIUS,12,50);
            slider(content,"Tile spacing",GAP,2,12);
            group(content,"Media player");
            options(content,ART,"Match panel","Album colours");
        }else if(tab==1){
            if(draft.color()){
                slider(content,"Portrait size",PORTRAIT_SCALE,80,100);
                slider(content,"Landscape size",SCALE,80,100);
            }
            group(content,"Quick settings");
            content.addView(button("ColorOS   ·   Glass circles and labels",draft.color(),()->{
                draft=read(COLOR);changed();
            }),-1,dp(43));
            content.addView(new Space(context),1,dp(7));
            options(content,GRID,"Custom","Compact","Wide");
            group(content,"Brightness and volume");
            options(content,BARS,"Vertical","Horizontal");
            group(content,"Use Xiaomi’s Edit button at the bottom of Control Centre to add or remove tiles.");
            group(content,"Use the pencil to resize controls for each orientation. Tap + to search. Turn off Xiaomi’s Show icon labels to use the editor.");
        }else{
            group(content,"Saved looks");
            for(int i=0;i<SLOTS;i++){
                final int index=i;
                boolean used=slots[i]!=null;
                CentreProfile p=used?read(slots[i]):draft;
                LinearLayout line=row();line.setPadding(dp(11),dp(10),dp(8),dp(10));
                line.setBackground(bg(WELL,22));
                View sample=new View(context);
                GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    used?new int[]{p.accent(),p.base()}:new int[]{0xff343740,0xff343740});
                d.setCornerRadius(dp(p.get(RADIUS)*.39f));sample.setBackground(d);
                line.addView(sample,dp(39),dp(39));
                String detail=used?new String[]{"Custom","Compact","Wide","ColorOS"}[p.get(GRID)]+"  ·  "+(p.get(BARS)==0?"Vertical":"Horizontal"):"Empty";
                TextView label=title("  "+(used?FINISH[p.get(TONE)]:"Look "+(i+1))+"\n  "+detail,13,INK);
                line.addView(label,weight(48));
                if(used){
                    line.addView(button("Use",false,()->{draft=read(slots[index]);confirm=-1;changed();}),dp(46),dp(39));
                }
                line.addView(button(confirm==i?"Confirm":used?"Replace":"Save",true,()->{
                    if(used && confirm!=index){confirm=index;render();return;}
                    slots[index]=draft.toString();confirm=-1;render();
                }),dp(74),dp(39));
                content.addView(line);content.addView(new Space(context),1,dp(8));
            }
            group(content,"Save the finish, control sizes, hidden controls and slider direction together. Apply keeps your edits. Cancel discards them.");
            group(content,"Each look remembers your custom order. Xiaomi manages which shortcuts are available.");
        }
        scroll.post(()->scroll.scrollTo(0,y));
    }
}
