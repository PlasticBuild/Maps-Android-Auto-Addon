// SPDX-License-Identifier: GPL-3.0
package app.jofslash.patches.yahoomail.ads

import app.jofslash.patches.yahoomail.shared.Constants.COMPATIBILITY_YAHOO_MAIL
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*

private const val MODULES = "Lcom/yahoo/mail/flux/modules/"
private fun Instruction.ref() = (this as? ReferenceInstruction)?.reference
private fun Instruction.register() = (this as? OneRegisterInstruction)?.registerA
private fun Method.hasString(text: String) = implementation?.instructions?.any {
    (it.ref() as? StringReference)?.string == text
} == true

// The two 26.49.3 APKs use different R8 names, including for AppState/SelectorProps.
// Match immutable classes first. Only promote methods that actually need editing.
private fun BytecodePatchContext.classesIn(path: String): List<ClassDef> {
    val found = mutableListOf<ClassDef>()
    val prefix = MODULES + path
    classDefForEach { if (it.type.startsWith(prefix)) found += it }
    return found
}

private fun BytecodePatchContext.itemType(path: String, marker: String): String {
    val types = classesIn(path).filter { c ->
        c.methods.any { it.name == "toString" && it.hasString(marker) }
    }
    return types.singleOrNull()?.type ?: throw PatchException(
        "Yahoo Mail: expected one $marker model, found ${types.size}. Check the APK build code."
    )
}

private data class Site(val method: MutableMethod, val index: Int)

private fun BytecodePatchContext.findSites(
    path: String, label: String, expected: Int,
    match: (Method) -> List<Int>
): List<Site> {
    val sites = mutableListOf<Site>()
    for (c in classesIn(path)) {
        if (c.methods.none { match(it).isNotEmpty() }) continue
        for (m in mutableClassDefBy(c).methods) {
            for (index in match(m)) sites += Site(m, index)
        }
    }
    if (sites.size != expected) throw PatchException(
        "Yahoo Mail: expected $expected $label site(s), found ${sites.size}. " +
        "Tested with 26.49.3 builds 2005680 and 2005690."
    )
    return sites
}

// The value is either newly constructed or returned by a nullable factory.
// Confirm the register being consumed actually holds this type, not a nearby item.
private fun List<Instruction>.produces(end: Int, type: String, register: Int): Boolean {
    val last = getOrNull(end) ?: return false
    if (last.opcode == Opcode.INVOKE_DIRECT || last.opcode == Opcode.INVOKE_DIRECT_RANGE) {
        val call = last.ref() as? MethodReference ?: return false
        val receiver = (last as? FiveRegisterInstruction)?.registerC
            ?: (last as? RegisterRangeInstruction)?.startRegister
        return call.name == "<init>" && call.definingClass == type && receiver == register
    }
    if (last.opcode != Opcode.MOVE_RESULT_OBJECT || last.register() != register) return false
    val source = getOrNull(end - 1) ?: return false
    return (source.opcode == Opcode.INVOKE_STATIC || source.opcode == Opcode.INVOKE_STATIC_RANGE) &&
        (source.ref() as? MethodReference)?.returnType == type
}

val yahooPlusPatch = bytecodePatch(
    name = "Hide Yahoo Plus header icon",
    description = "Skip the Y+ offer in both inbox toolbar layouts.", default = true
) {
    category("Ads")
    compatibleWith(COMPATIBILITY_YAHOO_MAIL)
    execute {
        val item = itemType("coremail/contextualstates/", "YPlusTopAppBarActionItem(drawableRes=")
        val sites = findSites("coremail/uimodel/", "Y+ toolbar insertion", 2) { m ->
            val code = m.implementation?.instructions?.toList() ?: return@findSites emptyList()
            code.indices.filter { i ->
                val op = code[i]
                if (op.opcode != Opcode.INVOKE_VIRTUAL && op.opcode != Opcode.INVOKE_INTERFACE)
                    return@filter false
                val call = op.ref() as? MethodReference ?: return@filter false
                if (call.name != "add" || call.returnType != "Z" ||
                    call.parameterTypes.singleOrNull()?.toString() != "Ljava/lang/Object;" ||
                    code.getOrNull(i + 1)?.opcode == Opcode.MOVE_RESULT) return@filter false
                val arg = (op as FiveRegisterInstruction).registerD
                val previous = code.getOrNull(i - 1) ?: return@filter false
                val guarded = previous.opcode == Opcode.IF_EQZ && previous.register() == arg
                code.produces(if (guarded) i - 2 else i - 1, item, arg)
            }
        }
        // Remove only the unused-result add(YPlusTopAppBarActionItem), never the whole toolbar.
        sites.forEach { it.method.replaceInstruction(it.index, "nop") }
    }
}

val yahooBannerPatch = bytecodePatch(
    name = "Hide gift guide banner",
    description = "Skip the gift guide insertion in the inbox.", default = true
) {
    category("Ads")
    compatibleWith(COMPATIBILITY_YAHOO_MAIL)
    execute {
        val item = itemType("wishlist/giftguides/", "GiftGuidesBannerSlotItem(surface=")
        val site = findSites("emaillist/composables/", "gift guide", 1) { m ->
            val code = m.implementation?.instructions?.toList() ?: return@findSites emptyList()
            code.indices.filter { i ->
                if (code[i].opcode != Opcode.IF_NEZ) return@filter false
                val reg = code[i].register() ?: return@filter false
                // 2005680 falls through to return the list, 2005690 jumps past the insertion.
                val skip = code.getOrNull(i + 1)?.opcode
                (skip == Opcode.RETURN_OBJECT || skip == Opcode.GOTO ||
                    skip == Opcode.GOTO_16 || skip == Opcode.GOTO_32) && code.produces(i - 1, item, reg)
            }
        }.single()
        site.method.replaceInstruction(site.index, "nop")
    }
}

val yahooSponsoredPatch = bytecodePatch(
    name = "Hide sponsored inbox rows",
    description = "Return no inbox ad slots. Leaves mail and search results alone.", default = true
) {
    category("Ads")
    compatibleWith(COMPATIBILITY_YAHOO_MAIL)
    execute {
        val site = findSites("emaillist/selectors/", "inbox ad selector", 1) { m ->
            if (m.returnType == "Ljava/util/List;" && m.hasString("getEmailListAdSlotItems") &&
                m.implementation?.instructions?.any { (it.ref() as? FieldReference)?.name == "AD_SLOTS_INFO" } == true)
                listOf(0) else emptyList()
        }.single()
        site.method.addInstructions(0, """
            invoke-static {}, Ljava/util/Collections;->emptyList()Ljava/util/List;
            move-result-object v0
            return-object v0
        """.trimIndent())
    }
}
