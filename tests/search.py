"""Test the service's actual search methods with fake host callbacks and a local editor."""
from pathlib import Path
import subprocess, sys, tempfile
src=next(Path('src').rglob('NativeCarService.java')).read_text()
def block(a,b):
    return src[src.index(a):src.index(b,src.index(a))]
with tempfile.TemporaryDirectory() as tmp:
    f=Path(tmp)/'Search.java'
    f.write_text('''
import java.util.*;
class Search {
 interface IBinder {}
 static class RemoteException extends Exception {private static final long serialVersionUID=1L;}
 static class Parcel { String q; IBinder readStrongBinder(){return null;} String readString(){return q;} }
 static class Binder implements IBinder {
    protected boolean onTransact(int code,Parcel d,Parcel r,int flags){return false;}
    void tap(){assert onTransact(2,new Parcel(),null,0);}
 }
 record Bundle(String label,Binder listener,List<Bundle> rows){}
 static class NativeKeyboard {
    String q="",sent; int count;
    String text(){return q;}
    String hint(){return "";}
    void replace(String s){q=s;}
    void submit(String s){sent=s;count++;}
    void close(){}
 }
 static class NativeCarContent {
    boolean visible;
    boolean showingShortcuts(){return visible;}
    void clearShortcuts(){visible=false;}
    static class Page { List<Row> rows=new ArrayList<>(); }
    static class Row { String title; List<String> texts; Action action; }
    static class Action { boolean enabled; }
    Page content(String q){Page p=new Page(); Row r=new Row(); r.title=q.isEmpty()?"Recent":"Result";p.rows.add(r);return p;}
    void performContentAction(Action a){}
 }
 static class Session { NativeKeyboard keyboard;boolean closed,categories;NativeCarContent renderer=new NativeCarContent(); }
 static class CarProtocol {
    static Binder park,more;
    static void shortcuts(Bundle w,Binder a,Binder b){park=a;more=b;}
    static Bundle grid(List<Bundle> rows){return new Bundle("Grid",null,rows);}
    static Bundle category(int i,String title,Binder b){return new Bundle(title,b,null);}
    static boolean basic(String s,int i,Parcel d,Parcel r){return false;}
    static Bundle contentRow(String t,List<String> lines,IBinder b,boolean e){return new Bundle(t,(Binder)b,null);}
    static Bundle searchTemplate(String q,String h,Binder b,List<Bundle> rows){return new Bundle(q,b,rows);}
    static void complete(IBinder b,Object o,Exception e){throw new AssertionError(e);}
 }
 Session active;
 interface Action {void run() throws Exception;}
 void dispatch(Session s,IBinder b,boolean r,Action a)throws Exception{a.run();}
 void requireSession(Session s){}
 void recoverSearch(Session s,Exception e){throw new AssertionError(e);}
 Bundle nativeTemplate(Session s){return null;}
 void invalidate(Session s){}
 void refreshGuidance(Session s){}
''' +block('    private void clearKeyboard','    private void invalidate')+block('    private Bundle searchTemplateOrMap','    private final class SurfaceBinder')+'''
 public static void main(String[] args)throws Exception{
    Search service=new Search();Session s=new Session();
    service.active=s;
    for(int i=0;i<TERMS.length;i++){
        NativeKeyboard k=s.keyboard=new NativeKeyboard();
        Bundle first=service.searchTemplateOrMap(s,k);
        assert first.rows.size()==1 && first.rows.get(0).label.equals("Recent");
        Binder stale=CarProtocol.park;
        Parcel p=new Parcel();p.q="test";first.listener.onTransact(2,p,null,0);
        stale.tap();assert k.count==0 && k.q.equals("test");
        Bundle typed=service.searchTemplateOrMap(s,k);
        assert typed.rows.size()==1 && typed.rows.get(0).label.equals("Result");
        p.q="";typed.listener.onTransact(2,p,null,0);
        service.searchTemplateOrMap(s,k);
        Binder pick=CarProtocol.park;
        if(i!=0){
            CarProtocol.more.tap();assert s.categories;
            stale.tap();assert k.count==0;
            Bundle grid=service.searchTemplateOrMap(s,k);
            assert grid.rows.size()==7;
            pick=grid.rows.get(i).listener;
        }
        pick.tap();pick.tap();
        assert k.count==1 && TERMS[i].equals(k.sent) && s.keyboard==null;
        s.keyboard=new NativeKeyboard();pick.tap();assert s.keyboard.count==0;
    }
    System.out.println("All seven categories, recents, typing, clearing and stale taps passed");
 }
}
''')
    subprocess.run(['java','-jar',sys.argv[1],'-17',str(f)],check=True)
    subprocess.run(['java','-ea','-cp',tmp,'Search'],check=True)
