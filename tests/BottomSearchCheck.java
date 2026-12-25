// SPDX-License-Identifier: GPL-3.0
// Compile with ECJ -17 and morphe-desktop-all.jar on the classpath.
// BottomSearchCheck maps.apk [absent]
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import java.io.File;
import java.util.*;
import static com.android.tools.smali.dexlib2.Opcode.*;

class BottomSearchCheck {
    private static final String PHONE = "Lorg/ungoogled/addon/phone/";
    private static final String RUNTIME = PHONE + "BottomSearch;";
    private static final String STATE = RUNTIME + "->state(Landroid/view/ViewGroup;Z)V";
    private static final String ROW = RUNTIME + "->row(Landroid/widget/LinearLayout;)V";
    private static final String NATIVE_Y = RUNTIME + "->nativeTranslationY(Landroid/view/View;)F";
    private static final String BOUNDS = "Lobh;->b(Landroid/view/View;)Landroid/graphics/Rect;";
    private static final String HEADER = "Lnyq;->c(Loba;Z)I";
    private static final String TRANSITION = "Lnej;->a(Lndt;Ljava/util/List;Lndx;ZZ)V";
    private static final String MAIN = "Lcom/google/android/apps/gmm/base/layout/MainLayout;";
    private static final String OWNER = MAIN + "->aG:Ljava/lang/ref/WeakReference;";
    private static final String SETTINGS = "Lorg/ungoogled/ui/CustomizationActivity;";
    private static final String PAGE = SETTINGS + "->buildMainPage(Landroid/widget/LinearLayout;)V";

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static boolean registers(Instruction instruction, int a, int b) {
        return instruction instanceof TwoRegisterInstruction pair
                && pair.getRegisterA() == a && pair.getRegisterB() == b;
    }

    private static String ref(Instruction instruction) {
        return instruction instanceof ReferenceInstruction r ? r.getReference().toString() : "";
    }

    private static void checkRead(List<Instruction> code, int index, int receiver, int result, boolean enabled) {
        Instruction call = code.get(index);
        String type = receiver == 5 ? "Landroid/view/View;" : "Landroid/view/ViewGroup;";
        require(call.getOpcode() == (enabled ? INVOKE_STATIC : INVOKE_VIRTUAL)
                && ref(call).equals(enabled ? NATIVE_Y : type + "->getTranslationY()F")
                && call instanceof FiveRegisterInstruction args && args.getRegisterCount() == 1
                && args.getRegisterC() == receiver, "Unexpected header measurement at " + index);
        require(code.get(index + 1).getOpcode() == MOVE_RESULT
                && ((OneRegisterInstruction) code.get(index + 1)).getRegisterA() == result,
                "Changed native header result at " + index);
    }

