package maps.androidauto.addon.patch

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import org.w3c.dom.Element

private const val APP = "Lnsn;"
private const val SETTINGS = "Lorg/ungoogled/addon/androidauto/CarSettings;"
private const val ACTIVITY = "org.ungoogled.addon.androidauto.CarSettingsActivity"
private const val CUSTOMIZATION = "Lorg/ungoogled/ui/CustomizationActivity;"
private const val GETTER = "Lazqf;->U(Lazqm;Z)Z"
private const val READ_PARAMETERS = "(Lazqf;Lazqm;Z)Z"

private val settingsActivity = resourcePatch {
    execute {
        document("AndroidManifest.xml").use { doc ->
            val app = doc.getElementsByTagName("application").item(0) as Element
            app.appendChild(doc.createElement("activity").apply {
                setAttribute("android:name", ACTIVITY)
                setAttribute("android:exported", "false")
                setAttribute("android:label", "Android Auto")
            })
        }
    }
}

@Suppress("unused")
val androidAutoOptionsPatch = bytecodePatch(
    name = "Android Auto options",
    description = "Adds an Android Auto page to Customization with live switches for satellite view, " +
        "restoring satellite at startup, keeping your navatar and setting initial navigation zoom. " +
        "Enable bearinmindcat's Customization screen patch to access the switches.",
    default = false,
) {
    compatibleWith(mapsCompatibility)
    dependsOn(carExtension, settingsActivity)

    execute {
        val app = mutableClassDefBy(APP)
        val onCreate = app.methods.single { it.name == "onCreate" && it.parameterTypes.isEmpty() && it.returnType == "V" }
        onCreate.addInstructions(0, "invoke-static/range {p0 .. p0}, $SETTINGS->initialize(Landroid/app/Application;)V")

        // Supply the add-on switch as an additional default. Maps still performs the native getter,
        // so a value saved by Maps takes priority and the original default is kept when the switch is off.
        fun bindDefaults(field: String, setting: String, sites: List<Pair<String, String>>) {
            val helper = "mapsAddonRead" + setting.replaceFirstChar(Char::uppercaseChar)
            val parameters = listOf("Lazqf;", "Lazqm;", "Z").map { ImmutableMethodParameter(it, null, null) }
            val bridge = ImmutableMethod(
                APP, helper, parameters, "Z", AccessFlags.PUBLIC.value or AccessFlags.STATIC.value,
                null, null, MutableMethodImplementation(4),
            ).toMutable()
            bridge.addInstructions(0, """
                invoke-static {}, $SETTINGS->$setting()Z
                move-result v0
                or-int/2addr p2, v0
                invoke-interface {p0, p1, p2}, $GETTER
                move-result v0
                return v0
            """)
            app.methods.add(bridge)

            for ((owner, signature) in sites) {
                val method = mutableClassDefBy(owner).methods.single {
                    val parameters = it.parameterTypes.joinToString("")
                    "${it.name}($parameters)${it.returnType}" == signature
                }
                val code = method.implementation!!.instructions.toList()
                val flags = code.indices.filter { index ->
                    val instruction = code[index] as? ReferenceInstruction
                    instruction?.opcode == Opcode.SGET_OBJECT &&
                        instruction.reference.toString() == "Lazqv;->$field:Lazqm;"
                }
                val matchingCalls = flags.mapNotNull { index ->
                    val flagRegister = (code[index] as OneRegisterInstruction).registerA
                    ((index + 1) until minOf(index + 6, code.size)).firstOrNull { cursor ->
                        val call = code[cursor] as? Instruction35c
                        call?.opcode == Opcode.INVOKE_INTERFACE && call.registerCount == 3 &&
                            call.reference.toString() == GETTER && call.registerD == flagRegister
                    }
                }
                val index = matchingCalls.singleOrNull()
                    ?: throw PatchException("Maps Android Auto setting $field changed at $owner->$signature")
                val call = code[index] as Instruction35c
                method.replaceInstruction(
                    index,
                    "invoke-static {v${call.registerC}, v${call.registerD}, v${call.registerE}}, $APP->$helper$READ_PARAMETERS",
                )
            }
        }

        bindDefaults("fW", "satellite", listOf(
            "Lahxy;" to "i(Lazqf;Lbznu;)Laixq;",
            "Lpje;" to "b(Z)V",
            "Lppp;" to "d()V",
            "Luxy;" to "a(Landroid/content/Context;)Landroid/graphics/drawable/Drawable;",
        ))
        bindDefaults("N", "restoreSatellite", listOf("Laixu;" to "run()V", "Laixx;" to "g(Laiya;Z)V"))

        val navatar = mutableClassDefBy("Lvok;").methods.single {
            it.name == "u" && it.parameterTypes.map(CharSequence::toString) == listOf("Lckbl;") && it.returnType == "Z"
        }
        if (navatar.implementation!!.registerCount <= 2) throw PatchException("Maps navatar guard has no local register")
        navatar.addInstructionsWithLabels(0, """
            invoke-static {}, $SETTINGS->keepNavatar()Z
            move-result v0
            if-eqz v0, :native_navatar
            const/4 v0, 0x0
            return v0
        """, ExternalLabel("native_navatar", navatar.implementation!!.instructions.first()))
    }

    finalize {
        val customization = mutableClassDefByOrNull(CUSTOMIZATION)
            ?: throw PatchException("Enable bearinmindcat's Customization screen patch alongside Android Auto options.")
        val page = customization.methods.singleOrNull {
            it.name == "buildMainPage" && it.parameterTypes.map(CharSequence::toString) == listOf("Landroid/widget/LinearLayout;")
        } ?: throw PatchException("Bearinmindcat's Customization screen layout changed.")
        val instructions = page.implementation!!.instructions
        val returns = instructions.indices.filter { instructions[it].opcode == Opcode.RETURN_VOID }
        if (returns.size != 1) throw PatchException("Bearinmindcat's Customization screen layout changed.")
        page.addInstructions(
            returns.single(),
            "invoke-static/range {p0 .. p1}, $SETTINGS->addCustomizationRow(Landroid/app/Activity;Landroid/widget/LinearLayout;)V",
        )
    }
}
