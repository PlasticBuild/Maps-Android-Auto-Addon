// SPDX-License-Identifier: GPL-3.0
// Run with JDK 21: java -cp morphe-desktop-all.jar tests/YahooInboxCheck.java 2005680 patched.apk [inherit|folder|previous|next]
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import java.io.File;
import java.util.*;
import static com.android.tools.smali.dexlib2.Opcode.*;

class YahooInboxCheck {
    // Golden sites in each known build, independent of the patch's dynamic matching.
    static final String FLUX = "Lcom/yahoo/mail/flux/";
    static final String PREFIX = FLUX + "modules/";
    static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
    static MethodReference call(List<Instruction> code, int i) {
        return (MethodReference)((ReferenceInstruction)code.get(i)).getReference();
    }
    static int target(List<Instruction> code, int index) {
        int distance = ((OffsetInstruction)code.get(index)).getCodeOffset();
        check(distance > 0, "Expected forward jump");
        while (distance > 0) distance -= code.get(index++).getCodeUnits();
        check(distance == 0, "Invalid branch destination");
        return index;
    }
    static int reg(List<Instruction> c, int i) {
        return ((OneRegisterInstruction)c.get(i)).getRegisterA();
    }
    static String field(List<Instruction> c, int i) {
        return ((FieldReference)((ReferenceInstruction)c.get(i)).getReference()).getName();
    }
    static void checkTool(List<Instruction> code, int i, String owner, String name) {
        check(call(code,i).getDefiningClass().equals("Lorg/ungoogled/addon/yahoo/" + owner + ";")
                && call(code,i).getName().equals(name), "Missing " + owner + "." + name);
    }
    public static void main(String[] args) throws Exception {
        if ((args.length != 2 && args.length != 3) || !Set.of("2005680", "2005690").contains(args[0]))
            throw new IllegalArgumentException("Expected build code, patched APK and optional navigation choice");
        String choice = args.length == 3 ? args[2] : "inherit";
        Integer expected = Map.of("inherit", -1, "folder", 0, "previous", 1, "next", 2).get(choice);
        check(expected != null, "Unknown navigation choice " + choice);
        boolean split = args[0].equals("2005690");
        String toolbar = "coremail/uimodel/";
        String plus = PREFIX + "coremail/contextualstates/" + (split ? "sh;" : "ah;");
        Map<String, String> cases = new HashMap<>(Map.of(
            toolbar + (split ? "z" : "v") + ";->a", "direct",
            toolbar + "EmailListTopAppBarComposableUiModel;->getPropsFromState", "factory",
            "emaillist/composables/" + (split ? "EmailListComposableUiModel;->getPropsFromState" : "f7;->g"), "gift",
            "emaillist/selectors/" + (split ? "b" : "a") + ";->a", "ads",
            "sidebarcompose/uimodel/" + (split ? "c" : "d") + ";->invoke", "menu",
            "sidebarcompose/uimodel/SidebarComposableUiModel;->getPropsFromState", "classic",
            "deals/contextualstates/" + (split ? "a0" : "d0") + ";->k2", "deals",
            "emaillist/composables/EmailListComposableUiModel;->" + (split ? "F4" : "G4"), "navigation",
            "state/l;->" + (split ? "w1" : "x1"), "planner"
        ));
        cases.put("apiclients/" + (split ? "x0" : "y0") + ";->b", "self");
        cases.put("emaillist/" + (split ? "k1" : "j0") + ";->y", "domains");
        cases.put("store/i;-><init>", "store");
        cases.put("mailcompose/appscenarios/a$a;->s", "sent");
        cases.put("ui/activities/MailPlusPlusActivity;->onCreate", "menuTab");
        if (!split) cases.put("ui/activities/BasicActivity;->onCreate", "basicTab");
        Set<String> requiredRuntime = new HashSet<>(List.of("MailTools", "DomainFilter", "SelfMail",
                "Reminders", "ReminderQueue", "ReplyTarget", "ReminderReceiver"));
        var apk = DexFileFactory.loadDexContainer(new File(args[1]), Opcodes.getDefault());
        Set<String> seen = new HashSet<>();
        for (var name : apk.getDexEntryNames()) {
            for (var cls : apk.getEntry(name).getDexFile().getClasses()) {
                String type = cls.getType();
                if (type.startsWith("Lorg/ungoogled/addon/yahoo/"))
                    requiredRuntime.remove(type.substring(type.lastIndexOf('/')+1, type.length()-1));
                check(!type.startsWith("Lorg/ungoogled/addon/androidauto/"), "Maps extension in Yahoo");
                if (!type.startsWith(FLUX) && !type.startsWith("Lcom/yahoo/mail/ui/activities/")) continue;
                String owner = type.substring(type.startsWith(PREFIX) ? PREFIX.length() :
                        type.startsWith(FLUX) ? FLUX.length() : "Lcom/yahoo/mail/".length());
                for (var m : cls.getMethods()) {
                    String label = cases.get(owner + "->" + m.getName());
                    if (label == null) continue;
                    if (label.equals("self") && !m.getParameterTypes().toString().equals("[Ljava/util/Set;, Z]")) continue;
                    if (label.equals("domains") && !m.getReturnType().equals("Ljava/util/ArrayList;")) continue;
                    if (label.endsWith("Tab") && m.getParameterTypes().size()!=1) continue;
                    check(seen.add(label), "Duplicate " + label);
                    List<Instruction> c = new ArrayList<>();
                    m.getImplementation().getInstructions().forEach(c::add);
                    switch (label) {
                        case "menuTab", "basicTab" -> {
                            int i = label.equals("basicTab") ? 76 : split ? 20 : 7;
                            checkTool(c,i,"MailTools","attach");
                            check(c.get(i+1).getOpcode()==RETURN_VOID, label);
                        }
                        case "self" -> {
                            checkTool(c,0,"SelfMail","query");
                            check(((FiveRegisterInstruction)c.get(0)).getRegisterC()==9 &&
                                c.get(1).getOpcode()==MOVE_RESULT_OBJECT && c.get(2).getOpcode()==IF_EQZ &&
                                target(c,2)==4 && c.get(3).getOpcode()==RETURN_OBJECT &&
                                call(c,4).getName().equals("isEmpty"), "Search fallthrough");
                        }
                        case "domains" -> {
                            checkTool(c,172,"DomainFilter","filter");
                            check(c.get(170).getOpcode()==MOVE_OBJECT_FROM16 &&
                                ((TwoRegisterInstruction)c.get(170)).getRegisterB()==41 &&
                                c.get(173).getOpcode()==MOVE_RESULT_OBJECT && reg(c,173)==0 &&
                                c.get(174).getOpcode()==NEW_INSTANCE, "Folder list");
                        }
                        case "store" -> {
                            checkTool(c,31,"ReplyTarget","attach");
                            check(c.get(32).getOpcode()==RETURN_VOID, label);
                        }
                        case "sent" -> {
                            checkTool(c,501,"ReplyTarget","sent");
                            check(call(c,499).getDefiningClass().endsWith("/SendMessageResultActionPayload;") &&
                                ((TwoRegisterInstruction)c.get(500)).getRegisterB()==42 &&
                                c.get(502).getOpcode()==RETURN_OBJECT && reg(c,502)==2, "Send result changed");
                        }
                        case "direct" -> {
                            check(call(c,42).getDefiningClass().equals(plus) && c.get(43).getOpcode()==NOP, label);
                            for (int i : new int[]{51,58,65})
                                check(call(c,i).getName().equals("add"), "Lost another toolbar action");
                        }
                        case "factory" -> check(call(c,432).getReturnType().equals(plus)
                            && c.get(434).getOpcode()==IF_EQZ && c.get(435).getOpcode()==NOP, label);
                        case "gift" -> {
                            int i = split ? 1160 : 56;
                            check(c.get(i).getOpcode()==NOP, label);
                            check(split ? c.get(i+1).getOpcode()==GOTO : c.get(i+1).getOpcode()==RETURN_OBJECT,
                                "Expected no-banner path");
                        }
                        case "menu" -> {
                            // Original "no offer" and new free-user paths both reach Settings.
                            check(c.get(3).getOpcode()==IF_EQZ && target(c,3)==14, "Original skip");
                            check(c.get(11).getOpcode()==IF_NEZ && reg(c,11)==3 && target(c,11)==13, "Keep Plus");
                            check(c.get(12).getOpcode()==IF_EQZ && reg(c,12)==4 && target(c,12)==14, "Skip Upgrade");
                            for (int i : new int[]{13,17,19})
                                check(call(c,i).getName().equals("add"), "Lost plan, Settings or Notifications");
                        }
                        case "classic" -> {
                            // Both sidebar builds pass showGiftGuidesBanner as p11 (v5 + 11).
                            check(call(c,155).getDefiningClass().equals(PREFIX + "wishlist/giftguides/t;") &&
                                call(c,155).getReturnType().equals("Z") && c.get(156).getOpcode()==CONST_16 &&
                                reg(c,156)==16 && ((NarrowLiteralInstruction)c.get(156)).getNarrowLiteral()==0,
                                "Sidebar holiday guide still enabled");
                            check(c.get(157).getOpcode()==MOVE_OBJECT_FROM16 &&
                                call(c,158).getReturnType().equals("Ljava/util/Map;") &&
                                call(c,248).getDefiningClass().equals(PREFIX + "sidebarcompose/uimodel/SidebarComposableUiModel$a;") &&
                                ((RegisterRangeInstruction)c.get(248)).getStartRegister()==5,
                                "Unexpected sidebar properties");
                            for (int i : new int[]{301,417})
                                check(c.get(i).getOpcode()==NOP, "Classic Upgrade still inserted");
                            for (int i : new int[]{split ? 292 : 296,412})
                                check(call(c,i).getName().equals("add"), "Lost manage plan");
                        }
                        case "planner" -> {
                            for (int i : new int[]{170,201,231,242}) {
                                check(c.get(i).getOpcode()==CONST_16 && reg(c,i)==2 &&
                                    ((NarrowLiteralInstruction)c.get(i)).getNarrowLiteral()==0, "Prompt " + i);
                                check(c.get(i+1).getOpcode()==IF_EQZ && reg(c,i+1)==2 &&
                                    target(c,i+1)==(split ? 424 : 461), "Expected normal skip path");
                            }
                            check(c.get(253).getOpcode()==MOVE_RESULT, "Unexpected reminder change");
                        }
                        case "deals" -> {
                            check(field(c,10).equals("DEAL_RECOMMENDATIONS") &&
                                c.get(16).getOpcode()==NOP && c.get(17).getOpcode()==GOTO_16 &&
                                target(c,17)==98 && c.get(98).getOpcode()==RETURN &&
                                reg(c,98)==reg(c,13) && ((NarrowLiteralInstruction)c.get(13)).getNarrowLiteral()==0,
                                "Expected no-card return");
                        }
                        case "navigation" -> {
                            int i = split ? 116 : 117;
                            check(c.get(i-2).getOpcode()==IF_EQ && target(c,i-2)==i+121,
                                "Expected unchanged list-size check");
                            check(call(c,i-1).getName().equals("j") && reg(c,i)==2, label);
                            if (expected < 0) check(c.get(i).getOpcode()==MOVE_RESULT, "Lost Yahoo default");
                            else check(c.get(i).getOpcode()==CONST_16 &&
                                ((NarrowLiteralInstruction)c.get(i)).getNarrowLiteral()==expected, choice);
                            check(field(c,i+1).equals("ReturnToFolder") && field(c,i+36).equals("ShowNext")
                                && field(c,i+84).equals("ShowPrevious"), "Lost a navigation branch");
                            check(target(c,i+5)==i+36 && target(c,i+39)==i+84, "Changed navigation targets");
                        }
                        case "ads" -> check(call(c,0).getDefiningClass().equals("Ljava/util/Collections;")
                            && call(c,0).getName().equals("emptyList") && c.get(1).getOpcode()==MOVE_RESULT_OBJECT
                            && c.get(2).getOpcode()==RETURN_OBJECT, label);
                    }
                }
            }
        }
        check(requiredRuntime.isEmpty(), "Missing runtime classes " + requiredRuntime);
        check(seen.size()==cases.size(), "Incomplete: " + seen);
        System.out.println("Yahoo " + args[0] + " (" + choice + ") passed " + seen);
    }
}
