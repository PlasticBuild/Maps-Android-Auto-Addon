package org.ungoogled.addon.phone;

import java.util.*;

class PhoneLayoutTest {
    final ViewGroup root = new ViewGroup();
    final View bar, chips, directions, locate, content, compass, tabs;
    PhoneLayoutTest() {
        root.w=400;root.h=860;
        bar=root.add(0x7f0b0a2e,10,34,380,60);
        chips=root.add(0x7f0b0161,0,100,400,46);
        directions=root.add(0x7f0b07c2,328,656,56,56);
        locate=root.add(0x7f0b07c5,328,592,56,56);
        compass=root.add(0x7f0b024e,0,154,400,90);
        ViewGroup host=root.add(0x7f0b04ae,0,0,400,860);
        ViewGroup sheet=host.add(0x7f0b040b,0,0,400,860);
        content=sheet.add(1,0,724,400,860);
        tabs=host.add(0x7f0b04b2,0,776,400,84);
        root.insets.bottom=26;
    }
    void frame() { root.callbacks.draw(); }
    void home() { BottomSearch.state(root,true);frame(); }
    void top() { assert bar.getY()==34 && chips.getY()==100 && directions.getY()==656 && locate.getY()==592; }
    void down() {
        assert chips.getY()+chips.h==716 && bar.getY()==604;
        assert directions.getY()+directions.h==596 && locate.getY()==476;
        assert root.hit(190,625)==bar && root.hit(160,680)==chips;
        assert root.hit(346,560)==directions && root.hit(350,498)==locate;
        assert root.hit(160,58)==null;
    }
    void run(){
        home();down();
        for(int i=0;i<120;i++)frame();
        down();home();down();
        assert root.callbacks.draws.size()==1 && root.listeners.size()==1;
        // Editor focus and then the IME can precede a new screen.
        root.focus=new View();root.focus.edit=true;frame();top();
        root.focus=null;root.insets.ime=true;frame();top();
        root.insets.ime=false;frame();down();
        // Both typed searches and shortcut searches enter non-home screens.
        for(int i=0;i<3;i++){
            BottomSearch.state(root,false);top();
            assert root.listeners.isEmpty() && root.callbacks.draws.isEmpty();
            frame();top();home();down();
        }
        LinearLayout body=new LinearLayout();
        BottomSearch.row(body);
        Switch toggle=(Switch)body.getChildAt(0);
        assert toggle.checked;
        toggle.setChecked(false);top();frame();top();
        assert root.callbacks.draws.isEmpty();
        BottomSearch.state(root,false);home();top();
        toggle.setChecked(true);frame();down();
        // Sheet dragging and tab visibility.
        content.y=640;frame();assert chips.getY()+46==632;
        content.y=350;frame();top();
        content.show=false;frame();assert chips.getY()+46==768;
        tabs.show=false;frame();assert chips.getY()+46==826;
        content.show=tabs.show=true;content.y=724;frame();down();
        // External animation writes are preserved when we relinquish the views.
        directions.setTranslationY(-12);frame();
        BottomSearch.state(root,false);
        assert directions.getTranslationY()==-12;
        directions.setTranslationY(0);home();down();
        root.attach(false);top();assert root.callbacks.draws.isEmpty();
        root.attach(true);frame();down();
        // A folded-out layout places the shortcuts beside the bar.
        root.w=1024;chips.x=424;chips.y=38;chips.w=600;chips.h=52;bar.w=396;
        root.callbacks.layout();frame();
        assert bar.getY()==656 && chips.getY()==660 && chips.x==424;
        assert root.hit(800,684)==chips;
        assert root.hit(90,684)==bar;
        // Navigation and insufficient space should leave native positions alone.
        root.h=304;root.callbacks.layout();frame();
        assert bar.getY()==34 && chips.getY()==38;
        BottomSearch.state(root,false);assert root.callbacks.layouts.isEmpty();
        assert Context.prefs.listeners.isEmpty();
    }
    public static void main(String[] args){
        new PhoneLayoutTest().run();
        System.out.println("Passed phone, wide display, touch bounds, editor, IME, results, sheet, switches and lifecycle");
    }
}

