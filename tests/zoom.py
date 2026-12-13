"""Exercise the renderer's actual scheduling methods against a fake main queue and car."""
import pathlib, subprocess, sys, tempfile
src = pathlib.Path('src/main/java/org/ungoogled/addon/androidauto/ProjectionRenderer.java').read_text()
methods = src[src.index('    private int zoomRemaining'):src.index('    public void create(')]
for action in ['click','scale','scroll','back']:
    assert src.split('public void '+action+'(',1)[1].split('{',1)[1].strip().startswith('cancelZoom();')
with tempfile.TemporaryDirectory() as tmp:
    f=pathlib.Path(tmp)/'Test.java'
    f.write_text('''
class Test {
    static int selected=2, count;
    static long now;
    static long uptimeMillis(){return now;}
    static class CarSettings { static int zoom(Object service){return selected;} }
    static class CarZoom { static boolean press(Object v,int n){count+=Integer.signum(n);return true;} }
    Test main=this,surface=this,service=this;
    boolean hostedNavigation,closed,failed;
    Runnable task;
    void postDelayed(Runnable r,long delay){task=r;}
    void removeCallbacks(Runnable r){if(task==r)task=null;}
    boolean isValid(){return true;}
    Object decor(){return this;}
    void reportRoutePreview(){}
    void tick(){Runnable r=task;task=null;if(r!=null)r.run();}
''' + methods.replace('android.os.SystemClock.', '').replace('android.util.Log.w("MapsNativeCar", "Starting zoom unavailable", error);','throw new AssertionError(error);') + '''
    public static void main(String[] args){
        Test t=new Test();
        t.hostedNavigation(true);t.tick();t.hostedNavigation(true);t.tick();t.tick();
        assert count==2 && t.task==null;
        t.hostedNavigation(false);t.hostedNavigation(true);t.tick();t.cancelZoom();t.tick();
        assert count==3 && t.task==null;
        selected=-2;t.hostedNavigation(false);t.hostedNavigation(true);t.tick();t.tick();
        assert count==1 && t.task==null;
        selected=0;t.hostedNavigation(false);t.hostedNavigation(true);assert t.task==null;
        selected=2;t.hostedNavigation(false);t.hostedNavigation(true);t.hostedNavigation(false);t.tick();
        assert count==1;
        t.hostedNavigation(true);t.surface=null;t.tick();assert t.task!=null;
        now=9000;t.tick();assert t.task==null && count==1;
        System.out.println("Zoom scheduling tests passed");
    }
}
''')
    subprocess.run(['java','-jar',sys.argv[1],'-17',str(f)],check=True)
    subprocess.run(['java','-ea','-cp',tmp,'Test'],check=True)

# Exercise the production view matching with a miniature decor tree.
with tempfile.TemporaryDirectory() as tmp:
    car=pathlib.Path('src/main/java/org/ungoogled/addon/androidauto/CarZoom.java').read_text()
    f=pathlib.Path(tmp)/'Views.java'
    f.write_text('''package org.ungoogled.ui;
class View {
    static final int GONE=8;
    int visibility, clicks, id;
    View findViewById(int i){return id==i?this:null;}
    boolean isAttachedToWindow(){return true;}
    boolean isShown(){return visibility==0;}
    boolean isEnabled(){return true;}
    boolean hasOnClickListeners(){return true;}
    int getWidth(){return 42;}
    int getHeight(){return 42;}
    Object getParent(){return null;}
    float getAlpha(){return 1;}
    boolean performClick(){clicks++;return true;}
    void setVisibility(int v){visibility=v;}
}
class TextView extends View {
    String text;
    TextView(String t){text=t;}
    String getText(){return text;}
}
class ViewGroup extends View {
    View[] children;
    int getChildCount(){return children.length;}
    View getChildAt(int n){return children[n];}
    View findViewById(int i){for(View c:children)if(c.id==i)return c;return null;}
}
class Shapes {static class ClipColumn extends ViewGroup {}}
''' + car[car.index('final class CarZoom'):] + '''
class Views {
    public static void main(String[] args){
        ViewGroup root=new ViewGroup(), tiles=new Shapes.ClipColumn(), other=new ViewGroup();
        View power=new View(), reset=new TextView(""), plus=new TextView("+"), minus=new TextView("−");
        tiles.children=new View[]{power,reset,plus,minus};
        other.children=new View[]{new TextView(""),new TextView("+"),new TextView("−")};
        View in=new View(), out=new View(); in.id=0x7f0b05ef;out.id=0x7f0b05f1;
        root.children=new View[]{tiles,other,in,out};
        CarZoom.suppressDuplicates(root);CarZoom.suppressDuplicates(root);
        assert reset.visibility==8 && plus.visibility==8 && minus.visibility==8;
        assert other.children[1].visibility==0 && power.visibility==0;
        assert CarZoom.press(root,2) && CarZoom.press(root,-1);
        assert in.clicks==1 && out.clicks==1;
        in.visibility=8;assert !CarZoom.press(root,1) && in.clicks==1;
        System.out.println("Car view selection tests passed");
    }
}
''')
    subprocess.run(['java','-jar',sys.argv[1],'-17','-d',tmp,str(f)],check=True)
    subprocess.run(['java','-ea','-cp',tmp,'org.ungoogled.ui.Views'],check=True)
