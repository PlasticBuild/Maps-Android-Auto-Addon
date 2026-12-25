// SPDX-License-Identifier: GPL-3.0
// Compile with ECJ -17 and morphe-desktop-all.jar on the classpath.
// BottomSearchCheck maps.apk [absent]
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.analysis.ClassPath;
import com.android.tools.smali.dexlib2.analysis.MethodAnalyzer;
import com.android.tools.smali.dexlib2.analysis.RegisterType;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import java.io.File;
import java.util.*;
import static com.android.tools.smali.dexlib2.Opcode.*;

class BottomSearchCheck {
    private static final String PHONE = "Lorg/ungoogled/addon/phone/";
    private static final String RUNTIME = PHONE + "BottomSearch;";
    private static final String STATE = RUNTIME + "->state(Landroid/view/ViewGroup;Z)V";
    private static final String ROW = RUNTIME + "->searchToggle(Landroid/content/Context;)Landroid/widget/Switch;";
    private static final String STACK = RUNTIME + "->stackToggle(Landroid/content/Context;)Landroid/widget/Switch;";
    private static final String SUMMARY = RUNTIME + "->sectionSummary(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;";
    private static final String NATIVE_Y = RUNTIME + "->nativeTranslationY(Landroid/view/View;)F";
    private static final String BOUNDS = "Lobh;->b(Landroid/view/View;)Landroid/graphics/Rect;";
    private static final String HEADER = "Lnyq;->c(Loba;Z)I";
    private static final String TRANSITION = "Lnej;->a(Lndt;Ljava/util/List;Lndx;ZZ)V";
    private static final String MAIN = "Lcom/google/android/apps/gmm/base/layout/MainLayout;";
    private static final String OWNER = MAIN + "->aG:Ljava/lang/ref/WeakReference;";
    private static final String BIND = RUNTIME + "->bindControls(Landroid/view/ViewGroup;Ljava/lang/Object;)V";
    private static final String PUBLISH = RUNTIME + "->publish(Ljava/lang/Object;Z)V";
    private static final String MODEL = "Lorb;->phoneStack:Ldzc;";
    private static final String INIT = "Lorb;-><init>(Landroid/app/Activity;Lbvgl;Lbvgl;Lbvgl;Lbvgl;Lbvgl;Lgfa;Lbvgl;Lbvgl;Lcqvj;)V";
    private static final String LAYOUT = MAIN + "->H()V";
    private static final String LAMBDA = "->a(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;";
    private static final String BOTTOM = "Lbxp;->a(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;";
    private static final String TOOLS = "Lkao;->t(Lorb;Ldxl;I)V";
    private record Slot(int index, int model, int composer, int flags) {}
    private static final Map<String, Slot> SLOTS = Map.of(
            "Lora;" + LAMBDA, new Slot(63, 0, 1, 13),
            "Loqz;" + LAMBDA, new Slot(57, 2, 0, 11),
            "Loqv;" + LAMBDA, new Slot(373, 5, 6, 7),
            BOTTOM, new Slot(126, 12, 2, 13));
    private static final Set<String> CONTROLS = Set.of(INIT, LAYOUT, TOOLS, BOTTOM,
            "Lora;" + LAMBDA, "Loqz;" + LAMBDA, "Loqv;" + LAMBDA);
    private static final Set<String> INSPECT = Set.of("Lnej;", "Lobh;", "Lnyq;",
            MAIN, "Lorb;", "Lora;", "Loqz;", "Loqv;", "Lbxp;", "Lkao;");
    private static final String SETTINGS = "Lorg/ungoogled/ui/CustomizationActivity;";
    private static final String PAGE = SETTINGS + "->buildUiPage(Landroid/widget/LinearLayout;)V";
    private static final String SECTION = SETTINGS + "->section(Landroid/widget/LinearLayout;Ljava/lang/String;Ljava/lang/String;)V";
    private static final String TOGGLE = SETTINGS + "->toggleRow(Ljava/lang/String;Ljava/lang/String;Landroid/widget/Switch;)Landroid/view/View;";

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

    private static int unique(List<Instruction> code, String target, boolean expected) {
        int found = -1;
        for (int i = 0; i < code.size(); i++) {
            if (!ref(code.get(i)).equals(target)) continue;
            require(found < 0, "Duplicate reference to " + target);
            found = i;
        }
        require((found >= 0) == expected, "Expected " + (expected ? 1 : 0) + " references to " + target);
        return found;
    }

