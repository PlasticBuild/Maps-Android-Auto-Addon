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
    static class Page { List<Row> rows=new ArrayList<>(); }
    static class Row { String title; List<String> texts; Action action; }
    static class Action { boolean enabled; }
    Page content(String q){Page p=new Page(); Row r=new Row(); r.title=q.isEmpty()?"Recent":"Result";p.rows.add(r);return p;}
    void performContentAction(Action a){}
 }
 static class Session { NativeKeyboard keyboard;boolean moreCategories;NativeCarContent renderer=new NativeCarContent(); }
 static class CarProtocol {
    static boolean basic(String s,int i,Parcel d,Parcel r){return false;}
    static Bundle contentRow(String t,List<String> lines,IBinder b,boolean e){return new Bundle(t,(Binder)b,null);}
    static Bundle searchTemplate(String q,String h,Binder b,List<Bundle> rows){return new Bundle(q,b,rows);}
    static void complete(IBinder b,Object o,Exception e){throw new AssertionError(e);}
 }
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
    for(String name:List.of("Parking","Restaurants","Hotels","Gas stations","Coffee","EV charging","Rest areas")){
        NativeKeyboard k=s.keyboard=new NativeKeyboard();
        Bundle first=service.searchTemplateOrMap(s,k);
        assert first.rows.get(4).label.equals("Recent");
        Binder stale=first.rows.get(0).listener;
        first.rows.get(3).listener.tap();stale.tap();assert k.count==0;
        Bundle more=service.searchTemplateOrMap(s,k);
        assert more.rows.size()==5;
        more.rows.get(4).listener.tap();assert !s.moreCategories;
        Parcel p=new Parcel();p.q="test";first.listener.onTransact(2,p,null,0);
        stale.tap();assert k.count==0 && k.q.equals("test");
        Bundle typed=service.searchTemplateOrMap(s,k);
        assert typed.rows.size()==1 && typed.rows.get(0).label.equals("Result");
        p.q="";typed.listener.onTransact(2,p,null,0);
        Bundle page=service.searchTemplateOrMap(s,k);
        if(page.rows.stream().noneMatch(r->name.equals(r.label))){
            page.rows.get(3).listener.tap();page=service.searchTemplateOrMap(s,k);
        }
        Binder pick=page.rows.stream().filter(r->name.equals(r.label)).findFirst().get().listener;
        pick.tap();pick.tap();assert k.count==1 && name.equals(k.sent) && s.keyboard==null;
        s.keyboard=new NativeKeyboard();pick.tap();assert s.keyboard.count==0;
    }
    System.out.println("All seven categories, recents, typing, clearing and stale taps passed");
 }
}
''')
    subprocess.run(['java','-jar',sys.argv[1],'-17',str(f)],check=True)
    subprocess.run(['java','-ea','-cp',tmp,'Search'],check=True)
