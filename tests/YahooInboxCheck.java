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
    static final String PREFIX = "Lcom/yahoo/mail/flux/modules/";
    static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
    static MethodReference call(List<Instruction> code, int i) {
        return (MethodReference)((ReferenceInstruction)code.get(i)).getReference();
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
            "emaillist/selectors/" + (split ? "b" : "a") + ";->a", "ads"
        );
        var apk = DexFileFactory.loadDexContainer(new File(args[1]), Opcodes.getDefault());
        Set<String> seen = new HashSet<>();
        for (var name : apk.getDexEntryNames()) {
            for (var cls : apk.getEntry(name).getDexFile().getClasses()) {
                if (!cls.getType().startsWith(PREFIX)) continue;
                String owner = cls.getType().substring(PREFIX.length());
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
                        case "ads" -> check(call(c,0).getDefiningClass().equals("Ljava/util/Collections;")
                            && call(c,0).getName().equals("emptyList") && c.get(1).getOpcode()==MOVE_RESULT_OBJECT
                            && c.get(2).getOpcode()==RETURN_OBJECT, label);
                    }
                }
            }
        }
        check(seen.size()==4, "Incomplete: " + seen);
        System.out.println("Yahoo " + args[0] + " passed " + seen);
    }
}