    // A branch offset is measured in DEX code units from the conditional itself.
    // Check the destination so an inverted or off-by-one guard cannot hide both slots.
    private static void stackGuard(List<Instruction> code, int read, int model, int action, int resume, boolean top) {
        Instruction field = code.get(read), get = code.get(read + 1), branch = code.get(action - 1);
        require(field.getOpcode() == IGET_OBJECT && field instanceof TwoRegisterInstruction pair
                && pair.getRegisterB() == model && get.getOpcode() == INVOKE_INTERFACE
                && ref(get).equals("Lebi;->a()Ljava/lang/Object;") && get instanceof FiveRegisterInstruction args
                && args.getRegisterCount() == 1 && args.getRegisterC() == pair.getRegisterA(),
                "Expected a read of the layout's own Compose state");
        int distance = 0;
        for (int i = action - 1; i < resume; i++) distance += code.get(i).getCodeUnits();
        require(action == read + 7 && ref(code.get(action - 3)).equals("Ljava/lang/Boolean;->booleanValue()Z")
                && branch.getOpcode() == (top ? IF_NEZ : IF_EQZ)
                && ((OffsetInstruction) branch).getCodeOffset() == distance
                && code.get(action - 2).getOpcode() == MOVE_RESULT
                && ((OneRegisterInstruction) branch).getRegisterA() == ((OneRegisterInstruction) code.get(action - 2)).getRegisterA(),
                "Wrong stack guard at " + action);
    }

    // Follow both paths through the native layout code. Merely checking the
    // inserted instructions missed the 0.2.20 startup failure: a state object
    // reached four ADD_FLOAT instructions in place of the original literal 0.
    private static void checkMeasurements(Method method) throws Exception {
        var analysis = new MethodAnalyzer(new ClassPath(), method, null, false);
        if (analysis.getAnalysisException() != null) throw analysis.getAnalysisException();
        int measurements = 0;
        for (var step : analysis.getAnalyzedInstructions()) {
            if (step.getInstruction().getOpcode() != ADD_FLOAT) continue;
            var sum = (ThreeRegisterInstruction) step.getInstruction();
            var number = step.getPreInstructionRegisterType(sum.getRegisterB());
            var offset = step.getPreInstructionRegisterType(sum.getRegisterC());
            // dexlib2 represents the untyped const/4 zero as NULL.
            require(number.category == RegisterType.FLOAT && sum.getRegisterC() == 9 &&
                    offset.category == RegisterType.NULL,
                    "Invalid Maps measurement at ADD_FLOAT #" + step.getInstructionIndex()
                    + ", expected float plus literal zero, found " + number + " and " + offset);
            measurements++;
        }
        require(measurements == 4, "Unexpected Maps measurement count");
    }

