// SPDX-License-Identifier: GPL-3.0
package app.jofslash.patches.yahoomail.ads

import app.jofslash.patches.yahoomail.shared.Constants.COMPATIBILITY_YAHOO_MAIL
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.stringOption
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*

private const val FLUX = "Lcom/yahoo/mail/flux/"
private const val MODULES = FLUX + "modules/"
private fun Instruction.ref() = (this as? ReferenceInstruction)?.reference
private fun Instruction.register() = (this as? OneRegisterInstruction)?.registerA
private fun Method.hasString(text: String) = implementation?.instructions?.any {
    (it.ref() as? StringReference)?.string == text
} == true

// The two 26.49.3 APKs use different R8 names, including for AppState/SelectorProps.
// Match immutable classes first. Only promote methods that actually need editing.
private fun BytecodePatchContext.classesIn(path: String): List<ClassDef> {
    val found = mutableListOf<ClassDef>()
    val prefix = if (path.startsWith(FLUX)) path else MODULES + path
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
    description = "Hide promotional gift guides in the inbox and sidebar. Keep Wishlists available.", default = true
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
        // The sidebar has its own showGiftGuidesBanner flag. Override only this
        // result so the sidebar omits the entire row, including its spacing.
        // The shared gift guide selector and the Wishlists shortcut stay intact.
        val sidebar = findSites("sidebarcompose/uimodel/SidebarComposableUiModel;",
            "sidebar gift guide", 1) { m ->
            if (m.name != "getPropsFromState" || m.parameterTypes.size != 2)
                return@findSites emptyList()
            val code = m.implementation?.instructions?.toList() ?: return@findSites emptyList()
            code.indices.filter { i ->
                if (i == 0 || code[i].opcode != Opcode.MOVE_RESULT ||
                    code[i - 1].opcode != Opcode.INVOKE_STATIC) return@filter false
                val call = code[i - 1].ref() as? MethodReference ?: return@filter false
                call.definingClass.startsWith(MODULES + "wishlist/giftguides/") &&
                    call.returnType == "Z" && call.parameterTypes.size == 2 &&
                    call.parameterTypes[0].toString() == FLUX + "state/m;" &&
                    call.parameterTypes[1].toString() == m.parameterTypes[1].toString()
            }
        }.single()
        val flag = sidebar.method.implementation!!.instructions[sidebar.index].register()!!
        site.method.replaceInstruction(site.index, "nop")
        sidebar.method.replaceInstruction(sidebar.index, "const/16 v$flag, 0x0")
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

private fun Method.sidebarAdds(type: String): List<Int> {
    val code = implementation?.instructions?.toList() ?: return emptyList()
    return code.indices.filter { i ->
        val add = code[i]
        if (add.opcode != Opcode.INVOKE_VIRTUAL && add.opcode != Opcode.INVOKE_INTERFACE)
            return@filter false
        val ref = add.ref() as? MethodReference ?: return@filter false
        ref.name == "add" && ref.returnType == "Z" &&
            ref.parameterTypes.singleOrNull()?.toString() == "Ljava/lang/Object;" &&
            code.getOrNull(i + 1)?.opcode != Opcode.MOVE_RESULT &&
            code.produces(i - 1, type, (add as FiveRegisterInstruction).registerD)
    }
}

val yahooMenuPatch = bytecodePatch(
    name = "Hide Upgrade in the sidebar",
    description = "Remove the Upgrade offer from the account menu. Keep paid plan controls, Settings and Notifications.",
    default = true
) {
    category("Ads")
    compatibleWith(COMPATIBILITY_YAHOO_MAIL)
    execute {
        val orbit = itemType("orbitsidebar/composables/", "OrbitUpgradeSideBarItem(isMailPlus=")
        val classic = itemType("sidebarcompose/composables/mailplus/", "UpgradePlusSidebarItem(canShowDivider=")
        val path = "sidebarcompose/uimodel/"
        val (method, index) = findSites(path, "Orbit Upgrade", 1) { it.sidebarAdds(orbit) }.single()
        val offers = findSites(path, "classic Upgrade", 2) { it.sidebarAdds(classic) }

        // Orbit uses one item for Upgrade, Your plan and Mail Plus. The first two
        // constructor arguments distinguish Plus/Starter subscribers from free accounts.
        val code = method.implementation!!.instructions
        val ctor = code[index - 1]
        if (ctor.opcode != Opcode.INVOKE_DIRECT_RANGE ||
            (ctor.ref() as MethodReference).parameterTypes.map { it.toString() } != List(5) { "Z" } ||
            code[index + 1].opcode != Opcode.NEW_INSTANCE)
            throw PatchException("Yahoo sidebar plan controls changed")
        val first = (ctor as RegisterRangeInstruction).startRegister + 1
        method.addInstructionsWithLabels(index, """
            if-nez v$first, :keep_plan
            if-eqz v${first + 1}, :settings
        """.trimIndent(),
            ExternalLabel("keep_plan", code[index]),
            ExternalLabel("settings", code[index + 1])
        )
        // Classic has a dedicated Upgrade type and a separate Manage item.
        offers.forEach { it.method.replaceInstruction(it.index, "nop") }
    }
}

private val plannerIntroductions = setOf(
    "ORBIT_PLANNER_ONBOARDING", "PLANNER_ONBOARDING",
    "PLANNER_FAB_ONBOARDING_TOOLTIP", "PLANNER_STAR_ONBOARDING_TOOLTIP"
)

// Change only the four eligibility results inside the email onboarding selector.
// Keep direct navigation, reminder controls and normal task/calendar actions untouched.
private fun Method.plannerGates(): List<Int> {
    if (parameterTypes.size != 3 || returnType != parameterTypes.first().toString() ||
        !returnType.startsWith(FLUX)) return emptyList()
    val code = implementation?.instructions?.toList() ?: return emptyList()
    val gates = mutableMapOf<String, Int>()
    for ((i, load) in code.withIndex()) {
        if (load.opcode != Opcode.SGET_OBJECT) continue
        val field = load.ref() as? FieldReference ?: continue
        if (field.type != returnType || field.name !in plannerIntroductions) continue
        // One build loads a time constant between the enum and comparison.
        val cmp = i + if (code.getOrNull(i + 1)?.opcode == Opcode.CONST_WIDE_32) 2 else 1
        val branch = code.getOrNull(cmp) as? TwoRegisterInstruction ?: continue
        if (branch.opcode != Opcode.IF_NE || branch.registerB != load.register()) continue
        val invoke = code.getOrNull(cmp + 3) as? FiveRegisterInstruction ?: continue
        val call = (invoke as Instruction).ref() as? MethodReference ?: continue
        if (invoke.opcode != Opcode.INVOKE_STATIC || invoke.registerC != branch.registerA ||
            call.returnType != "Z" || call.parameterTypes.firstOrNull()?.toString() != returnType) continue
        val result = code.getOrNull(cmp + 4) ?: continue
        val skip = code.getOrNull(cmp + 5) ?: continue
        if (result.opcode != Opcode.MOVE_RESULT || skip.opcode != Opcode.IF_EQZ ||
            result.register() != skip.register()) continue
        if (gates.put(field.name, cmp + 4) != null) return emptyList()
    }
    return if (gates.keys == plannerIntroductions) gates.values.toList() else emptyList()
}

val yahooPlannerPatch = bytecodePatch(
    name = "Hide Planner introductions",
    description = "Skip the Planner invitation and introductory tips. Planner stays in the menu.",
    default = true
) {
    category("Interface")
    compatibleWith(COMPATIBILITY_YAHOO_MAIL)
    execute {
        val sites = findSites(FLUX + "state/", "Planner introduction", plannerIntroductions.size) {
            it.plannerGates()
        }
        for ((method, index) in sites) {
            val result = method.implementation!!.instructions[index].register()!!
            method.replaceInstruction(index, "const/16 v$result, 0x0")
        }
    }
}

// The normal email header and the compact recommendations view both ask this
// contextual state whether a deal card belongs above the opened message.
val yahooDealsPatch = bytecodePatch(
    name = "Hide deal summaries",
    description = "Hide retailer deal cards above opened emails on this device. Leave the message and Yahoo account settings unchanged.",
    default = true
) {
    category("Ads")
    compatibleWith(COMPATIBILITY_YAHOO_MAIL)
    execute {
        val site = findSites("deals/contextualstates/", "message deal card", 1) { m ->
            if (m.returnType != "Z" || m.parameterTypes.size != 2) return@findSites emptyList()
            val code = m.implementation?.instructions?.toList() ?: return@findSites emptyList()
            if (code.none { it.opcode == Opcode.INSTANCE_OF &&
                    (it.ref() as? TypeReference)?.type?.startsWith(MODULES + "messageread/contextualstates/") == true })
                return@findSites emptyList()
            code.indices.mapNotNull { i ->
                val load = code[i]
                if (load.opcode != Opcode.SGET_OBJECT ||
                    (load.ref() as? FieldReference)?.name != "DEAL_RECOMMENDATIONS" || i + 7 >= code.size)
                    return@mapNotNull null
                val call = code[i + 1]
                val zero = code[i + 3]
                if (call.opcode != Opcode.INVOKE_STATIC || (call.ref() as? MethodReference)?.returnType != "Z" ||
                    (call as? FiveRegisterInstruction)?.registerC != load.register() ||
                    code[i + 2].opcode != Opcode.MOVE_RESULT ||
                    zero.opcode != Opcode.CONST_4 || (zero as NarrowLiteralInstruction).narrowLiteral != 0 ||
                    code[i + 4].opcode != Opcode.IF_NEZ || code[i + 5].opcode != Opcode.IF_NEZ ||
                    code[i + 6].opcode != Opcode.IF_NEZ || code[i + 6].register() != code[i + 2].register() ||
                    code[i + 7].opcode != Opcode.GOTO_16 ||
                    code.last().opcode != Opcode.RETURN || code.last().register() != zero.register())
                    return@mapNotNull null
                i + 6
            }
        }.single()
        // Fall through to Yahoo's normal no-card return. No preference writes or API calls.
        site.method.replaceInstruction(site.index, "nop")
    }
}

// The inbox pager checks this value only after its visible message count changes.
// Keep the native bounds checks, the account setting and all mailbox actions intact.
private fun Method.pagerChoice(): List<Int> {
    if (returnType != "V" || parameterTypes.size != 2) return emptyList()
    val code = implementation?.instructions?.toList() ?: return emptyList()
    val choices = code.indices.mapNotNull { i ->
        if (code[i].opcode != Opcode.SGET_OBJECT) return@mapNotNull null
        val field = code[i].ref() as? FieldReference ?: return@mapNotNull null
        if (field.name !in setOf("ReturnToFolder", "ShowNext", "ShowPrevious")) return@mapNotNull null
        val getId = code.getOrNull(i + 1)?.ref() as? MethodReference ?: return@mapNotNull null
        if (getId.name != "getId" || getId.definingClass != field.type || getId.returnType != "I")
            return@mapNotNull null
        i to field
    }
    if (choices.map { it.second.name } != listOf("ReturnToFolder", "ShowNext", "ShowPrevious") ||
        choices.map { it.second.type }.distinct().size != 1) return emptyList()
    val index = choices.first().first - 1
    val value = code.getOrNull(index) ?: return emptyList()
    val getter = code.getOrNull(index - 1)?.ref() as? MethodReference ?: return emptyList()
    if (value.opcode != Opcode.MOVE_RESULT || getter.returnType != "I" ||
        !getter.definingClass.startsWith(definingClass.dropLast(1) + "$")) return emptyList()
    // All three branches must test the same integer. The first also loads a sentinel.
    for ((i, _) in choices) {
        val branchIndex = if (code.getOrNull(i+3)?.opcode == Opcode.CONST_4) i+4 else i+3
        val branch = code.getOrNull(branchIndex) as? TwoRegisterInstruction ?: return emptyList()
        if (branch.opcode != Opcode.IF_NE || branch.registerA != value.register() ||
            branch.registerB != code[i+2].register()) return emptyList()
    }
    return listOf(index)
}

val yahooNavigationPatch = bytecodePatch(
    name = "Customize message navigation",
    description = "Choose where to go after removing the open message from the list. Set this in Morphe before patching.",
    default = true
) {
    category("Interface")
    compatibleWith(COMPATIBILITY_YAHOO_MAIL)
    val choices = mapOf(
        "Use Yahoo default" to "inherit",
        "Return to folder" to "folder",
        "Open next message" to "next",
        "Open previous message" to "previous"
    )
    val destination = stringOption(
        key = "afterMessage",
        default = "inherit",
        values = choices,
        title = "After deleting or moving a message",
        description = "Applies on this device. Repatch to change the selection.",
        required = true
    ) { it in choices.values }

    execute {
        // These IDs are the constructor arguments of ReturnToFolder, ShowPrevious and
        // ShowNext in both Yahoo 26.49.3 APKs, independent of enum ordering.
        val id = when (destination.value) {
            "inherit" -> return@execute
            "folder" -> 0
            "next" -> 2
            "previous" -> 1
            else -> throw PatchException("Unknown afterMessage value")
        }
        val (method, index) = findSites(
            "emaillist/composables/EmailListComposableUiModel;", "message navigation", 1
        ) { it.pagerChoice() }.single()
        val reg = method.implementation!!.instructions[index].register()!!
        method.replaceInstruction(index, "const/16 v$reg, $id")
    }
}

// The merged folder list feeds rows, the message pager and multi-select. Filter
// this projection before de-duplication, leaving the backing mailbox untouched.
internal fun BytecodePatchContext.installDomainFilter() {
    val source = itemType("coremail/contextualstates/", "EmailDataSrcContextualState(folderId=")
    val message = itemType("emaillist/", "MessageItem(mailboxYid=")
    val thread = itemType("emaillist/", "ConversationItem(mailboxYid=")
    val recipients = itemType("coremail/state/", "MessageRecipients(fromList=")
    val contact = itemType("coremail/state/", "MessageRecipient(email=")
    val list = "Ljava/util/List;"
    // Resolve the first flag after isSentByMe in the generated data class.
    val own = classesIn(message).single().methods.single { it.name == "toString" }
        .implementation!!.instructions.toList().dropWhile {
            (it.ref() as? StringReference)?.string != ", isSentByMe="
        }.firstOrNull { it.opcode == Opcode.IGET_BOOLEAN }?.ref() as? FieldReference
        ?: throw PatchException("Yahoo Mail: missing self-sender flag")
    fun requireFields(owner: String, vararg fields: Pair<String, String>) {
        val actual = classesIn(owner).single().fields.associate { it.name to it.type }
        if (fields.any { actual[it.first] != it.second })
            throw PatchException("Yahoo Mail: changed domain filter model in $owner")
    }
    requireFields(source, "d" to list, "e" to list)
    requireFields(message, "P" to recipients, own.name to "Z")
    requireFields(thread, "Q" to list)
    requireFields(recipients, "fromList" to list)
    requireFields(contact, "email" to "Ljava/lang/String;")
    val names = listOf(message, thread, contact).joinToString(",") {
        it.substring(1, it.length - 1).replace('/', '.')
    } + "," + own.name
    val (method, index) = findSites("emaillist/", "inbox domain filter", 1) { m ->
        if (m.returnType != "Ljava/util/ArrayList;" || m.parameterTypes.size != 3 ||
            m.parameterTypes[0].toString() != source || m.accessFlags and 8 == 0) return@findSites emptyList()
        val code = m.implementation?.instructions?.toList() ?: return@findSites emptyList()
        if (code.none { (it.ref() as? FieldReference)?.name == "DEALS_INSIDE_TAG" }) return@findSites emptyList()
        code.indices.filter { i ->
            // v4 and v5 are overwritten on all paths, before use, by the
            // ArrayList constructor and the first hasNext result respectively.
            i >= 2 && i + 5 < code.size &&
                (code[i - 1].ref() as? MethodReference)?.definingClass == "Ljava/util/HashSet;" &&
                code[i].opcode == Opcode.NEW_INSTANCE && code[i].register() == 4 &&
                (code[i].ref() as? TypeReference)?.type == "Ljava/util/ArrayList;" &&
                (code[i + 2].ref() as? MethodReference)?.name == "iterator" &&
                (code[i + 2] as? FiveRegisterInstruction)?.registerC == 0 &&
                (code[i + 4].ref() as? MethodReference)?.name == "hasNext" &&
                code[i + 5].opcode == Opcode.MOVE_RESULT && code[i + 5].register() == 5
        }
    }.single()
    method.addInstructions(index, """
        move-object/from16 v4, p0
        const-string/jumbo v5, "$names"
        invoke-static {v0, v4, v5}, Lorg/ungoogled/addon/yahoo/DomainFilter;->filter(Ljava/util/List;Ljava/lang/Object;Ljava/lang/String;)Ljava/util/List;
        move-result-object v0
    """.trimIndent())
}

// Yahoo's two keyword parsers differ in how they escape search operators.
// Expand only our selfmail:address term at their shared entry point.
internal fun BytecodePatchContext.installSelfSearch() {
    val site = findSites(FLUX + "apiclients/", "self-mail search", 1) { m ->
        if (m.returnType != "Ljava/lang/String;" || (m.accessFlags and 8) == 0 ||
            m.parameterTypes.map { it.toString() } != listOf("Ljava/util/Set;", "Z"))
            return@findSites emptyList()
        val impl = m.implementation ?: return@findSites emptyList()
        val code = impl.instructions.toList()
        if (impl.registerCount != 11 || code.size < 80 || code[0].opcode != Opcode.INVOKE_INTERFACE ||
            (code[0].ref() as? MethodReference)?.name != "isEmpty" ||
            (code[0] as? FiveRegisterInstruction)?.registerC != 9 ||
            code[1].opcode != Opcode.MOVE_RESULT || code[1].register() != 0 ||
            code[5].opcode != Opcode.IF_NEZ || code[5].register() != 10 ||
            !m.hasString(" ") || code.none { (it.ref() as? MethodReference)?.name == "getEntries" })
            return@findSites emptyList()
        listOf(0)
    }.single()
    val entry = site.method.implementation!!.instructions[0]
    site.method.addInstructionsWithLabels(0, """
        invoke-static {v9}, Lorg/ungoogled/addon/yahoo/SelfMail;->query(Ljava/util/Set;)Ljava/lang/String;
        move-result-object v0
        if-eqz v0, :normal_search
        return-object v0
    """.trimIndent(), ExternalLabel("normal_search", entry))
}

// Yahoo's single Flux store owns the live navigation stack. Keep only a weak
// reference and resolve its top page when the user explicitly asks for a reminder.
internal fun BytecodePatchContext.installReplyHooks() {
    val target = "Lorg/ungoogled/addon/yahoo/ReplyTarget;"
    val store = findSites(FLUX + "store/i;", "mail state store", 1) { m ->
        if (m.name != "<init>" || !m.hasString("BackgroundActionExecutorContext"))
            return@findSites emptyList()
        val code = m.implementation?.instructions?.toList() ?: return@findSites emptyList()
        if (code.last().opcode != Opcode.RETURN_VOID || code.none {
                it.opcode == Opcode.IPUT_OBJECT && (it.ref() as? FieldReference)?.name == "h" &&
                    (it as TwoRegisterInstruction).registerB == 0
            }) return@findSites emptyList()
        listOf(code.lastIndex)
    }.single()
    store.method.addInstructions(store.index, "invoke-static {p0}, ${target}->attach(Ljava/lang/Object;)V")

    // This method has completed the send request and built the result. v0 is dead
    // immediately before the return. p2 still holds SelectorProps (mailbox).
    val sent = findSites("mailcompose/appscenarios/", "send result", 1) { m ->
        if (m.parameterTypes.size != 4 || m.returnType != "Ljava/lang/Object;" ||
            m.parameterTypes[0].toString() != FLUX + "state/m;" ||
            !m.parameterTypes[1].toString().startsWith(FLUX + "state/") ||
            m.accessFlags and 8 != 0 || !m.hasString("/send?")) return@findSites emptyList()
        val code = m.implementation?.instructions?.toList() ?: return@findSites emptyList()
        val end = code.lastIndex
        val ctor = code.getOrNull(end - 1) as? RegisterRangeInstruction ?: return@findSites emptyList()
        if (ctor.opcode != Opcode.INVOKE_DIRECT_RANGE || ctor.startRegister != 2 ||
            (ctor.ref() as? MethodReference)?.definingClass != MODULES + "coremail/actions/SendMessageResultActionPayload;" ||
            code.last().opcode != Opcode.RETURN_OBJECT || code.last().register() != 2)
            return@findSites emptyList()
        listOf(end)
    }.single()
    sent.method.addInstructions(sent.index, """
        move-object/from16 v0, p2
        invoke-static {v0, v2}, ${target}->sent(Ljava/lang/Object;Ljava/lang/Object;)V
    """.trimIndent())
}
