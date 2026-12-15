from pathlib import Path
import subprocess,tempfile,sys
with tempfile.TemporaryDirectory() as tmp:
    f=Path(tmp)/'Test.java'
    f.write_text('''
package org.ungoogled.addon.androidauto;
class Test {
    enum Property {TARGET,ZOOM,TILT}
    enum Mode {FOLLOWING,FREE,OVERVIEW}
    private Object x=new Object();
    static float zoom(Object source,float raw){
        return (Float)DynamicZoom.adjust(source,Property.ZOOM,raw);
    }
    public static void main(String[] args){
        Test camera=new Test();
        Object car=new Object();
        DynamicZoom.car(car);
        DynamicZoom.bind(car,camera);
        DynamicZoom.mode(car,Mode.FOLLOWING);
        DynamicZoom.navigation(true,2);
        for(float z:new float[]{16,15,13,14,15,16,17,18,15}){
            assert zoom(camera.x,z)==z+2;
            assert zoom(camera.x,z)==z+2;
            assert zoom(new Object(),z)==z;
            assert (Float)DynamicZoom.adjust(camera.x,Property.TILT,z)==z;
        }
        assert zoom(camera.x,20)==21;
        DynamicZoom.mode(car,Mode.OVERVIEW);
        assert zoom(camera.x,13)==13;
        DynamicZoom.mode(car,Mode.FOLLOWING);
        DynamicZoom.manual(camera,15f);
        assert zoom(camera.x,14)==14;
        DynamicZoom.manual(camera,null);
        assert zoom(camera.x,14)==16;
        DynamicZoom.offset=0;
        assert zoom(camera.x,14)==14;
        DynamicZoom.navigation(false,2);
        assert zoom(camera.x,14)==14;
        System.out.println("Camera offset, repeated reads, scope, cap, manual, reset and arrival passed");
    }
}
''')
    subprocess.run(['java','-jar',sys.argv[1],'-17','-d',tmp,str(next(Path('src').rglob('DynamicZoom.java'))),str(f)],check=True)
    subprocess.run(['java','-ea','-cp',tmp,'org.ungoogled.addon.androidauto.Test'],check=True)
