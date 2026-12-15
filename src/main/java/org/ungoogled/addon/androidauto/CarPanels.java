package org.ungoogled.addon.androidauto;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;

/** Reserve one row within the native settings list. Never intercept gear or Back. */
final class CarPanels {
    private View list;
    private LinearLayout bar;
    private int top,extra;
    private boolean pending;
    private long last;
    void observe(View root){
        long now=android.os.SystemClock.uptimeMillis();
        if(pending||now-last<150||!(root instanceof FrameLayout))return;
        last=now;pending=true;
        root.post(()->{
            pending=false;
            try{sync((FrameLayout)root);}catch(RuntimeException ignored){dismiss();}
        });
    }
    private static boolean title(View v,String name){
        if(v==null||!v.isShown())return false;
        if(v instanceof TextView && name.equalsIgnoreCase(((TextView)v).getText().toString().trim()))return true;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++)if(title(g.getChildAt(i),name))return true;
        }
        return false;
    }
    void dismiss(){
        if(bar!=null&&bar.getParent() instanceof ViewGroup)((ViewGroup)bar.getParent()).removeView(bar);
        if(list!=null&&list.getPaddingTop()==top+extra)padding(top);
        bar=null;list=null;
    }
    private void padding(int n){list.setPadding(list.getPaddingLeft(),n,list.getPaddingRight(),list.getPaddingBottom());}
    private void sync(FrameLayout root){
        if(!root.isAttachedToWindow())return;
        View v=root.findViewById(0x7f0b0a5f);
        if(v==null||!v.isShown())v=root.findViewById(0x7f0b061a);
        if(v==null||!v.isShown()||v.getAlpha()<=0||!title(root,root.getResources().getString(0x7f140754))){
            dismiss();return;
        }
        Context c=root.getContext();
        int h=CarSettings.dp(c,54);
        if(v.getWidth()<h*3||v.getHeight()<2*h){dismiss();return;}
        if(list!=v){
            dismiss();
            list=v;top=v.getPaddingTop();extra=h;
            padding(top+h);
            bar=new LinearLayout(c);bar.setBackgroundColor(0xff20303c);
            for(int direction=-1;direction<=1;direction++){
                final int d=direction;
                TextView button=new TextView(c);
                button.setGravity(Gravity.CENTER);
                button.setTextColor(0xffa0eeed);
                button.setText(d<0?"−":d>0?"+":"");
                button.setTextSize(24);button.setSingleLine();
                button.setAutoSizeTextTypeUniformWithConfiguration(10,24,1,2);
                button.setContentDescription(d<0?"Decrease dynamic zoom":d>0?"Increase dynamic zoom":"Reset dynamic zoom");
                button.setOnClickListener(b->{
                    int i=CarSettings.index(c);
                    CarSettings.save(c,d==0?2:Math.min(CarSettings.SCALES.length-1,Math.max(0,i+d)));
                    update(c);
                });
                bar.addView(button,new LinearLayout.LayoutParams(d==0?0:h,-1,d==0?1:0));
            }
            update(c);
            root.addView(bar,new FrameLayout.LayoutParams(v.getWidth(),h,Gravity.TOP|Gravity.LEFT));
        }
        int[] pos=new int[2];v.getLocationInWindow(pos);
        bar.setX(pos[0]);bar.setY(pos[1]);
        if(bar.getLayoutParams().width!=v.getWidth()){
            ViewGroup.LayoutParams lp=bar.getLayoutParams();lp.width=v.getWidth();bar.setLayoutParams(lp);
        }
    }
    private void update(Context c){
        if(bar!=null)((TextView)bar.getChildAt(1)).setText("Dynamic zoom  "+CarSettings.SCALES[CarSettings.index(c)]+"%");
    }
    private static final int TEAL=Color.WHITE;
    static Bitmap icon(int index){
        Bitmap b=Bitmap.createBitmap(72,72,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);canvas.scale(3,3);draw(canvas,index);return b;
    }
    private static void draw(Canvas c,int i){
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(TEAL);p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2);p.setStrokeCap(Paint.Cap.ROUND);
        switch(i){
            case 0:c.drawLine(7,21,7,3,p);c.drawRoundRect(7,3,18,13,4,4,p);break;
            case 1:c.drawLines(new float[]{4,3,4,10,7,3,7,21,10,3,10,10,4,10,10,10,18,3,18,21,14,13,18,13,14,13,18,3},p);break;
            case 2:c.drawLines(new float[]{2,5,2,20,2,15,22,15,22,10,22,20},p);c.drawCircle(7,10,2,p);c.drawRect(12,9,22,15,p);break;
            case 3:c.drawRect(4,3,14,21,p);c.drawRect(6,5,12,10,p);c.drawLines(new float[]{14,13,19,13,19,13,19,19,19,19,22,19,22,19,22,8,22,8,18,4},p);break;
            case 4:c.drawRoundRect(3,7,17,18,4,4,p);c.drawArc(13,8,22,15,-90,180,false,p);c.drawLines(new float[]{3,21,18,21,7,2,7,4,12,2,12,4},p);break;
            case 5:c.drawLines(new float[]{14,2,5,14,5,14,12,14,12,14,10,22,10,22,20,10,20,10,13,10,13,10,14,2},p);break;
            case 6:c.drawLines(new float[]{12,2,3,14,3,14,21,14,21,14,12,2,12,14,12,22,7,21,17,21},p);break;
            case 7:for(int x=5;x<=19;x+=7)c.drawCircle(x,12,1,p);break;
            default:c.drawLines(new float[]{4,12,20,12,4,12,11,5,4,12,11,19},p);
        }
    }
}
