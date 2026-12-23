package dev.spider.hypermorph;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;
import static de.robv.android.xposed.XposedHelpers.*;

/** Transparent gesture layer above Xiaomi's live grid. Only exists while editing. */
final class QuickEdit extends FrameLayout {
    private final ViewGroup rv;
    private final boolean portrait;
    private final View header;
    private final Dialog dialog;
    private final Consumer<CentreProfile> preview;
    private final float density;
    private final int slop,top;
    private final int[] pos=new int[2];
    private Board board=Board.EMPTY;
    private LinearLayout picker;
    private final TextView add,undo,swapMode,moveMode;
    private final ArrayDeque<CentreProfile> history=new ArrayDeque<>();
    private boolean swap=true;
    private String armed;
    private void remember(CentreProfile old){
        if(old==null || old.toString().equals(draft.toString()))return;
        history.push(old);
        if(history.size()>24)history.removeLast();
        undo.setEnabled(true);undo.setAlpha(1);
    }
    private final IdentityHashMap<View,Point> origins=new IdentityHashMap<>();
    private void rememberPositions(){
        origins.clear();
        if(!android.animation.ValueAnimator.areAnimatorsEnabled())return;
        for(View v:ids.keySet())origins.put(v,new Point(v.getLeft(),v.getTop()));
    }
    private void animateChanges(){
        if(origins.isEmpty() || rv.isLayoutRequested())return;
        for(View v:ids.keySet()){
            Point p=origins.get(v);
            if(p==null || v.getBottom()<0 || v.getTop()>rv.getHeight())continue;
            int dx=p.x-v.getLeft(),dy=p.y-v.getTop();
            if((dx==0 && dy==0) || Math.abs(dy)>rv.getHeight() || v.getAnimation()!=null)continue;
            android.view.animation.TranslateAnimation move=new android.view.animation.TranslateAnimation(dx,0,dy,0);
            move.setDuration(185);
            move.setInterpolator(new android.view.animation.DecelerateInterpolator(1.65f));
            v.startAnimation(move);
        }
        origins.clear();
    }
    private void undo(){
        if(history.isEmpty())return;
        rememberPositions();draft=history.pop();
        arm(null);waiting=true;
        preview.accept(draft);rv.requestLayout();
        undo.setEnabled(!history.isEmpty());undo.setAlpha(history.isEmpty()?.35f:1);
        performHapticFeedback(HapticFeedbackConstants.CONFIRM);
    }
    private void arm(String id){
        armed=id;
        hint.setText(id!=null?"Tap another · Options":swap?"Tap two or drag":"Drag to reorder");
        hint.setClickable(id!=null);
        hint.setTextColor(id==null?0xeaffffff:0xffbcddff);
        invalidate();
    }
    private void modes(boolean useSwap){
        swap=useSwap;arm(null);
        modeStyle(swapMode,swap);modeStyle(moveMode,!swap);
    }
    private void modeStyle(TextView button,boolean picked){
        GradientDrawable bg=new GradientDrawable();
        bg.setCornerRadius(dp(21));bg.setColor(picked?0x50ffffff:0x00ffffff);
        button.setBackground(bg);button.setSelected(picked);
        button.setTextColor(picked?Color.WHITE:0xafffffff);
    }
    private boolean waiting;
    private final IdentityHashMap<View,String> ids=new IdentityHashMap<>();
    private final Paint line=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box=new RectF();
    private final TextView hint,reset;
    private final int footerId;
    private View footer,manage;
    private final CentreProfile start;
    private boolean pendingManage;
    private void resetLayout(){
        CentreProfile old=draft;
        rememberPositions();draft=draft.layout(Board.EMPTY,portrait);remember(old);arm(null);
        waiting=true;preview.accept(draft);rv.requestLayout();
        sync();performHapticFeedback(HapticFeedbackConstants.CONFIRM);
    }
    private final BroadcastReceiver close=new BroadcastReceiver(){
        public void onReceive(Context c,Intent i){dialog.dismiss();}
    };
    private CentreProfile draft,before;
    private boolean save,moving,resizing,scrolling;
    private float downX,downY,x,y;
    private int startWidth,startHeight;
    private String source,target;
    private Bitmap ghost;
    private int edge;
    private final Runnable auto=new Runnable(){
        public void run(){
            if(edge==0 || !moving || resizing || !isAttachedToWindow())return;
            try{
                if(rv.canScrollVertically(Integer.signum(edge))){
                    rv.scrollBy(0,edge);
                    sync();locate();
                    postOnAnimation(this);
                }
            }catch(Throwable t){dialog.dismiss();}
        }
    };
    private final ViewTreeObserver.OnPreDrawListener refresh=()->{sync();return true;};
    private int dp(float n){return Math.round(n*density);}
    private TextView text(String title,int size){
        TextView t=new TextView(getContext());
        t.setText(title);t.setTextColor(Color.WHITE);t.setTextSize(size);
        t.setGravity(Gravity.CENTER);t.setSingleLine(true);
        t.setTypeface(Typeface.create("sans-serif-medium",0));
        t.setShadowLayer(dp(3),0,1,0x70000000);return t;
    }
    private void action(LinearLayout row,String title,boolean primary,Runnable task){
        TextView t=text(title,15);
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(primary?0xfff6f8ff:0x33ffffff);
        bg.setStroke(1,0x38ffffff);bg.setCornerRadius(dp(24));
        t.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x319aa8bf),bg,null));
        if(primary){t.setTextColor(0xff172337);t.setShadowLayer(0,0,0,0);}
        t.setOnClickListener(v->task.run());
        row.addView(t,dp(76),dp(42));
    }
    static void open(View anchor,ViewGroup rv,CentreProfile start,Consumer<CentreProfile> preview,Consumer<CentreProfile> done){
        new QuickEdit(anchor,rv,start,preview,done);
    }
    private QuickEdit(View anchor,ViewGroup grid,CentreProfile start,Consumer<CentreProfile> preview,Consumer<CentreProfile> done){
        super(anchor.getContext());
        Context c=getContext();
        this.start=start;
        rv=grid;portrait=BoardLayout.portrait(rv);
        footerId=rv.getResources().getIdentifier("qs_customize_button","id",rv.getResources().getResourcePackageName(rv.getId()));
        header=(View)anchor.getParent();draft=start;this.preview=preview;
        density=c.getResources().getDisplayMetrics().density;
        slop=Math.max(dp(10),ViewConfiguration.get(c).getScaledTouchSlop());
        top=Math.max(dp(110),header.getHeight());
        dialog=new Dialog(c,android.R.style.Theme_Material_NoActionBar);
        Window window=dialog.getWindow();
        WindowManager.LayoutParams lp=window.getAttributes();
        lp.token=anchor.getWindowToken();lp.type=WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
        lp.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        window.setAttributes(lp);window.setDecorFitsSystemWindows(false);
        window.setBackgroundDrawable(new ColorDrawable(0));
        window.setDimAmount(0);window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setStatusBarColor(0);window.setNavigationBarColor(0);
        window.setTitle("Edit controls");
        rv.getLocationOnScreen(pos);
        int left=pos[0],width=rv.getWidth();
        LinearLayout bar=new LinearLayout(c);bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(6),0,dp(6),0);
        action(bar,"Cancel",false,dialog::dismiss);
        LinearLayout modes=new LinearLayout(c);
        GradientDrawable well=new GradientDrawable();well.setColor(0x1affffff);well.setCornerRadius(dp(24));
        modes.setBackground(well);modes.setPadding(dp(3),dp(3),dp(3),dp(3));
        swapMode=text("Swap",14);moveMode=text("Move",14);
        swapMode.setOnClickListener(v->modes(true));moveMode.setOnClickListener(v->modes(false));
        modes.addView(swapMode,new LinearLayout.LayoutParams(0,-1,1));
        modes.addView(moveMode,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout.LayoutParams middle=new LinearLayout.LayoutParams(0,dp(42),1);
        middle.setMargins(dp(10),0,dp(10),0);bar.addView(modes,middle);
        action(bar,"Done",true,()->{save=true;dialog.dismiss();});
        LayoutParams params=new LayoutParams(width,dp(52));params.leftMargin=left;params.topMargin=top-dp(92);
        addView(bar,params);
        LinearLayout tools=new LinearLayout(c);tools.setGravity(Gravity.CENTER_VERTICAL);
        add=text("+",23);
        add.setContentDescription("Browse controls");
        add.setOnClickListener(v->choose(null));
        tools.addView(add,dp(39),-1);
        undo=text("Undo",13);undo.setOnClickListener(v->undo());
        undo.setEnabled(false);undo.setAlpha(.35f);
        tools.addView(undo,dp(50),-1);
        hint=text("",12);
        hint.setOnClickListener(v->{if(armed!=null)choose(armed);});
        modes(true);
        tools.addView(hint,new LinearLayout.LayoutParams(0,-1,1));
        reset=text("Reset",13);
        reset.setOnClickListener(v->resetLayout());
        reset.setContentDescription("Reset shortcut order and sizes");
        tools.addView(reset,dp(64),-1);
        params=new LayoutParams(width,dp(39));params.leftMargin=left;params.topMargin=top-dp(41);
        addView(tools,params);
        line.setStrokeCap(Paint.Cap.ROUND);
        dialog.setContentView(this);
        float oldAlpha=header.getAlpha();
        dialog.setOnDismissListener(d->{
            removeCallbacks(auto);edge=0;
            if(rv.getViewTreeObserver().isAlive())rv.getViewTreeObserver().removeOnPreDrawListener(refresh);
            try{c.unregisterReceiver(close);}catch(Throwable ignored){}
            header.setAlpha(oldAlpha);
            done.accept(save?draft:null);
            if(manage!=null && manage.isAttachedToWindow() && !c.getSystemService(KeyguardManager.class).isKeyguardLocked()){
                manage.performClick();
            }else try{callMethod(rv,"scrollToPosition",0);}catch(Throwable ignored){}
        });
        dialog.setOnKeyListener((d,key,e)->{
            if(key==KeyEvent.KEYCODE_BACK && (picker!=null || armed!=null)){
                if(e.getAction()==KeyEvent.ACTION_UP){
                    if(picker!=null)closePicker();else arm(null);
                }
                return true;
            }
            return false;
        });
        dialog.show();window.setLayout(-1,-1);
        header.setAlpha(0);
        rv.getViewTreeObserver().addOnPreDrawListener(refresh);
        IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
        filter.addAction(Intent.ACTION_CONFIGURATION_CHANGED);
        try{c.registerReceiver(close,filter,Context.RECEIVER_NOT_EXPORTED);}catch(Throwable t){dialog.dismiss();}
        postDelayed(()->{
            if(isAttachedToWindow() && board.slots.isEmpty()){
                Toast.makeText(c,"Panel layout unavailable. No changes saved.",Toast.LENGTH_SHORT).show();
                dialog.dismiss();
            }
        },1400);
    }
    private void closePicker(){
        if(picker!=null){
            if(picker.findFocus() instanceof EditText input){
                input.clearFocus();
                getContext().getSystemService(android.view.inputmethod.InputMethodManager.class)
                    .hideSoftInputFromWindow(input.getWindowToken(),0);
            }
            removeView(picker);picker=null;
        }
    }
    private void applyBoard(Board next){
        CentreProfile result=draft.layout(next,portrait);
        if(result==draft){Toast.makeText(getContext(),"This layout is too large to save.",Toast.LENGTH_SHORT).show();return;}
        CentreProfile old=draft;
        if(!resizing)rememberPositions();
        draft=result;board=next;
        if(!resizing)remember(old);
        preview.accept(draft);rv.requestLayout();
    }
    private TextView option(String label,int color){
        TextView row=text(label,15);row.setTextColor(color);
        row.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);row.setPadding(dp(16),0,dp(12),0);
        row.setEllipsize(android.text.TextUtils.TruncateAt.END);
        GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(dp(17));bg.setColor(0x1cffffff);
        row.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x44aaccff),bg,null));
        return row;
    }
    private void sizeOptions(String id,boolean width){
        Board.Slot slot=board.get(id);
        LinearLayout row=new LinearLayout(getContext());row.setGravity(Gravity.CENTER_VERTICAL);
        TextView axis=text(width?"Columns":"Rows",14);
        row.addView(axis,dp(88),-1);
        for(int n=1;n<=4;n++){
            int value=n;
            boolean picked=(width?slot.w:slot.h)==n;
            TextView button=text(Integer.toString(n),15);
            button.setContentDescription(n+(width?" columns":" rows"));
            button.setSelected(picked);
            GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(dp(20));
            bg.setColor(picked?0xffb8d5ff:0x20ffffff);
            button.setBackground(bg);
            if(picked){button.setTextColor(0xff12233e);button.setShadowLayer(0,0,0,0);}
            button.setOnClickListener(v->{
                applyBoard(board.size(id,width?value:slot.w,width?slot.h:value));
                choose(id);
            });
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,dp(40),1);
            params.setMargins(dp(2),0,dp(2),0);row.addView(button,params);
        }
        picker.addView(row,-1,dp(49));
    }
    private void finishRow(Board.Slot s,int axis,String label,String... names){
        LinearLayout row=new LinearLayout(getContext());row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(text(label,13),dp(61),-1);
        int value=axis==0?s.glass:axis==1?s.tint:s.shape;
        for(int i=0;i<names.length;i++){
            int index=i;
            boolean picked=i==value;
            TextView chip=text(names[i],12);
            chip.setContentDescription(label+" "+(axis==1 && i>0?CentreProfile.FINISH[i-1]:names[i]));
            chip.setSelected(picked);
            modeStyle(chip,picked);
            if(axis==1 && i>0){
                GradientDrawable dot=new GradientDrawable();
                dot.setShape(GradientDrawable.OVAL);dot.setColor(CentreProfile.TINT[i-1]);
                dot.setStroke(dp(2),picked?Color.WHITE:0x33ffffff);
                chip.setBackground(dot);chip.setText(picked?"✓":"");chip.setTextColor(0xff12233e);
            }
            chip.setOnClickListener(v->{
                applyBoard(board.style(s.id,axis==0?index:s.glass,axis==1?index:s.tint,axis==2?index:s.shape));
                choose(s.id);
            });
            LinearLayout.LayoutParams param=new LinearLayout.LayoutParams(0,dp(37),1);
            param.setMargins(dp(1),0,dp(1),0);row.addView(chip,param);
        }
        picker.addView(row,-1,dp(44));
    }
    private View miniature(View original){
        return new View(getContext()){
            @Override protected void onDraw(Canvas canvas){
                if(original==null || original.getWidth()==0 || original.getHeight()==0)return;
                int saved=canvas.save();
                try{
                    float factor=Math.min((getWidth()-dp(4))/(float)original.getWidth(),getHeight()/(float)original.getHeight());
                    canvas.translate((getWidth()-original.getWidth()*factor)/2,(getHeight()-original.getHeight()*factor)/2);
                    canvas.scale(factor,factor);
                    original.draw(canvas);
                }catch(RuntimeException ignored){}finally{canvas.restoreToCount(saved);}
            }
        };
    }
    private static String searchKey(String label){
        StringBuilder key=new StringBuilder();
        label.toLowerCase(Locale.ROOT).codePoints().filter(Character::isLetterOrDigit).forEach(key::appendCodePoint);
        return key.toString();
    }
    private void choose(String id){
        BoardLayout host=BoardLayout.of(rv);
        if(host==null || (id!=null && board.get(id)==null))return;
        arm(null);
        closePicker();
        picker=new LinearLayout(getContext());picker.setOrientation(LinearLayout.VERTICAL);
        picker.setClickable(true);picker.setPadding(dp(12),dp(12),dp(12),dp(12));
        GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(dp(30));bg.setColor(0xfc202128);
        bg.setStroke(1,0x40ffffff);picker.setBackground(bg);
        LinearLayout bar=new LinearLayout(getContext());bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=text(id==null?"Controls":host.titles.get(id),17);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        bar.addView(title,new LinearLayout.LayoutParams(0,-1,1));
        action(bar,"Back",false,this::closePicker);picker.addView(bar,-1,dp(51));
        if(id!=null){
            sizeOptions(id,true);sizeOptions(id,false);
            if(draft.color()){
                Board.Slot slot=board.get(id);
                finishRow(slot,0,"Glass","Auto","Light","Mid","Deep");
                if(id.equals("@light") || id.equals("@volume")){
                    finishRow(slot,1,"Tint","Auto","","","","","");
                    finishRow(slot,2,"Shape","Pill","Soft","Square");
                }
            }
            TextView hide=option("Hide control",0xffffb6b1);
            if(ids.size()<=1){hide.setEnabled(false);hide.setAlpha(.4f);}
            hide.setOnClickListener(v->{applyBoard(board.visibility(id,false));closePicker();});
            picker.addView(hide,-1,dp(48));
            TextView replace=text("Replace with",14);
            replace.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            replace.setPadding(dp(12),dp(5),0,0);picker.addView(replace,-1,dp(38));
        }
        EditText search=new EditText(getContext());
        search.setTextColor(Color.WHITE);search.setTextSize(15);search.setHintTextColor(0x99ffffff);
        search.setSingleLine();search.setHint("Search controls");
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        GradientDrawable field=new GradientDrawable();field.setCornerRadius(dp(21));field.setColor(0x20ffffff);
        search.setBackground(field);search.setPadding(dp(16),0,dp(12),0);
        picker.addView(search,-1,dp(43));
        ScrollView scroll=new ScrollView(getContext());
        LinearLayout list=new LinearLayout(getContext());list.setOrientation(LinearLayout.VERTICAL);scroll.addView(list);
        picker.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        for(Board.Slot s:board.slots){
            if(s.id.equals(id))continue;
            String label=host.titles.getOrDefault(s.id,s.id);
            LinearLayout row=new LinearLayout(getContext());row.setGravity(Gravity.CENTER_VERTICAL);
            TextView caption=option(label,Color.WHITE);
            caption.setPadding(dp(4),0,0,0);
            row.setBackground(caption.getBackground());caption.setBackground(null);
            row.addView(miniature(host.controls.get(s.id)),dp(56),dp(41));
            row.addView(caption,new LinearLayout.LayoutParams(0,-1,1));
            String action=s.hidden?(id==null?"Add":"Replace"):id==null?"Edit":"Swap";
            TextView link=text(action,13);link.setTextColor(0xffbcddff);
            row.addView(link,dp(66),-1);
            row.setTag(searchKey(label));
            row.setOnClickListener(v->{
                if(id==null && !s.hidden){choose(s.id);return;}
                applyBoard(id==null?board.visibility(s.id,true):board.exchange(id,s.id,true));
                closePicker();
            });
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(49));lp.topMargin=dp(6);
            list.addView(row,lp);
        }
        TextView empty=text("No matching controls",14);
        empty.setVisibility(list.getChildCount()==0?VISIBLE:GONE);
        list.addView(empty,-1,dp(65));
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence t,int start,int count,int after){}
            public void afterTextChanged(android.text.Editable e){}
            public void onTextChanged(CharSequence t,int start,int before,int count){
                String query=searchKey(t.toString());
                int hits=0;
                for(int i=0;i<list.getChildCount()-1;i++){
                    View row=list.getChildAt(i);
                    boolean match=((String)row.getTag()).contains(query);
                    row.setVisibility(match?VISIBLE:GONE);if(match)hits++;
                }
                empty.setVisibility(hits==0?VISIBLE:GONE);scroll.scrollTo(0,0);
            }
        });
        if(id==null && footer!=null){
            TextView more=option("More controls in Xiaomi Edit",0xffbcddff);
            more.setOnClickListener(v->{
                if(!start.toString().equals(draft.toString())){
                    Toast.makeText(getContext(),"Save or cancel your edits first.",Toast.LENGTH_SHORT).show();return;
                }
                manage=footer;dialog.dismiss();
            });
            picker.addView(more,-1,dp(46));
        }
        rv.getLocationOnScreen(pos);
        LayoutParams lp=new LayoutParams(rv.getWidth(),Math.min(getHeight()-dp(96),dp(625)));
        lp.leftMargin=pos[0]>lp.width+dp(32)?pos[0]-lp.width-dp(24):pos[0];
        lp.topMargin=(getHeight()-lp.height)/2;
        // Leave room for matches above the keyboard, even on the taller slider sheet.
        LinearLayout sheet=picker;
        int normalHeight=lp.height,normalTop=lp.topMargin;
        sheet.setOnApplyWindowInsetsListener((view,insets)->{
            int keyboard=insets.getInsets(WindowInsets.Type.ime()).bottom;
            boolean filtering=keyboard>0 && search.hasFocus();
            int height=filtering?Math.max(dp(165),Math.min(normalHeight,getHeight()-keyboard-dp(24))):normalHeight;
            int y=filtering?dp(12):normalTop;
            for(int i=1;i<sheet.indexOfChild(search);i++)sheet.getChildAt(i).setVisibility(filtering?GONE:VISIBLE);
            if(lp.height!=height || lp.topMargin!=y){
                lp.height=height;lp.topMargin=y;view.setLayoutParams(lp);
            }
            return insets;
        });
        addView(sheet,lp);
        sheet.requestApplyInsets();
    }
    private void sync(){
        try{
            if(!rv.isAttachedToWindow() || !rv.isShown()){dialog.dismiss();return;}
            Object adapter=callMethod(rv,"getAdapter");
            
            if(!"NORMAL".equals(String.valueOf(getObjectField(adapter,"mode")))){dialog.dismiss();return;}
            BoardLayout host=BoardLayout.of(rv);
            if(host==null || host.plan.slots.isEmpty())return;
            if(board==Board.EMPTY || waiting || before==null)board=host.plan;
            waiting=false;
            boolean changed=!draft.order.isEmpty() || !draft.sizes.isEmpty() || !draft.boardFor(portrait).slots.isEmpty();
            reset.setEnabled(changed);reset.setAlpha(changed?1:.38f);

            ids.clear();footer=null;
            for(Board.Slot s:host.plan.slots){
                View v=host.controls.get(s.id);
                if(!s.hidden && v!=null && v.getParent()==rv)ids.put(v,s.id);
            }
            animateChanges();
            View button=rv.findViewById(footerId);
            if(button instanceof ViewGroup group)footer=group.getChildAt(0);
            invalidate();
        }catch(Throwable t){
            android.util.Log.w("HyperMorph.Centre","Cannot bind grid",t);
            dialog.dismiss();
        }
    }
    private RectF bounds(View v){
        rv.getLocationOnScreen(pos);
        box.set(0,0,v.getWidth(),v.getHeight());
        v.getMatrix().mapRect(box);
        box.offset(pos[0]+v.getLeft(),pos[1]+v.getTop());
        return box;
    }
    private View hit(float px,float py){
        if(py<top)return null;
        float distance=dp(10)*dp(10);
        View closest=null;
        for(View v:ids.keySet()){
            RectF rect=bounds(v);
            if(rect.contains(px,py))return v;
            float dx=Math.max(0,Math.max(rect.left-px,px-rect.right));
            float dy=Math.max(0,Math.max(rect.top-py,py-rect.bottom));
            float d=dx*dx+dy*dy;
            if(d<distance){distance=d;closest=v;}
        }
        return closest;
    }
    private void locate(){
        View v=hit(x,y);
        String next=v==null?null:ids.get(v);
        if(next!=null && !next.equals(target))performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        if(!Objects.equals(next,target)){
            BoardLayout host=BoardLayout.of(rv);
            String name=host==null || next==null || next.equals(source)?null:host.titles.get(next);
            hint.setText(name==null?(swap?"Drop to swap":"Drop to move"):(swap?"Swap · ":"Move · ")+name);
        }
        target=next;invalidate();
    }
    private void size(int n,int h){
        int width=Math.max(1,Math.min(4,n)),height=Math.max(1,Math.min(4,h));
        Board.Slot slot=board.get(source);
        if(slot==null || (slot.w==width && slot.h==height))return;
        applyBoard(board.size(source,width,height));hint.setText(width+" × "+height);
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        invalidate();
    }
    private void release(boolean cancelled){
        removeCallbacks(auto);edge=0;
        if(pendingManage && !moving && !cancelled && footer!=null){
            if(start.toString().equals(draft.toString())){
                manage=footer;
                dialog.dismiss();
            }else Toast.makeText(getContext(),"Save or cancel changes before editing the shortcut list.",Toast.LENGTH_SHORT).show();
        }
        pendingManage=false;
        if(cancelled && before!=null){draft=before;preview.accept(draft);}
        else if(source!=null){
            if(resizing && moving)remember(before);
            if(!moving){
                if(armed!=null && !armed.equals(source)){
                    applyBoard(board.exchange(armed,source,true));
                    arm(null);performHapticFeedback(HapticFeedbackConstants.CONFIRM);
                }else if(resizing || !swap || source.equals(armed))choose(source);
                else arm(source);
            }
            if(moving && !resizing && target!=null && !source.equals(target)){
                applyBoard(board.exchange(source,target,swap));
                performHapticFeedback(HapticFeedbackConstants.CONFIRM);
            }
        }
        if(source==null && !moving && !cancelled)arm(null);
        ghost=null;source=target=null;before=null;
        moving=resizing=scrolling=false;arm(armed);
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        try{
            if(picker!=null){
                if(e.getActionMasked()==MotionEvent.ACTION_UP)closePicker();
                return true;
            }
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN -> {
                    x=downX=e.getRawX();y=downY=e.getRawY();
                    before=draft;
                    View v=hit(x,y);scrolling=v==null;
                    pendingManage=footer!=null && bounds(footer).contains(x,y);
                    if(v!=null){
                        source=ids.get(v);
                        Board.Slot slot=board.get(source);
                        if(slot==null){release(true);return true;}
                        startWidth=slot.w;startHeight=slot.h;
                        RectF r=bounds(v);
                        float bottom=handleBottom(r);
                        resizing=armed==null && x>r.right-dp(24) && y>bottom-dp(21) && y<bottom+dp(10);
                        if(resizing)hint.setText(startWidth+" × "+startHeight);
                        invalidate();
                    }
                }
                case MotionEvent.ACTION_MOVE -> {
                    if(before==null)return true;
                    float last=y;x=e.getRawX();y=e.getRawY();
                    float dx=x-downX,dy=y-downY;
                    if(!moving && Math.max(Math.abs(dx),Math.abs(dy))<=slop)return true;
                    if(!moving && armed!=null && !scrolling){
                        if(Math.abs(dy)>Math.abs(dx) && !armed.equals(source)){
                            scrolling=true;source=null;
                        }else arm(null);
                    }
                    if(!moving && !scrolling && !resizing){
                        View v=hit(downX,downY);
                        if(v!=null && v.getWidth()>0 && v.getHeight()>0){
                            try{
                                ghost=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
                                v.draw(new Canvas(ghost));
                            }catch(Throwable ignored){ghost=null;}
                        }
                        performHapticFeedback(HapticFeedbackConstants.DRAG_START);
                        hint.setText(swap?"Drop to swap":"Drop to move");
                    }
                    moving=true;
                    if(scrolling){rv.scrollBy(0,Math.round(last-y));invalidate();}
                    else if(resizing){
                        float delta=startWidth==1?Math.abs(dx):dx;
                        float rise=startHeight==1?Math.abs(dy):dy;
                        BoardLayout layout=BoardLayout.of(rv);
                        float pitch=layout==null?rv.getWidth()/4f:Math.max(1,layout.pitch);
                        size(startWidth+Math.round(delta/pitch),
                             startHeight+Math.round(rise/pitch/(BoardLayout.scale(rv,draft)<1f?1f:draft.color()?1.135f:1.04f)));
                    }else{
                        locate();
                        int next=y<top+dp(27)?-dp(5):y>getHeight()-dp(55)?dp(5):0;
                        if(next!=edge){edge=next;removeCallbacks(auto);if(edge!=0)postOnAnimation(auto);}
                    }
                }
                case MotionEvent.ACTION_UP -> {
                    if(moving && !resizing && !scrolling){
                        x=e.getRawX();y=e.getRawY();locate();
                    }
                    release(false);
                }
                case MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_POINTER_DOWN -> release(true);
            }
        }catch(Throwable t){
            android.util.Log.w("HyperMorph.Centre","Edit cancelled",t);
            dialog.dismiss();
        }
        return true;
    }
    private float handleBottom(RectF r){
        if(draft.color() && r.width()<rv.getWidth()*.36f && r.height()<rv.getWidth()*.36f)return r.top+r.width()*.82f;
        return r.bottom-dp(6);
    }
    @Override protected void dispatchDraw(Canvas c){
        c.drawColor(0x1f050717);
        c.save();c.clipRect(0,top,getWidth(),getHeight());
        for(Map.Entry<View,String> item:ids.entrySet()){
            RectF r=bounds(item.getKey());
            if(r.bottom<top || r.top>getHeight())continue;
            boolean selected=item.getValue().equals(source) || item.getValue().equals(armed),drop=item.getValue().equals(target);
            if(selected || drop){
                r.inset(dp(2),dp(2));
                line.setStyle(Paint.Style.FILL);line.setColor(drop?0x804590ff:armed!=null?0x4354a6ff:0x2cffffff);
                c.drawRoundRect(r,dp(22),dp(22),line);
                line.setStyle(Paint.Style.STROKE);line.setColor(armed!=null || drop?0xffb5dcff:0xecffffff);line.setStrokeWidth(dp(2));
                c.drawRoundRect(r,dp(22),dp(22),line);
                r.inset(-dp(2),-dp(2));
            }
            if(armed!=null || (moving && !resizing))continue;
            float a=r.right-dp(5),b=handleBottom(r);
            line.setStyle(Paint.Style.STROKE);line.setStrokeWidth(dp(2.5f));line.setColor(0xfaffffff);
            line.setShadowLayer(dp(3),0,1,0xab000000);
            c.drawArc(a-dp(22),b-dp(22),a,b,0,90,false,line);
            line.clearShadowLayer();
        }
        if(ghost!=null && moving){
            c.save();c.translate(x,y-dp(14));c.scale(1.06f,1.06f);
            float scale=Math.min(.86f,rv.getWidth()*.26f/Math.max(ghost.getWidth(),ghost.getHeight()));
            c.scale(scale,scale);
            line.setAlpha(190);
            c.drawBitmap(ghost,-ghost.getWidth()/2f,-ghost.getHeight()/2f,line);line.setAlpha(255);c.restore();
        }
        c.restore();super.dispatchDraw(c);
    }
}
