package org.ungoogled.addon.phone;

import java.util.*;

class PhoneLayoutTest {
    static final class ControlsState {
        boolean stacked;
        int writes;
        void set(boolean value) { stacked=value; writes++; }
    }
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
        Switch toggle=BottomSearch.searchToggle(root.getContext());
        assert toggle.checked;
        toggle.setChecked(false);top();frame();top();
        assert !BottomSearch.searchToggle(root.getContext()).checked;
        assert root.callbacks.draws.size()==1; // Stacking remains active with top search.
        assert compass.getY()+compass.h==locate.getY()-8;
        BottomSearch.stackToggle(root.getContext()).setChecked(false);
        frame();top();assert compass.getY()==154;
        assert root.callbacks.draws.isEmpty();
        BottomSearch.state(root,false);home();top();
        toggle.setChecked(true);frame();down();assert compass.getY()==154;
        BottomSearch.stackToggle(root.getContext()).setChecked(true);
        frame();down();assert compass.getY()+compass.h==locate.getY()-8;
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
    // The native layout pass runs again after our pre-draw callback. Maps uses the
    // search and shortcut bounds when positioning the top controls (nyq.c) and
    // building exclusion rectangles for the map controls delegate (obh.b).
    // A correct touch position does not prove these native bounds are correct.
    static int nativeBottom(View v) {
        return v.getBottom() + (int) BottomSearch.nativeTranslationY(v);
    }
    static void feedback() {
        ViewGroup root=new ViewGroup();
        root.w=658; root.h=1536; root.insets.bottom=34; root.context.density=1.5f;
        View location=root.add(0x7f0b07c5,565,1308,70,70);
        ViewGroup topTools=root.add(0x7f0b024e,0,236,658,160);
        View weather=topTools.add(0x7f0b0d60,0,0,80,80);
        weather.show=false;
        ViewGroup column=topTools.add(1,0,0,658,160);
        View layers=column.add(0x7f0b0030,0,0,658,70).add(0x7f0b0538,565,0,70,70);
        View compass=column.add(0x7f0b0159,565,90,70,70);
        View directions=root.add(0x7f0b07c2,555,1400,80,80);
        View chips=root.add(0x7f0b0161,0,166,658,58);
        View bar=root.add(0x7f0b0a2e,19,70,620,77);
        View nav=root.add(0x7f0b069e,0,0,658,1536);
        nav.show=false;
        BottomSearch.state(root,true);
        for(int i=0;i<120;i++){
            root.callbacks.layout();
            root.callbacks.draw();
            assert root.hit(309,1370)==bar && root.hit(288,1464)==chips;
            int exclusion=Math.max(nativeBottom(bar),nativeBottom(chips));
            assert exclusion==224 : "Native top exclusion extends to "+exclusion+"px instead of 224px";
            // Maps can reposition the compass container between pre-draw callbacks.
            topTools.setTranslationY(exclusion+12-topTools.getTop());
            root.callbacks.draw();
            assert topTools.getY()==980 && topTools.getY()+topTools.h==location.getY()-12;
            assert root.hit(590,266)==null && root.hit(590,356)==null;
            assert root.hit(590,1010)==layers && root.hit(590,1100)==compass;
            assert root.hit(590,1190)==location && root.hit(590,1284)==directions;
            assert nativeBottom(location)==location.getY()+location.h;
            assert nativeBottom(directions)==directions.getY()+directions.h;
            assert topTools.getY()+topTools.h < location.getY();
            assert location.getY()+location.h < directions.getY();
            assert directions.getY()+directions.h < bar.getY();
        }
        // A weather widget shares the full-width parent and must stay at the top.
        weather.show=true;
        root.callbacks.layout();root.callbacks.draw();
        assert root.hit(25,266)==weather && root.hit(590,266)==layers;
        assert root.hit(590,356)==compass && root.hit(590,1190)==location;
        weather.show=false;
        root.callbacks.layout();root.callbacks.draw();
        assert root.hit(590,1010)==layers;
        Switch search=BottomSearch.searchToggle(root.getContext());
        Switch stack=BottomSearch.stackToggle(root.getContext());
        search.setChecked(false);root.callbacks.draw();
        assert bar.getY()==70 && chips.getY()==166 && location.getY()==1308;
        assert topTools.getY()==1136;
        assert root.hit(590,1166)==layers && root.hit(590,1256)==compass;
        stack.setChecked(false);root.callbacks.draw();
        assert topTools.getY()==236 && root.hit(590,266)==layers;
        search.setChecked(true);root.callbacks.draw();
        assert topTools.getY()==236 && root.hit(590,1190)==location;
        stack.setChecked(true);root.callbacks.draw();
        assert topTools.getY()==980;
        // Native writes in between callbacks must pass through, including fractions.
        bar.setTranslationY(-5.5f);
        chips.setTranslationY(-3.25f);
        assert BottomSearch.nativeTranslationY(bar)==-5.5f;
        assert BottomSearch.nativeTranslationY(chips)==-3.25f;
        root.callbacks.draw();
        assert root.hit(309,1370)==bar && root.hit(288,1464)==chips;
        assert BottomSearch.nativeTranslationY(bar)==-5.5f;
        assert BottomSearch.nativeTranslationY(chips)==-3.25f;
        // A nested view with a matching ID and a different window must be unaffected.
        View nested=((ViewGroup)bar).add(chips.id,0,0,42,42);
        View other=new ViewGroup().add(bar.id,0,0,40,40);
        nested.setTranslationY(23.5f);
        other.setTranslationY(18);
        assert BottomSearch.nativeTranslationY(nested)==23.5f;
        assert BottomSearch.nativeTranslationY(other)==18;
        ((ViewGroup)bar).children.remove(nested);
        nav.show=true;
        root.callbacks.draw();
        assert bar.getTranslationY()==-5.5f && chips.getTranslationY()==-3.25f;
        assert location.getTranslationY()==0 && directions.getTranslationY()==0;
        assert topTools.getTranslationY()==0;
        nav.show=false;
        root.callbacks.draw();
        assert root.hit(309,1370)==bar;
        BottomSearch.state(root,false);
        assert bar.getTranslationY()==-5.5f && chips.getTranslationY()==-3.25f;
        assert location.getTranslationY()==0 && directions.getTranslationY()==0;
        assert root.listeners.isEmpty() && root.callbacks.draws.isEmpty();
        assert Context.prefs.listeners.isEmpty();
    }
    // Modern Maps lays out a single controls surface under map_controls_container.
    // Its child fills the parent's padded bounds. Simulate the child layout pass
    // without pretending to run Maps' Compose implementation on a desktop JVM.
    static void modern() {
        PhoneLayoutTest tree=new PhoneLayoutTest();
        ViewGroup root=tree.root;
        tree.directions.show=tree.locate.show=tree.compass.show=false;
        tree.content.show=tree.tabs.show=false;
        ViewGroup container=root.add(0x7f0b05f3,0,0,400,860);
        container.setPadding(3,4,5,9);
        // Match base_main_internal ordering: search views draw above the controls.
        root.children.remove(container);root.children.add(0,container);
        ViewGroup surface=container.add(15,3,4,392,847);
        ViewGroup upper=surface.add(16,325,0,56,120);
        View layers=upper.add(17,0,0,56,56);
        View compass=upper.add(18,0,64,56,56);
        ViewGroup lower=surface.add(19,325,0,56,120);
        View locate=lower.add(20,0,0,56,56);
        View directions=lower.add(21,0,64,56,56);
        ControlsState initial=new ControlsState();
        BottomSearch.bindControls(root,initial);
        assert !initial.stacked && initial.writes==0;
        tree.home();
        assert initial.stacked && initial.writes==1;
        // A new controls surface can replace the old one on the active map.
        ControlsState state=new ControlsState();
        BottomSearch.bindControls(root,state);
        assert !initial.stacked && initial.writes==2;
        assert state.stacked && state.writes==1;
        int extra=146-34+2*8;
        assert container.getPaddingBottom()==9+extra;
        int writes=container.paddingWrites;
        for (int i=0;i<120;i++){
            BottomSearch.bindControls(root,state);
            root.callbacks.layout();
            tree.frame();
            assert state.stacked && state.writes==1 : "Unnecessary Compose state write";
            assert container.getPaddingLeft()==3 && container.getPaddingRight()==5;
            assert container.getPaddingTop()==4 && container.getPaddingBottom()==9+extra;
            assert container.paddingWrites==writes : "Additional layout requested on an unchanged frame";
            surface.h=container.h-container.getPaddingTop()-container.getPaddingBottom();
            int controlsBottom=surface.getBottom()-root.insets.bottom;
            assert controlsBottom+8 <= tree.bar.getY();
            int header=Math.max(nativeBottom(tree.bar),nativeBottom(tree.chips));
            assert header==146;
            // Model the two slots from the value published by the controller.
            lower.y=controlsBottom-surface.y-lower.h;
            upper.y=state.stacked ? lower.y-8-upper.h : header+8-surface.y;
            assert root.hit(346,180)==null;
            assert root.hit(346,465)==layers && root.hit(346,530)==compass;
            assert root.hit(346,600)==locate && root.hit(346,678)==directions;
            assert root.hit(190,740)==tree.bar && root.hit(160,806)==tree.chips;
            assert tree.bar.getY()==714 && tree.chips.getY()+tree.chips.h==826;
        }
        // The minimum space between header and bottom row is 32 gaps. Verify
        // both sides of that boundary and resizing back to a tablet layout.
        root.h=container.h=146+112+26+16+32*8;
        root.callbacks.layout();tree.frame();
        assert tree.bar.getY()==410 && container.getPaddingBottom()==9+extra && state.stacked;
        root.h=container.h=555;
        root.callbacks.layout();tree.frame();
        tree.top();
        assert container.getPaddingBottom()==9 && state.stacked;
        // With the search bar at the top, check the threshold for stacking alone.
        root.h=container.h=146+26+32*8;
        root.callbacks.layout();tree.frame();tree.top();assert state.stacked;
        root.h=container.h=427;
        root.callbacks.layout();tree.frame();tree.top();assert !state.stacked;
        root.w=container.w=1024;root.h=container.h=860;
        tree.chips.x=424;tree.chips.y=38;tree.chips.w=600;tree.chips.h=52;tree.bar.w=396;
        root.callbacks.layout();tree.frame();
        assert container.getPaddingBottom()==9+60+2*8 && state.stacked;
        assert tree.bar.getY()==766 && tree.chips.getY()==770;
        assert root.hit(800,784)==tree.chips && root.hit(90,784)==tree.bar;
        root.w=container.w=400;
        tree.chips.x=0;tree.chips.y=100;tree.chips.w=400;tree.chips.h=46;tree.bar.w=380;
        root.callbacks.layout();tree.frame();
        assert container.getPaddingBottom()==9+extra;
        // Native insets remain intact when shortcuts are hidden or the IME appears.
        tree.chips.show=false;tree.frame();
        assert container.getPaddingBottom()==9+60+2*8;
        tree.chips.show=true;tree.frame();
        assert container.getPaddingBottom()==9+extra;
        root.insets.ime=true;tree.frame();
        assert container.getPaddingBottom()==9 && tree.bar.getY()==34 && !state.stacked;
        root.insets.ime=false;tree.frame();
        assert container.getPaddingBottom()==9+extra && state.stacked;
        Switch search=BottomSearch.searchToggle(root.getContext());
        Switch stack=BottomSearch.stackToggle(root.getContext());
        // Each control setting is independent of the search position.
        search.setChecked(false);tree.frame();tree.top();
        assert container.getPaddingBottom()==9 && state.stacked;
        stack.setChecked(false);tree.frame();tree.top();
        assert container.getPaddingBottom()==9 && !state.stacked;
        search.setChecked(true);tree.frame();
        assert container.getPaddingBottom()==9+extra && tree.bar.getY()==714 && !state.stacked;
        stack.setChecked(true);tree.frame();
        assert container.getPaddingBottom()==9+extra && tree.bar.getY()==714 && state.stacked;
        root.attach(false);
        assert container.getPaddingBottom()==9 && !state.stacked;
        root.attach(true);tree.frame();
        assert container.getPaddingBottom()==9+extra && state.stacked;
        // Insets can be rewritten by Maps while the bottom bar is active.
        container.setPadding(6,7,8,13);
        tree.frame();
        assert container.getPaddingBottom()==13+extra;
        BottomSearch.state(root,false);
        assert container.getPaddingBottom()==13 && !state.stacked;
        assert container.getPaddingLeft()==6 && container.getPaddingRight()==8 && container.getPaddingTop()==7;
        assert initial.writes==2;
        // Re-enter home after a search, then bind a newly composed model.
        tree.home();assert state.stacked;
        ControlsState recreated=new ControlsState();
        BottomSearch.bindControls(root,recreated);tree.frame();
        assert !state.stacked && recreated.stacked;
        BottomSearch.state(root,false);
        assert !recreated.stacked && container.getPaddingBottom()==13;
        assert root.listeners.isEmpty() && root.callbacks.draws.isEmpty() && Context.prefs.listeners.isEmpty();
        // Binding after the first home frame must pick up its existing value.
        PhoneLayoutTest late=new PhoneLayoutTest();
        late.locate.show=late.directions.show=late.compass.show=false;
        late.root.add(0x7f0b05f3,0,0,400,860).add(15,0,0,400,860);
        late.home();
        ControlsState lateState=new ControlsState();
        BottomSearch.bindControls(late.root,lateState);
        assert lateState.stacked && lateState.writes==1;
        BottomSearch.state(late.root,false);
        assert !lateState.stacked;
        assert late.root.listeners.isEmpty() && late.root.callbacks.draws.isEmpty() && Context.prefs.listeners.isEmpty();
    }
    public static void main(String[] args){
        Context context=new Context();
        assert BottomSearch.searchToggle(context).checked && BottomSearch.stackToggle(context).checked;
        BottomSearch.stackToggle(context).setChecked(false);
        assert BottomSearch.searchToggle(context).checked && !BottomSearch.stackToggle(context).checked;
        BottomSearch.stackToggle(context).setChecked(true);
        BottomSearch.searchToggle(context).setChecked(false);
        assert !BottomSearch.searchToggle(context).checked && BottomSearch.stackToggle(context).checked;
        BottomSearch.searchToggle(context).setChecked(true);
        assert "Bottom search bar, Stack map buttons".equals(BottomSearch.sectionSummary("ui",null));
        assert "Bottom search bar, Stack map buttons, Black theme".equals(BottomSearch.sectionSummary("ui","Black theme"));
        assert "Proxy".equals(BottomSearch.sectionSummary("misc","Proxy"));
        assert BottomSearch.sectionSummary("hide",null)==null;
        new PhoneLayoutTest().run();
        feedback();
        modern();
        System.out.println("Passed phone, wide display, nested taps, editor, IME, results, sheet, independent switches, lifecycle, legacy stack, Compose state and padding");
    }
}

