package maps.androidauto.addon.patch
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.*
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction

private const val P = "Lorg/ungoogled/addon/alerts/Probe;"
val probePatch = bytecodePatch(
    name = "Inspect native incident alerts",
    description = "Adds a temporary local status to Customization. No changes to alert behavior.",
    default = false
) {
    compatibleWith(Compatibility(name="Google Maps", packageName="com.google.android.apps.maps",
        apkFileType=ApkFileType.APKM, appIconColor=0xFFFFFF,
        targets=listOf(AppTarget(version="26.44.06.1006895251",minSdk=29))))
    dependsOn(carExtension)
    execute {
        val m = mutableClassDefBy("Lblyl;").methods.single { it.name=="se" }
        val code = m.implementation!!.instructions
        fun verify(i:Int, ref:String) {
            if ((code[i] as? ReferenceInstruction)?.reference.toString()!=ref)
                throw PatchException("Unexpected incident handler at $i")
        }
        verify(5,"Lblvb;->b:Lycj;")
        verify(47,"Lplh;->b()Z")
        verify(79,"Lcjau;->a(I)Lcjau;")
        verify(85,"Lazqv;->kM:Lazqm;")
        verify(86,"Lazqf;->U(Lazqm;Z)Z")
        verify(100,"Laxop;->aV()Z")
        m.addInstructions(102,"invoke-static {v0}, $P->police(Z)V")
        m.addInstructions(88,"invoke-static {v11, v0}, $P->item(Ljava/lang/Enum;Z)V")
        m.addInstructions(49,"invoke-static {v9, v8}, $P->screen(ZZ)V")
        m.addInstructions(6,"invoke-static {}, $P->guidance()V")
    }
    finalize {
        val page=mutableClassDefBy("Lorg/ungoogled/ui/CustomizationActivity;").methods.single {
            it.name=="buildMainPage" && it.parameterTypes.map(CharSequence::toString)==listOf("Landroid/widget/LinearLayout;") }
        val ins=page.implementation!!.instructions
        page.addInstructions(ins.indices.single {ins[it].opcode==Opcode.RETURN_VOID},
            "invoke-static/range {p1 .. p1}, $P->row(Landroid/widget/LinearLayout;)V")
    }
}
