package com.pocketwormhole.android;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.*;
import android.hardware.display.DisplayManager;
import android.media.*;
import android.view.*;
import android.widget.*;
import java.util.Random;

/** Shared setup presentation for the base launcher and the separate Multiverse process. */
public final class SetupApplication extends Application implements Application.ActivityLifecycleCallbacks {
    private Session session;
    @Override public void onCreate(){ super.onCreate(); registerActivityLifecycleCallbacks(this); }
    @Override public void onActivityCreated(Activity a, Bundle state){}
    @Override public void onActivityStarted(Activity a){
        if(session!=null && session.owner==a) return;
        FrameLayout content=a.findViewById(android.R.id.content);
        if(content==null || !(content.getChildAt(0) instanceof FrameLayout)) return;
        FrameLayout root=(FrameLayout)content.getChildAt(0);
        if(hasSurface(root)) return;
        if(session!=null) session.close();
        session=new Session(a,root);
    }
    @Override public void onActivityResumed(Activity a){ if(owns(a)) session.resume(); }
    @Override public void onActivityPaused(Activity a){ if(owns(a)) session.pause(); }
    @Override public void onActivityStopped(Activity a){}
    @Override public void onActivitySaveInstanceState(Activity a,Bundle b){}
    @Override public void onActivityDestroyed(Activity a){ if(owns(a)){session.close();session=null;} }
    private boolean owns(Activity a){return session!=null && session.owner==a;}
    private static boolean hasSurface(ViewGroup root){
        for(int i=0;i<root.getChildCount();i++) if(root.getChildAt(i) instanceof SurfaceView)return true;
        return false;
    }

    private static final class Session implements DisplayManager.DisplayListener {
        final Activity owner;
        final FrameLayout root;
        final Stars sky;
        final DisplayManager displays;
        Presentation logo;
        MediaPlayer cue;
        boolean closed,played;
        final ViewTreeObserver.OnGlobalLayoutListener layout=this::checkLayout;
        Session(Activity activity,FrameLayout frame){
            owner=activity;root=frame;sky=new Stars(owner,false);
            root.addView(sky,0,new FrameLayout.LayoutParams(-1,-1));
            for(int i=1;i<root.getChildCount();i++){
                View v=root.getChildAt(i);
                if(v instanceof TextView){
                    TextView text=(TextView)v;
                    text.setTextColor(0xffe6f2ef);
                    text.setTypeface(Typeface.create("sans-serif-condensed",Typeface.NORMAL));
                    text.setShadowLayer(4,0,2,0xff000000);
                    text.setGravity(Gravity.CENTER);
                    float density=owner.getResources().getDisplayMetrics().density;
                    int width=Math.min((int)(600*density),owner.getResources().getDisplayMetrics().widthPixels-(int)(32*density));
                    FrameLayout.LayoutParams card=new FrameLayout.LayoutParams(Math.max(1,width),FrameLayout.LayoutParams.WRAP_CONTENT,Gravity.CENTER);
                    text.setLayoutParams(card);
                    text.setBackgroundResource(R.drawable.setup_panel);
                    int pad=(int)(18*density);
                    text.setPadding(pad,pad/2,pad,pad/2);
                    if(text.getText().toString().contains("Checking for game data")) text.setVisibility(View.GONE);
                }
            }
            root.getViewTreeObserver().addOnGlobalLayoutListener(layout);
            displays=activity.getSystemService(DisplayManager.class);
            displays.registerDisplayListener(this,new Handler(Looper.getMainLooper()));
            showLogo();
        }
        void checkLayout(){if(hasSurface(root)) close();}
        void showLogo(){
            if(closed || logo!=null || owner.isFinishing())return;
            for(Display display: displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)){
                if(display.getDisplayId()==owner.getWindowManager().getDefaultDisplay().getDisplayId())continue;
                Presentation next=new Presentation(owner,display);
                next.setContentView(new Stars(next.getContext(),true));
                next.getWindow().getDecorView().setSystemUiVisibility(5894);
                next.setOnDismissListener(d->{if(logo==next)logo=null;});
                try{next.show();logo=next;}catch(WindowManager.InvalidDisplayException ignored){}
                break;
            }
        }
        void resume(){
            if(closed)return;
            showLogo();
            if(played)return;
            if(cue==null){
                cue=MediaPlayer.create(owner,R.raw.setup_cue);
                if(cue==null)return;
                cue.setVolume(.45f,.45f);
                cue.setOnCompletionListener(p->{played=true;releaseCue();});
            }
            cue.start();
        }
        void pause(){if(cue!=null && cue.isPlaying())cue.pause();}
        void releaseCue(){if(cue!=null){cue.release();cue=null;}}
        void close(){
            if(closed)return;
            closed=true;releaseCue();
            displays.unregisterDisplayListener(this);
            if(root.getViewTreeObserver().isAlive())root.getViewTreeObserver().removeOnGlobalLayoutListener(layout);
            if(logo!=null){logo.dismiss();logo=null;}
            root.removeView(sky);
        }
        public void onDisplayAdded(int id){showLogo();}
        public void onDisplayRemoved(int id){if(logo!=null && logo.getDisplay().getDisplayId()==id){logo.dismiss();logo=null;showLogo();}}
        public void onDisplayChanged(int id){}
    }

    private static final class Stars extends View {
        final float[][] stars=new float[175][4];
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        final Bitmap mark;
        final RectF dest=new RectF();
        Stars(Context context,boolean logo){
            super(context);
            Random r=new Random(logo?195:336);
            for(float[] star:stars)for(int i=0;i<4;i++)star[i]=r.nextFloat();
            mark=logo?BitmapFactory.decodeResource(getResources(),R.drawable.setup_wordmark):null;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight(),density=getResources().getDisplayMetrics().density;
            c.drawColor(0xff081018);
            double t=SystemClock.uptimeMillis()*.001;
            for(float[] s:stars){
                int light=(int)(110+65*Math.sin(t*(.5+s[2])+s[3]*30)+35*s[2]);
                paint.setColor(Color.rgb(light,light+10,Math.min(255,light+24)));
                c.drawCircle(w*s[0],h*s[1],(.32f+.76f*s[3])*density,paint);
            }
            if(mark!=null){
                float k=Math.min(.72f*w/mark.getWidth(),.55f*h/mark.getHeight());
                float x=k*mark.getWidth()/2,y=k*mark.getHeight()/2;
                dest.set(w/2-x,h/2-y,w/2+x,h/2+y);paint.setColor(Color.WHITE);
                c.drawBitmap(mark,null,dest,paint);
            }
            if(isShown())postInvalidateDelayed(65);
        }
    }
}