    private static void controls(String caller, int registers, List<Instruction> code, boolean enabled) {
        boolean restart = caller.equals("Loqv;" + LAMBDA);
        int state = unique(code, MODEL, enabled && !restart);
        if (caller.equals(INIT)) {
            int last = code.size() - 1;
            require(code.get(last).getOpcode() == RETURN_VOID, "Missing model constructor return");
            if (enabled) {
                require(state == last - 1 && code.get(state).getOpcode() == IPUT_OBJECT && registers(code.get(state), 0, registers - 11)
                        && ref(code.get(state - 3)).equals("Ljava/lang/Boolean;->FALSE:Ljava/lang/Boolean;")
                        && code.get(state - 2).getOpcode() == NEW_INSTANCE && ref(code.get(state - 2)).equals("Ldzm;")
                        && ref(code.get(state - 1)).equals("Lebe;-><init>(Ljava/lang/Object;Lebf;)V")
                        && code.get(state - 1) instanceof FiveRegisterInstruction args && args.getRegisterC() == 0
                        && args.getRegisterD() == 2 && args.getRegisterE() == 1,
                        "Each model needs its own initially false stack state");
            } else require(ref(code.get(last - 1)).equals("Lorb;->m:Ldzc;"), "Changed original model constructor");
        } else if (caller.equals(LAYOUT)) {
            int bind = unique(code, BIND, enabled);
            if (enabled) {
                Instruction call = code.get(bind);
                require(registers(code.get(bind - 2), 8, registers - 1)
                        && code.get(bind - 2).getOpcode() == MOVE_OBJECT_FROM16
                        && state == bind - 1 && code.get(state).getOpcode() == IGET_OBJECT
                        && registers(code.get(state), 10, 4)
                        && call.getOpcode() == INVOKE_STATIC && call instanceof FiveRegisterInstruction args
                        && args.getRegisterCount() == 2 && args.getRegisterC() == 8 && args.getRegisterD() == 10,
                        "Expected bindControls(root, model.phoneStack)");
            }
            Instruction next = code.get(enabled ? bind + 1 : 63);
            require(registers(next, 4, 4) && ref(next).equals("Lorb;->j:Ldzc;"), "Changed MainLayout continuation");
        } else if (caller.equals(TOOLS)) {
            int padding = unique(code, "Lcpr;-><init>(FFFF)V", true);
            require(code.get(34).getOpcode() == CONST_HIGH16 && ((OneRegisterInstruction) code.get(34)).getRegisterA() == 4
                    && ((NarrowLiteralInstruction) code.get(34)).getNarrowLiteral() == Float.floatToIntBits(10f)
                    && ((FiveRegisterInstruction) code.get(padding)).getRegisterF() == 4,
                    "Expected native 10dp end padding");
            if (enabled) {
                int clear = padding - 1;
                require(code.get(clear).getOpcode() == CONST_4 && ((OneRegisterInstruction) code.get(clear)).getRegisterA() == 4
                        && ((NarrowLiteralInstruction) code.get(clear)).getNarrowLiteral() == 0,
                        "Stacked controls must drop the extra end padding");
                stackGuard(code, state, 0, clear, padding, false);
            } else require(padding == 37, "Changed original end padding");
        } else {
            boolean bottom = caller.equals(BOTTOM);
            Slot slot = SLOTS.get(caller);
            int call = unique(code, TOOLS, !bottom || enabled);
            int end = call + (bottom ? 3 : 1);
            if (bottom) {
                Instruction cast = code.get(slot.index - 1), next = code.get(enabled ? end + 1 : slot.index);
                require(cast.getOpcode() == CHECK_CAST && ref(cast).equals("Lorb;")
                        && ((OneRegisterInstruction) cast).getRegisterA() == slot.model
                        && ref(next).equals("Lorb;->d:Lorz;") && registers(next, 3, slot.model),
                        "Changed location/directions slot");
                if (!enabled) return;
                Instruction height = code.get(call + 1), adjust = code.get(call + 2);
                require(height instanceof NarrowLiteralInstruction value && value.getNarrowLiteral() == Float.floatToIntBits(128f)
                        && ((OneRegisterInstruction) height).getRegisterA() == 3
                        && adjust.getOpcode() == SUB_FLOAT_2ADDR && registers(adjust, 1, 3),
                        "Stacked tools must reserve 128dp before Maps checks available height");
            }
            require(code.get(call).getOpcode() == INVOKE_STATIC && code.get(call) instanceof FiveRegisterInstruction args
                    && args.getRegisterCount() == 3 && args.getRegisterC() == slot.model
                    && args.getRegisterD() == slot.composer && args.getRegisterE() == slot.flags,
                    "Wrong map controls arguments in " + caller);
            if (enabled && !restart) {
                Instruction open = code.get(slot.index + 1), close = code.get(end);
                require(state == slot.index + 2 && ref(open).equals("Ldxl;->D(I)V")
                        && ((FiveRegisterInstruction) open).getRegisterC() == slot.composer
                        && ref(close).equals("Ldxl;->r()V") && ((FiveRegisterInstruction) close).getRegisterC() == slot.composer,
                        "Expected a balanced Compose group in " + caller);
                stackGuard(code, state, slot.model, call, end, !bottom);
            } else require(call == slot.index, "Changed original controls call in " + caller);
        }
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
        int summaries = 0, fields = 0, publishers = 0;
        Set<String> entryPoints = new HashSet<>();
        Set<String> checked = new HashSet<>();
        for (var name : apk.getDexEntryNames()) {
            var dex = apk.getEntry(name).getDexFile();
            boolean phone = dex.getTypeReferences().stream().anyMatch(t -> t.getType().startsWith(PHONE));
            require(enabled || !phone, "Unselected phone extension present in " + name);
            for (var cls : dex.getClasses()) {
                String type = cls.getType();
                if (type.equals(SETTINGS)) settings++;
                if (!phone && !type.equals(SETTINGS) && !INSPECT.contains(type)) continue;
                if (type.equals("Lorb;")) {
                    for (var field : cls.getFields()) {
                        if (!field.getName().equals("phoneStack")) continue;
                        require(field.toString().equals(MODEL) && field.getAccessFlags() == 17,
                                "Expected public final instance field phoneStack");
                        fields++;
                    }
                }
                for (var method : cls.getMethods()) {
                    var body = method.getImplementation();
                    if (body == null) continue;
                    String caller = method.toString();
                    if (caller.equals(LAYOUT)) checkMeasurements(method);
                    if (CONTROLS.contains(caller)) {
                        require(checked.add(caller), "Duplicate controls method " + caller);
                        List<Instruction> code = new ArrayList<>();
                        body.getInstructions().forEach(code::add);
                        controls(caller, body.getRegisterCount(), code, enabled);
                    }
                    if (caller.equals(PUBLISH)) {
                        publishers++;
                        List<Instruction> code = new ArrayList<>();
                        body.getInstructions().forEach(code::add);
                        int write = unique(code, "Ldzc;->b(Ljava/lang/Object;)V", true);
                        require((method.getAccessFlags() & 10) == 10 && code.get(write).getOpcode() == INVOKE_INTERFACE,
                                "Expected private static publish to write Compose state");
                    }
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
                    if (caller.equals(PAGE)) {
                        pages++;
                        if (enabled) {
                            List<Instruction> code = new ArrayList<>();
                            body.getInstructions().forEach(code::add);
                            for (int start : new int[]{0, 7}) {
                                require(ref(code.get(start)).equals(start == 0 ? ROW : STACK)
                                        && ref(code.get(start + 2)).equals(start == 0 ? "Bottom search bar" : "Stack map buttons")
                                        && ref(code.get(start + 4)).equals(TOGGLE) && code.get(start + 4).getOpcode() == INVOKE_DIRECT
                                        && ref(code.get(start + 6)).equals("Landroid/widget/LinearLayout;->addView(Landroid/view/View;)V"),
                                        "Expected two native switch rows at the top of UI");
                            }
                        }
                    }
                    if (caller.equals(SECTION) && enabled) {
                        List<Instruction> code = new ArrayList<>();
                        body.getInstructions().forEach(code::add);
                        require(ref(code.get(0)).equals(SUMMARY) && code.get(1).getOpcode() == MOVE_RESULT_OBJECT
                                && ((OneRegisterInstruction) code.get(1)).getRegisterA() == body.getRegisterCount() - 1,
                                "UI summary must be assigned before the empty-section check");
                    }
                    if (caller.equals(STATE) || caller.equals(ROW) || caller.equals(STACK) || caller.equals(SUMMARY)
                            || caller.equals(NATIVE_Y) || caller.equals(BIND)) {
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
                            else if (caller.equals(LAYOUT) && m.toString().equals(BIND)) continue; // checked in controls()
                            else if ((caller.equals(BOUNDS) || caller.equals(HEADER)) &&
                                    m.toString().equals(NATIVE_Y)) guards++;
                            else if ((caller.equals(PAGE) && (m.toString().equals(ROW) || m.toString().equals(STACK))) ||
                                    (caller.equals(SECTION) && m.toString().equals(SUMMARY))) {
                                require(ins.getOpcode() == INVOKE_STATIC_RANGE
                                        && ins instanceof RegisterRangeInstruction range
                                        && range.getRegisterCount() == (caller.equals(PAGE) ? 1 : 2)
                                        && range.getStartRegister() == body.getRegisterCount() - 2,
                                        "Wrong customization arguments");
                                if (caller.equals(PAGE)) rows++;
                                else summaries++;
                            } else throw new AssertionError("Unexpected phone hook in " + caller);
                        }
                    }
                }
            }
        }
        require(transitions == 1 && hooks == (enabled ? 1 : 0), "Missing or duplicate state hook");
        require(settings <= 1 && pages == settings && rows == 2 * summaries && summaries == (enabled ? settings : 0),
                "Missing or duplicate customization hook");
        require(measured == 2 && guards == (enabled ? 3 : 0), "Missing or duplicate header guards");
        require(checked.equals(CONTROLS) && fields == (enabled ? 1 : 0) && publishers == fields,
                "Missing or duplicate controls methods, stack state or publisher: " + checked);
        require(!enabled || entryPoints.equals(Set.of(STATE, ROW, STACK, SUMMARY, NATIVE_Y, BIND)), "Missing extension entry points");
        System.out.println("Bottom search " + (enabled ? "enabled" : "absent")
                + ", placement hooks=" + hooks + ", customization rows=" + rows + ", header guards=" + guards);
    }
}