class View {
    interface OnAttachStateChangeListener {void onViewAttachedToWindow(View v);void onViewDetachedFromWindow(View v);}
    boolean attached=true,show=true,edit;
    int id,x,y,w,h;float translation;
    View parent,focus;
    Context context=new Context();
    View getParent(){return parent;}
    int getLeft(){return x;}int getRight(){return x+w;}
    int getMeasuredWidth(){return w;}int getMeasuredHeight(){return h;}
    static final int VISIBLE=0, INVISIBLE=4, GONE=8;
    int getVisibility(){return show?VISIBLE:GONE;}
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
    int leftPad,topPad,rightPad,bottomPad,paddingWrites;
    int getPaddingTop(){return topPad;}int getPaddingBottom(){return bottomPad;}
    int getPaddingLeft(){return leftPad;}int getPaddingRight(){return rightPad;}
    void setPadding(int l,int t,int r,int b){
        paddingWrites++;
        leftPad=l; topPad=t; rightPad=r; bottomPad=b;
    }
    void getLocationInWindow(int[] p){p[0]=p[1]=0;for(View a=this;a!=null;a=a.parent){p[1]+=Math.round(a.getY());p[0]+=a.x;}}
    WindowInsets getRootWindowInsets(){return insets;}
    Context getContext(){return parent==null?context:parent.getContext();}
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
    View hit(int px,int py){
        for(int i=children.size()-1;i>=0;i--){
            View v=children.get(i);
            if(!v.isShown() || v.id==0x7f0b04ae) continue;
            if(px<v.x || px>=v.x+v.w || py<v.getY() || py>=v.getY()+v.h) continue;
            if(v instanceof ViewGroup child && child.getChildCount()>0){
                View target=child.hit(px-v.x,py-Math.round(v.getY()));
                if(target!=null)return target;
            } else return v;
        }
        return null;
    }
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
    Set<OnSharedPreferenceChangeListener>listeners=new HashSet<>(); Map<String,Boolean> values=new HashMap<>();
    void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){listeners.add(l);}
    void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){listeners.remove(l);}
    boolean getBoolean(String k,boolean d){return values.getOrDefault(k,d);}
    SharedPreferences edit(){return this;}
    SharedPreferences putBoolean(String k,boolean v){values.put(k,v);for(var l:listeners)l.onSharedPreferenceChanged(this,k);return this;}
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
    void setText(String t){}void setTextSize(int s){}void setGravity(int g){}
    void setSwitchPadding(int v){}void setMinHeight(int h){}void setTextColor(int c){}
}