    // Maps 26.44.06.1006895251 saves a WeakReference to the screen state. v12 is
    // overwritten immediately afterwards, so the hook may only reuse that register.
    private static void transition(List<Instruction> code, boolean enabled) {
        int hits = 0;
        for (int i = 0; i < code.size(); i++) {
            Instruction put = code.get(i);
            if (put.getOpcode() != IPUT_OBJECT || !ref(put).equals(OWNER)) continue;
            hits++;
            require(registers(put, 12, 13), "Unexpected MainLayout state write registers");
            if (enabled) {
                Instruction field = code.get(i + 1), test = code.get(i + 2), call = code.get(i + 3);
                require(field.getOpcode() == IGET_OBJECT && registers(field, 12, 11)
                        && ref(field).equals("Lndt;->b:Lnxl;"), "Wrong state owner");
                require(test.getOpcode() == INSTANCE_OF && registers(test, 12, 12)
                        && ref(test).equals("Lafxp;"), "Missing HomeFragment guard");
                require(call.getOpcode() == INVOKE_STATIC && ref(call).equals(STATE)
                        && call instanceof FiveRegisterInstruction args && args.getRegisterCount() == 2
                        && args.getRegisterC() == 13 && args.getRegisterD() == 12, "Wrong phone hook");
            }
            Instruction next = code.get(i + (enabled ? 4 : 1));
            require(next.getOpcode() == MOVE_OBJECT && next instanceof TwoRegisterInstruction move
                    && move.getRegisterA() == 12, "Hook changed the native continuation");
        }
        require(hits == 1, "Expected one MainLayout state write");
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1 && !(args.length == 2 && args[1].equals("absent")))
            throw new IllegalArgumentException("Expected Maps APK and optional absent flag");
        boolean enabled = args.length == 1;
        var apk = DexFileFactory.loadDexContainer(new File(args[0]), Opcodes.getDefault());
        int transitions = 0, settings = 0, pages = 0, hooks = 0, rows = 0, guards = 0, measured = 0;
        Set<String> entryPoints = new HashSet<>();
        for (var name : apk.getDexEntryNames()) {
            var dex = apk.getEntry(name).getDexFile();
            boolean phone = dex.getTypeReferences().stream().anyMatch(t -> t.getType().startsWith(PHONE));
            require(enabled || !phone, "Unselected phone extension present in " + name);
            for (var cls : dex.getClasses()) {
                String type = cls.getType();
                if (type.equals(SETTINGS)) settings++;
                if (!phone && !type.equals("Lnej;") && !type.equals(SETTINGS)
                        && !type.equals("Lobh;") && !type.equals("Lnyq;")) continue;
                for (var method : cls.getMethods()) {
                    var body = method.getImplementation();
                    if (body == null) continue;
                    String caller = method.toString();
                    if (caller.equals(TRANSITION)) {
                        transitions++;
                        require(body.getRegisterCount() == 16, "Unexpected transition register count");
                        List<Instruction> code = new ArrayList<>();
                        body.getInstructions().forEach(code::add);
                        transition(code, enabled);
                    }
                    if (caller.equals(BOUNDS) || caller.equals(HEADER)) {
                        List<Instruction> code = new ArrayList<>();
                        body.getInstructions().forEach(code::add);
                        if (caller.equals(BOUNDS)) {
                            checkRead(code, 9, 5, 3, enabled);
                            checkRead(code, 17, 5, 5, enabled);
                        } else checkRead(code, 5, 1, 1, enabled);
                        measured++;
                    }
                    if (caller.equals(PAGE)) pages++;
                    if (caller.equals(STATE) || caller.equals(ROW) || caller.equals(NATIVE_Y)) {
                        require((method.getAccessFlags() & 9) == 9, "Expected public static " + caller);
                        require(entryPoints.add(caller), "Duplicate " + caller);
                    }
                    if (!phone) continue;
                    for (Instruction ins : body.getInstructions()) {
                        if (!(ins instanceof ReferenceInstruction r)) continue;
                        var target = r.getReference();
                        if (type.startsWith(PHONE)) {
                            String text = target.toString();
                            require(!text.contains("/androidauto/") && !text.contains("/car/"),
                                    "Phone code references car code: " + text);
                        } else if (target instanceof MethodReference m && m.getDefiningClass().startsWith(PHONE)) {
                            // No other caller, including any obfuscated car class, may enter this extension.
                            if (caller.equals(TRANSITION) && m.toString().equals(STATE)) hooks++;
                            else if ((caller.equals(BOUNDS) || caller.equals(HEADER)) &&
                                    m.toString().equals(NATIVE_Y)) guards++;
                            else if (caller.equals(PAGE) && m.toString().equals(ROW)) {
                                require(ins.getOpcode() == INVOKE_STATIC_RANGE
                                        && ins instanceof RegisterRangeInstruction range
                                        && range.getRegisterCount() == 1
                                        && range.getStartRegister() == body.getRegisterCount() - 1,
                                        "Wrong customization row argument");
                                rows++;
                            } else throw new AssertionError("Unexpected phone hook in " + caller);
                        }
                    }
                }
            }
        }
        require(transitions == 1 && hooks == (enabled ? 1 : 0), "Missing or duplicate state hook");
        require(settings <= 1 && pages == settings && rows == (enabled ? settings : 0),
                "Missing or duplicate customization hook");
        require(measured == 2 && guards == (enabled ? 3 : 0), "Missing or duplicate header guards");
        require(!enabled || entryPoints.equals(Set.of(STATE, ROW, NATIVE_Y)), "Missing extension entry points");
        System.out.println("Bottom search " + (enabled ? "enabled" : "absent")
                + ", placement hooks=" + hooks + ", customization rows=" + rows + ", header guards=" + guards);
    }
}