class View {
    interface OnAttachStateChangeListener {void onViewAttachedToWindow(View v);void onViewDetachedFromWindow(View v);}
    boolean attached=true,show=true,edit;
    int id,x,y,w,h;float translation;
    View parent,focus;
    WindowInsets insets=new WindowInsets();
    ViewTreeObserver callbacks=new ViewTreeObserver();
    List<OnAttachStateChangeListener> listeners=new ArrayList<>();
    void addOnAttachStateChangeListener(OnAttachStateChangeListener l){listeners.add(l);}
    void removeOnAttachStateChangeListener(OnAttachStateChangeListener l){listeners.remove(l);}
    void attach(boolean state){attached=state;for(var l:listeners)if(state)l.onViewAttachedToWindow(this);else l.onViewDetachedFromWindow(this);}
    ViewTreeObserver getViewTreeObserver(){return callbacks;}
    View getRootView(){return parent==null?this:parent.getRootView();}
    void invalidate(){}
    View findFocus(){return focus;}
    boolean onCheckIsTextEditor(){return edit;}
    boolean isAttachedToWindow(){return attached;}
    boolean isShown(){return show && attached && (parent==null || parent.isShown());}
    int getHeight(){return h;}int getWidth(){return w;}int getTop(){return y;}int getBottom(){return y+h;}
    int getId(){return id;}float getAlpha(){return 1;}
    float getTranslationY(){return translation;}void setTranslationY(float t){translation=t;}
    float getY(){return y+translation;}
    int getPaddingTop(){return 0;}int getPaddingBottom(){return 0;}
    void getLocationInWindow(int[] p){p[0]=p[1]=0;for(View a=this;a!=null;a=a.parent){p[1]+=Math.round(a.getY());p[0]+=a.x;}}
    WindowInsets getRootWindowInsets(){return insets;}
    Context getContext(){return new Context();}
    Context getResources(){return getContext();}
    View findViewById(int key){return id==key?this:null;}
}
class ViewGroup extends View {
    List<View> children=new ArrayList<>();
    ViewGroup add(int key,int left,int top,int width,int height){
        ViewGroup v=new ViewGroup();v.id=key;v.x=left;v.y=top;v.w=width;v.h=height;
        v.parent=this;children.add(v);return v;
    }
    int getChildCount(){return children.size();}
    View getChildAt(int i){return i<children.size()?children.get(i):null;}
    View findViewById(int key){if(id==key)return this;for(View v:children){View r=v.findViewById(key);if(r!=null)return r;}return null;}
    View hit(int px,int py){for(View v:children)if(v.isShown()&&v.id!=0x7f0b04ae&&px>=v.x&&px<v.x+v.w&&py>=v.getY()&&py<v.getY()+v.h)return v;return null;}
}
class ViewTreeObserver {
    interface OnPreDrawListener {boolean onPreDraw();}
    interface OnGlobalLayoutListener {void onGlobalLayout();}
    List<OnPreDrawListener> draws=new ArrayList<>();
    List<OnGlobalLayoutListener> layouts=new ArrayList<>();
    void addOnPreDrawListener(OnPreDrawListener l){draws.add(l);}
    void removeOnPreDrawListener(OnPreDrawListener l){draws.remove(l);}
    void addOnGlobalLayoutListener(OnGlobalLayoutListener l){layouts.add(l);}
    void removeOnGlobalLayoutListener(OnGlobalLayoutListener l){layouts.remove(l);}
    void draw(){for(var l:draws)assert l.onPreDraw();}
    void layout(){for(var l:layouts)l.onGlobalLayout();}
    boolean isAlive(){return true;}
}
class Context {
    static int MODE_PRIVATE;float density=1;static final SharedPreferences prefs=new SharedPreferences();
    SharedPreferences getSharedPreferences(String key,int mode){return prefs;}
    Context getResources(){return this;}Context getDisplayMetrics(){return this;}
}
class SharedPreferences {
    interface OnSharedPreferenceChangeListener{void onSharedPreferenceChanged(SharedPreferences p,String k);}
    Set<OnSharedPreferenceChangeListener>listeners=new HashSet<>(); Boolean value;
    void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){listeners.add(l);}
    void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){listeners.remove(l);}
    boolean getBoolean(String k,boolean d){return value==null?d:value;}
    SharedPreferences edit(){return this;}
    SharedPreferences putBoolean(String k,boolean v){value=v;for(var l:listeners)l.onSharedPreferenceChanged(this,k);return this;}
    void apply(){}
}
class WindowInsets {
    static class Type {static int ime(){return 8;}}
    int bottom;boolean ime;
    boolean isVisible(int t){return ime;}
    int getSystemWindowInsetBottom(){return bottom;}int getStableInsetBottom(){return 26;}
}
class Build {static class VERSION {static int SDK_INT=35;}}
class LinearLayout extends ViewGroup {
    static class LayoutParams {LayoutParams(int x,int y){}}
    void addView(View v,LayoutParams p){children.add(v);}
}
class Gravity {static int CENTER_VERTICAL;}
class TextView extends View {int getTextColors(){return 0;}}
class Switch extends TextView {
    Switch(Context context){}
    boolean checked;
    interface Listener{void change(Switch button,boolean value);}
    Listener listener;
    void setOnCheckedChangeListener(Listener l){listener=l;}
    void setChecked(boolean v){checked=v;if(listener!=null)listener.change(this,v);}
    void setText(String t){}void setTextSize(int s){}void setGravity(int g){}void setPadding(int a,int b,int c,int d){}
    void setSwitchPadding(int v){}void setMinHeight(int h){}void setTextColor(int c){}
}
