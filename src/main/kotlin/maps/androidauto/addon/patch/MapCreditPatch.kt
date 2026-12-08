package maps.androidauto.addon.patch

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c

@Suppress("unused")
val hideMapCreditPatch = bytecodePatch(
    name = "Hide on-map copyright line",
    description = "Hides the text credit drawn along the edge of the Maps viewport.",
    default = false,
) {
    compatibleWith(mapsCompatibility)

    execute {
        val render = mutableClassDefBy("Lajlz;").methods.single {
            it.name == "run" && it.parameterTypes.isEmpty() && it.returnType == "V"
        }
        val code = render.implementation!!.instructions.toList()
        val creditStrings = setOf(0x7f141287, 0x7f141288, 0x7f141289, 0x7f14128a)
        if (!code.mapNotNull { (it as? NarrowLiteralInstruction)?.narrowLiteral }.containsAll(creditStrings)) {
            throw PatchException("Maps copyright renderer changed.")
        }
        val writes = code.mapIndexedNotNull { index, instruction ->
            val call = instruction as? Instruction35c ?: return@mapIndexedNotNull null
            if (call.opcode == Opcode.INVOKE_VIRTUAL && call.registerCount == 5 &&
                call.reference.toString() == "Lbufy;->b(Landroid/widget/TextView;Ljava/lang/String;II)V"
            ) index to call else null
        }
        if (writes.size != 2) throw PatchException("Maps copyright view bindings changed.")
        for ((index, call) in writes.asReversed()) {
            // The native method still controls styling and visibility in both themes.
            render.addInstructions(index + 1,
                "invoke-virtual {v${call.registerC}, v${call.registerD}, v${call.registerE}, v${call.registerF}, v${call.registerG}}, ${call.reference}")
            render.replaceInstruction(index, "const-string v${call.registerE}, \"\"")
        }
    }
}
