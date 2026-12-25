package org.ungoogled.addon.alerts;
import android.widget.*;
public final class Probe {
 private static volatile boolean seen, hazard, policeCheck;
 private static volatile int mode, pref, eligible;
 public static void guidance(){seen=true;}
 public static void screen(boolean car,boolean allowed){mode=car?(allowed?2:3):1;}
 public static void police(boolean allowed){policeCheck=true;eligible=allowed?1:2;}
 public static void item(Enum<?> type,boolean enabled){
    pref=enabled?1:2;
    if(type==null)return;
    switch(type.name()){
      case "INCIDENT_CRASH": case "INCIDENT_CONSTRUCTION": case "INCIDENT_LANE_CLOSURE":
      case "INCIDENT_STALLED_VEHICLE": case "INCIDENT_OBJECT_ON_ROAD": case "INCIDENT_FLOOD":
      case "INCIDENT_POLICE_PRESENCE": case "INCIDENT_MOBILE_SPEED_CAMERA": hazard=true;
    }
 }
 private static String state(int v){return v==0?"unseen":v==1?"on":"off";}
 public static void row(LinearLayout body){
    TextView t=new TextView(body.getContext());
    t.setTextSize(15);t.setPadding(32,24,32,24);
    t.setText("Native alerts · since app start\nGuidance callback: "+(seen?"yes":"unseen")+
        "\nLast display check: "+new String[]{"unseen","phone","car enabled","car blocked"}[mode]+
        "\nIncident preference: "+state(pref)+"\nSelected hazard types seen: "+(hazard?"yes":"none observed")+
        "\nPolice/camera eligibility: "+state(eligible));
    body.addView(t);
 }
}
