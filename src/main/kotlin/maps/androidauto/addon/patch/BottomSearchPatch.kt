package maps.androidauto.addon.patch

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import java.util.function.Supplier

private const val PHONE = "Lorg/ungoogled/addon/phone/BottomSearch;"
private const val MAIN_LAYOUT = "Lcom/google/android/apps/gmm/base/layout/MainLayout;"

@Suppress("unused")
val bottomSearchPatch = bytecodePatch(
    name = "Bottom search bar and shortcuts",
    description = "Moves the phone's search bar and shortcuts below the map controls. " +
        "Search and results keep their normal layout. Toggle it in Customization if installed.",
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
        val cast = code.getOrNull(at - 1) as? com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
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
        val customization = mutableClassDefByOrNull("Lorg/ungoogled/ui/CustomizationActivity;")
        if (customization != null) {
            val page = customization.methods.singleOrNull {
                it.name == "buildMainPage" && it.parameterTypes.joinToString("") == "Landroid/widget/LinearLayout;" &&
                    it.returnType == "V"
            } ?: throw PatchException("Customization main page changed")
            val ins = page.implementation!!.instructions
            val exit = ins.indices.singleOrNull { ins[it].opcode == Opcode.RETURN_VOID }
                ?: throw PatchException("Customization layout changed")
            page.addInstructions(exit,
                "invoke-static/range {p1 .. p1}, ${PHONE}->row(Landroid/widget/LinearLayout;)V")
        }
    }
}
