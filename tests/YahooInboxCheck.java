// SPDX-License-Identifier: GPL-3.0
// Run with JDK 21: java -cp morphe-desktop-all.jar tests/YahooInboxCheck.java 2005680 patched.apk
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.instruction.*;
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
    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !Set.of("2005680", "2005690").contains(args[0]))
            throw new IllegalArgumentException("Expected build code (2005680 or 2005690) and patched APK");
        boolean split = args[0].equals("2005690");
        String toolbar = "coremail/uimodel/";
        String plus = PREFIX + "coremail/contextualstates/" + (split ? "sh;" : "ah;");
        Map<String, String> cases = Map.of(
            toolbar + (split ? "z" : "v") + ";->a", "direct",
            toolbar + "EmailListTopAppBarComposableUiModel;->getPropsFromState", "factory",
            "emaillist/composables/" + (split ? "EmailListComposableUiModel;->getPropsFromState" : "f7;->g"), "gift",
            "emaillist/selectors/" + (split ? "b" : "a") + ";->a", "ads",
            "sidebarcompose/uimodel/" + (split ? "c" : "d") + ";->invoke", "menu",
            "sidebarcompose/uimodel/SidebarComposableUiModel;->getPropsFromState", "classic",
            "state/l;->" + (split ? "w1" : "x1"), "planner"
        );
        var apk = DexFileFactory.loadDexContainer(new File(args[1]), Opcodes.getDefault());
        Set<String> seen = new HashSet<>();
        for (var name : apk.getDexEntryNames()) {
            for (var cls : apk.getEntry(name).getDexFile().getClasses()) {
                String type = cls.getType();
                if (!type.startsWith(PREFIX) && !type.equals(FLUX + "state/l;")) continue;
                String owner = type.substring(type.startsWith(PREFIX) ? PREFIX.length() : FLUX.length());
                for (var m : cls.getMethods()) {
                    String label = cases.get(owner + "->" + m.getName());
                    if (label == null) continue;
                    check(seen.add(label), "Duplicate " + label);
                    List<Instruction> c = new ArrayList<>();
                    m.getImplementation().getInstructions().forEach(c::add);
                    switch (label) {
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
                        case "ads" -> check(call(c,0).getDefiningClass().equals("Ljava/util/Collections;")
                            && call(c,0).getName().equals("emptyList") && c.get(1).getOpcode()==MOVE_RESULT_OBJECT
                            && c.get(2).getOpcode()==RETURN_OBJECT, label);
                    }
                }
            }
        }
        check(seen.size()==cases.size(), "Incomplete: " + seen);
        System.out.println("Yahoo " + args[0] + " passed " + seen);
    }
}
