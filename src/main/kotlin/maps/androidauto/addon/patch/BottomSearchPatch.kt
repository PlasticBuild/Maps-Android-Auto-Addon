package maps.androidauto.addon.patch

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patcher.util.proxy.mutableTypes.MutableField.Companion.toMutable
import com.android.tools.smali.dexlib2.immutable.ImmutableField
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import java.util.function.Supplier

private const val PHONE = "Lorg/ungoogled/addon/phone/BottomSearch;"
private const val CUSTOM_UI = "Lorg/ungoogled/ui/CustomizationActivity;"
private const val MAIN_LAYOUT = "Lcom/google/android/apps/gmm/base/layout/MainLayout;"

@Suppress("unused")
val bottomSearchPatch = bytecodePatch(
    name = "Bottom search bar and shortcuts",
    description = "Moves the phone's search bar and shortcuts below the map controls. " +
        "Stack the four map buttons on the lower right. Change either setting in Customization → UI.",
    default = false,
) {
    compatibleWith(mapsCompatibility)
    extendWith(Supplier {
        object {}.javaClass.getResourceAsStream("/extensions/maps-phone-search.mpe")
            ?: throw PatchException("Phone search extension missing")
    })
    execute {
        // The map controls delegate unions the top and bottom edges of the header
        // views. Legacy layouts also use the header bottom to position the compass.
        // Keep the receiver and float result registers, substituting only these reads.
        fun guardHeader(owner: String, signature: String, receiver: String, count: Int) {
            val method = mutableClassDefBy(owner).methods.singleOrNull {
                it.name + "(" + it.parameterTypes.joinToString("") + ")" + it.returnType == signature
            } ?: throw PatchException("Maps control layout changed: $owner->$signature")
            val instructions = method.implementation!!.instructions.toList()
            val reads = instructions.mapIndexedNotNull { index, ins ->
                val read = ins as? Instruction35c ?: return@mapIndexedNotNull null
                if (read.opcode == Opcode.INVOKE_VIRTUAL && read.registerCount == 1 &&
                    read.reference.toString() == "$receiver->getTranslationY()F" &&
                    instructions.getOrNull(index + 1)?.opcode == Opcode.MOVE_RESULT
                ) index to read.registerC else null
            }
            if (reads.size != count) throw PatchException("Unexpected Maps header measurement in $owner")
            for ((index, register) in reads) {
                method.replaceInstruction(index,
                    "invoke-static {v$register}, $PHONE->nativeTranslationY(Landroid/view/View;)F")
            }
        }
        guardHeader("Lobh;", "b(Landroid/view/View;)Landroid/graphics/Rect;", "Landroid/view/View;", 2)
        guardHeader("Lnyq;", "c(Loba;Z)I", "Landroid/view/ViewGroup;", 1)

        // The modern layout is one ComposeView. Move the actual tools composable between
        // slots so semantics, ripple bounds, touch handling and Maps' own visibility follow it.
        fun exact(owner: String, signature: String) = mutableClassDefBy(owner).methods.singleOrNull {
            it.name + "(" + it.parameterTypes.joinToString("") + ")" + it.returnType == signature
        } ?: throw PatchException("Maps phone controls changed: $owner->$signature")

        fun requireLayout(ok: Boolean) {
            if (!ok) throw PatchException("Unexpected Maps button layout. Use Maps 26.44.06.1006895251.")
        }
        fun List<com.android.tools.smali.dexlib2.iface.instruction.Instruction>.referenceAt(index: Int) =
            (getOrNull(index) as? ReferenceInstruction)?.reference?.toString()

        // One observable flag per native model, initially false. Reuse the model's
        // structural equality policy and its exact snapshot state constructor.
        val model = mutableClassDefBy("Lorb;")
        val constructor = model.methods.single { it.name == "<init>" }
        val init = constructor.implementation!!
        val original = init.instructions.toList()
        val stateField = "Lorb;->phoneStack:Ldzc;"
        requireLayout(init.registerCount == 25 && original.size == 198 &&
            original.referenceAt(194) == "Ldzm;" &&
            original.referenceAt(195) == "Lebe;-><init>(Ljava/lang/Object;Lebf;)V" &&
            original.referenceAt(196) == "Lorb;->m:Ldzc;" &&
            original.last().opcode == Opcode.RETURN_VOID &&
            model.fields.none { it.name == "phoneStack" })
        model.fields.add(ImmutableField("Lorb;", "phoneStack", "Ldzc;", 17, null, emptySet(), emptySet()).toMutable())
        constructor.addInstructions(197, """
            sget-object v2, Ljava/lang/Boolean;->FALSE:Ljava/lang/Boolean;
            new-instance v0, Ldzm;
            invoke-direct {v0, v2, v1}, Lebe;-><init>(Ljava/lang/Object;Lebf;)V
            iput-object v0, v14, $stateField
        """)
        // H refreshes the controls' bounds. Bind the same model used for those bounds.
        val refresh = exact(MAIN_LAYOUT, "H()V")
        val bounds = refresh.implementation!!.instructions.toList()
        // v9 holds the zero used by four ADD_FLOAT instructions much later in H.
        // Only borrow registers reset by Maps before the next branch. Check the
        // entire straight-line continuation so a changed build fails at patch time.
        val readBounds = bounds.getOrNull(63) as? TwoRegisterInstruction
        val update = bounds.getOrNull(64) as? Instruction35c
        fun resets(index: Int, register: Int): Boolean {
            val ins = bounds.getOrNull(index) as? OneRegisterInstruction ?: return false
            return ins.opcode == Opcode.CONST_4 && ins.registerA == register
        }
        requireLayout(refresh.implementation!!.registerCount == 18 &&
            bounds.referenceAt(61) == "Lovd;->c()Lorb;" &&
            bounds[62].opcode == Opcode.MOVE_RESULT_OBJECT &&
            (bounds[62] as? OneRegisterInstruction)?.registerA == 4 &&
            readBounds?.opcode == Opcode.IGET_OBJECT && readBounds.registerA == 4 && readBounds.registerB == 4 &&
            bounds.referenceAt(63) == "Lorb;->j:Ldzc;" &&
            update?.opcode == Opcode.INVOKE_INTERFACE && update.registerCount == 2 &&
            update.registerC == 4 && update.registerD == 5 &&
            bounds.referenceAt(64) == "Ldzc;->b(Ljava/lang/Object;)V" &&
            resets(65, 4) && resets(66, 5) && resets(67, 8) && resets(68, 10))
        refresh.addInstructions(63, """
            move-object/from16 v8, p0
            iget-object v10, v4, $stateField
            invoke-static {v8, v10}, $PHONE->bindControls(Landroid/view/ViewGroup;Ljava/lang/Object;)V
        """)
        val publish = exact(PHONE, "publish(Ljava/lang/Object;Z)V")
        requireLayout(publish.implementation!!.instructions.single().opcode == Opcode.RETURN_VOID)
        publish.addInstructions(0, """
            check-cast p0, Ldzc;
            invoke-static {p1}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
            move-result-object p1
            invoke-interface {p0, p1}, Ldzc;->b(Ljava/lang/Object;)V
        """)

        fun readStack(modelReg: Int, temp: Int) = """
            iget-object v$temp, v$modelReg, $stateField
            invoke-interface {v$temp}, Lebi;->a()Ljava/lang/Object;
            move-result-object v$temp
            check-cast v$temp, Ljava/lang/Boolean;
            invoke-virtual {v$temp}, Ljava/lang/Boolean;->booleanValue()Z
            move-result v$temp
        """
        val tools = "t(Lorb;Ldxl;I)V"
        val pair = "a(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"
        // Each conditional child has a balanced Compose group, including the empty case.
        fun topSlot(owner: String, at: Int, vm: Int, composer: Int, flags: Int, temp: Int, key: Int) {
            val method = exact(owner, pair)
            val body = method.implementation!!.instructions.toList()
            val draw = body.getOrNull(at) as? Instruction35c
            requireLayout(draw?.opcode == Opcode.INVOKE_STATIC &&
                draw.reference.toString() == "Lkao;->$tools" && draw.registerC == vm &&
                draw.registerD == composer && draw.registerE == flags &&
                body.referenceAt(at + 1) == "Ldxl;->o()V")
            method.addInstructions(at + 1, "invoke-interface {v$composer}, Ldxl;->r()V")
            val end = method.implementation!!.instructions[at + 1]
            method.addInstructionsWithLabels(at, """
                const v$temp, $key
                invoke-interface {v$composer, v$temp}, Ldxl;->D(I)V
                ${readStack(vm, temp)}
                if-nez v$temp, :end_group
            """, ExternalLabel("end_group", end))
        }
        topSlot("Lora;", 63, 0, 1, 13, 2, 0x247b001)
        topSlot("Loqz;", 57, 2, 0, 11, 12, 0x247b002)

        // Only the map controls branch of this shared lambda. v1 holds the available
        // height in dp for optional actions. Reserve the tools height and column gap.
        val lower = exact("Lbxp;", "a(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;")
        val column = lower.implementation!!.instructions.toList()
        requireLayout(lower.implementation!!.registerCount == 40 &&
            column.referenceAt(125) == "Lorb;" && column.referenceAt(126) == "Lorb;->d:Lorz;" &&
            (column[126] as? TwoRegisterInstruction)?.registerB == 12 &&
            (column[126] as? TwoRegisterInstruction)?.registerA == 3)
        lower.addInstructions(126, "invoke-interface {v2}, Ldxl;->r()V")
        val endColumnGroup = lower.implementation!!.instructions[126]
        lower.addInstructionsWithLabels(126, """
            const v3, 0x247b003
            invoke-interface {v2, v3}, Ldxl;->D(I)V
            ${readStack(12, 3)}
            if-eqz v3, :end_group
            invoke-static {v12, v2, v13}, Lkao;->$tools
            const v3, 0x43000000
            sub-float/2addr v1, v3
        """, ExternalLabel("end_group", endColumnGroup))

        // The bottom column already supplies the right inset. Remove the top slot's
        // extra end padding only when stacking, leaving the button spacing intact.
        val buttons = exact("Lkao;", tools)
        val padding = buttons.implementation!!.instructions.toList()
        requireLayout(buttons.implementation!!.registerCount == 20 &&
            padding.referenceAt(37) == "Lcpr;-><init>(FFFF)V" &&
            (padding[37] as? Instruction35c)?.registerF == 4)
        buttons.addInstructionsWithLabels(37, """
            ${readStack(0, 6)}
            if-eqz v6, :native_padding
            const/4 v4, 0x0
        """, ExternalLabel("native_padding", padding[37]))

        // MainLayout.onCreateAnimations commits the incoming screen here. HomeFragment
        // builds the transition with itself as owner. Search, results and guidance do not.
        val transition = mutableClassDefBy("Lnej;").methods.singleOrNull {
            it.name == "a" && it.parameterTypes.joinToString("") == "Lndt;Ljava/util/List;Lndx;ZZ" &&
                it.returnType == "V"
        } ?: throw PatchException("Maps screen transition changed")
        val code = transition.implementation!!.instructions.toList()
        fun ref(i: Int) = (code.getOrNull(i) as? ReferenceInstruction)?.reference?.toString()
        val at = code.indices.singleOrNull {
            code[it].opcode == Opcode.IPUT_OBJECT && ref(it) == "$MAIN_LAYOUT->aG:Ljava/lang/ref/WeakReference;"
        } ?: throw PatchException("Cannot identify the Maps screen owner")
        val put = code[at] as TwoRegisterInstruction
        val weak = code.getOrNull(at - 3) as? Instruction35c
        val cast = code.getOrNull(at - 1) as? OneRegisterInstruction
        val next = code.getOrNull(at + 1) as? TwoRegisterInstruction
        // The WeakReference temporary must be dead, and its constructor must use p1.
        if (transition.implementation!!.registerCount != 16 || put.registerA != 12 || put.registerB != 13 ||
            weak?.opcode != Opcode.INVOKE_DIRECT || weak.registerC != 12 || weak.registerD != 11 ||
            ref(at - 3) != "Ljava/lang/ref/WeakReference;-><init>(Ljava/lang/Object;)V" ||
            cast?.opcode != Opcode.CHECK_CAST || cast.registerA != 13 || ref(at - 1) != MAIN_LAYOUT ||
            next?.opcode != Opcode.MOVE_OBJECT || next.registerA != 12 || next.registerB == 12 ||
            mutableClassDefBy("Lndt;").fields.none { it.name == "b" && it.type == "Lnxl;" } ||
            mutableClassDefBy("Lafxp;").methods.none { it.name == "bb" && it.parameterTypes.isEmpty() }
        ) throw PatchException("Unsupported Maps home transition. Use Maps 26.44.06.1006895251.")
        transition.addInstructions(at + 1, """
            iget-object v12, v11, Lndt;->b:Lnxl;
            instance-of v12, v12, Lafxp;
            invoke-static {v13, v12}, ${PHONE}->state(Landroid/view/ViewGroup;Z)V
        """)
    }

    finalize {
        // The Morphe selection also works alone. No car extension or settings page needed.
        val customization = mutableClassDefByOrNull(CUSTOM_UI)
        if (customization != null) {
            fun find(signature: String) = customization.methods.singleOrNull {
                it.name + "(" + it.parameterTypes.joinToString("") + ")" + it.returnType == signature &&
                    it.accessFlags and 8 == 0 && it.implementation != null
            } ?: throw PatchException("Customization layout changed: $signature")

            val page = find("buildUiPage(Landroid/widget/LinearLayout;)V")
            val section = find("section(Landroid/widget/LinearLayout;Ljava/lang/String;Ljava/lang/String;)V")
            val toggle = "toggleRow(Ljava/lang/String;Ljava/lang/String;Landroid/widget/Switch;)Landroid/view/View;"
            // At method entry v0..v2 are free locals. The native renderer is private.
            if (page.implementation!!.registerCount !in 5..16 || find(toggle).accessFlags and 2 == 0) {
                throw PatchException("Unsupported UI toggle layout")
            }
            fun row(factory: String, title: String, description: String) = """
                invoke-static/range {p0 .. p0}, ${PHONE}->${factory}(Landroid/content/Context;)Landroid/widget/Switch;
                move-result-object v0
                const-string v1, "$title"
                const-string v2, "$description"
                invoke-direct {p0, v1, v2, v0}, ${CUSTOM_UI}->$toggle
                move-result-object v1
                invoke-virtual {p1, v1}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;)V
            """
            page.addInstructions(0,
                row("searchToggle", "Bottom search bar",
                    "Move search and shortcuts to the bottom of the phone map. Turn off to keep them at the top.") +
                row("stackToggle", "Stack map buttons",
                    "Keep Layers and the compass above My Location and Directions on the home map."))
            // Run before section's null check so the UI page is reachable even if
            // the user selected no theme or shape patches.
            section.addInstructions(0, """
                invoke-static/range {p2 .. p3}, ${PHONE}->sectionSummary(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
                move-result-object p3
            """)
        }
    }
}
