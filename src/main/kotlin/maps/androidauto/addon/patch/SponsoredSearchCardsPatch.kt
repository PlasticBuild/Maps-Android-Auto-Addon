package maps.androidauto.addon.patch

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val SHAPES = "Lorg/ungoogled/ui/Shapes;"
private const val AD_DETAILS = "Lasgf;->k()Lbod;"
private const val SEARCH_RESULTS = "Lavuz;"
private const val PLACE = "Lolg;"
private const val SKIP_PLACE = "$SEARCH_RESULTS->mapsAddonHideSearchPlace($PLACE)Z"
private const val RESULT_COUNT = "$SEARCH_RESULTS->r()I"

private fun MutableMethod.skipSponsoredResult(index: Int, place: Int, scratch: Int, counter: Int) {
    val code = implementation!!.instructions
    val step = code.indices.singleOrNull { i ->
        val add = code[i]
        val back = code.getOrNull(i + 1) as? BuilderOffsetInstruction
        add.opcode == Opcode.ADD_INT_LIT8 && (add as TwoRegisterInstruction).registerA == counter &&
            add.registerB == counter && (add as NarrowLiteralInstruction).narrowLiteral == 1 &&
            back?.opcode in setOf(Opcode.GOTO, Opcode.GOTO_16, Opcode.GOTO_32) &&
            (code[back!!.target.location.index] as? ReferenceInstruction)?.reference.toString() == RESULT_COUNT
    } ?: throw PatchException("Maps search result loop changed in $this.")
    if (step <= index || code[index].location.labels.isNotEmpty()) {
        throw PatchException("Maps search result filter entry changed in $this.")
    }
    addInstructionsWithLabels(
        index,
        """
            invoke-static/range {v$place .. v$place}, $SKIP_PLACE
            move-result v$scratch
            if-nez v$scratch, :next_result
        """,
        ExternalLabel("next_result", code[step]),
    )
}

private fun Method.calls(method: String): Boolean = implementation?.instructions?.any {
    val ref = (it as? ReferenceInstruction)?.reference
    ref is MethodReference && ref.toString() == method
} == true

@Suppress("unused")
val sponsoredSearchCardsPatch = bytecodePatch(
    name = "Hide additional sponsored search cards",
    description = "Drops paid places from the phone search list when bearinmindcat's Hide sponsored content switch is on.",
    default = false,
) {
    compatibleWith(mapsCompatibility)
    dependsOn(carExtension)

    finalize {
        // The existing patch sets this marker and initializes the user's switch.
        val shapes = mutableClassDefByOrNull(SHAPES)
        val marker = shapes?.methods?.singleOrNull { it.name == "hideAdsPatched" && it.parameterTypes.isEmpty() }
        val enabled = marker?.implementation?.instructions?.firstOrNull() as? NarrowLiteralInstruction
        if (enabled?.narrowLiteral != 1 || shapes.fields.none { it.name == "HIDE_ADS" && it.type == "Z" }) {
            throw PatchException("Enable bearinmindcat's Hide ads and clutter patch with this patch.")
        }

        val rows = "Lorg/ungoogled/addon/androidauto/SearchCardRows;"
        val adapter = mutableClassDefBy(rows)
        val live = adapter.methods.single { it.name == "enabled" && it.returnType == "Z" && it.parameterTypes.isEmpty() }
        val getterCode = live.implementation!!.instructions
        check(getterCode.size == 2 && getterCode[0].opcode == Opcode.CONST_4 && getterCode[1].opcode == Opcode.RETURN)
        live.replaceInstruction(0, "sget-boolean v0, $SHAPES->HIDE_ADS:Z")

        // Read the final native height spec before RecyclerView checks its measurement cache.
        // At this point v1's last use is complete. Only the height argument is modified.
        val measure = mutableClassDefBy("Lmm;").methods.single {
            it.name == "aQ" && it.parameterTypes.joinToString("") == "Landroid/view/View;II" && it.returnType == "V"
        }
        val measureCode = measure.implementation!!.instructions
        val cache = measureCode.indexOfFirst {
            (it as? ReferenceInstruction)?.reference.toString() == "Lmm;->bq(Landroid/view/View;IILmn;)Z"
        }
        val spec = measureCode.getOrNull(cache - 2) as? Instruction35c
        val call = measureCode.getOrNull(cache) as? Instruction35c
        if (measure.implementation!!.registerCount != 12 || spec?.reference.toString() != "Lmm;->aA(IIIIZ)I" ||
            spec?.registerC != 1 || measureCode[cache - 1].opcode != Opcode.MOVE_RESULT ||
            (measureCode[cache - 1] as OneRegisterInstruction).registerA != 11 ||
            call?.registerC != 8 || call.registerD != 9 || call.registerE != 10 || call.registerF != 11 ||
            call.registerG != 0 || measureCode[cache].location.labels.isNotEmpty() ||
            measureCode.drop(cache).none { (it as? ReferenceInstruction)?.reference.toString() == "Landroid/view/View;->measure(II)V" }
        ) throw PatchException("Maps search-row measurement changed.")
        measure.addInstructions(cache, """
            iget-object v1, p0, Lmm;->u:Landroid/support/v7/widget/RecyclerView;
            invoke-static {v1, p1, p3}, $rows->heightSpec(Landroid/view/ViewGroup;Landroid/view/View;I)I
            move-result p3
        """)

        val host = classDefBy("Lcom/facebook/litho/ComponentHost;")
        val content = classDefBy("Lcom/facebook/litho/TextContent;")
        check(host.methods.any { it.name == "getTextContent" && it.returnType == content.type &&
            it.parameterTypes.isEmpty() && AccessFlags.PUBLIC.isSet(it.accessFlags) })
        check(content.methods.any { it.name == "getTextItems" && it.returnType == "Ljava/util/List;" && it.parameterTypes.isEmpty() })
        val bind = mutableClassDefBy("Lme;").methods.single {
            it.name == "vy" && it.parameterTypes.joinToString("") == "Lnf;I" && it.returnType == "V"
        }
        check(bind.implementation!!.registerCount == 8 && bind.calls("Lme;->t(Lnf;ILjava/util/List;)V") &&
            bind.implementation!!.instructions.any { (it as? ReferenceInstruction)?.reference.toString() == "Lnf;->a:Landroid/view/View;" })
        bind.addInstructions(0, """
            iget-object v0, p1, Lnf;->a:Landroid/view/View;
            invoke-static {v0}, $rows->beforeBind(Landroid/view/View;)V
        """)

        // At entry so all normal exits (including targets of conditional branches) show the status.
        mutableClassDefByOrNull("Lorg/ungoogled/ui/CustomizationActivity;")?.methods?.singleOrNull {
            it.name == "buildHidePage" && it.parameterTypes.joinToString("") == "Landroid/widget/LinearLayout;"
        }?.addInstructions(0, "invoke-static/range {p0 .. p1}, $rows->addStatus(Landroid/app/Activity;Landroid/widget/LinearLayout;)V")

        val search = mutableClassDefBy(SEARCH_RESULTS)
        val place = classDefBy(PLACE)
        val adInfo = place.methods.singleOrNull { it.name == "K" && it.parameterTypes.isEmpty() && it.returnType == "Lcbli;" }
        if (adInfo?.implementation?.instructions?.none {
                (it as? ReferenceInstruction)?.reference.toString() == "Lolg;->an:Lawxi;"
            } != false || classDefBy("Lcbli;").fields.none { it.name == "c" && it.type == "Lcblk;" } ||
            place.methods.none { it.name == "cv" && it.parameterTypes.isEmpty() && it.returnType == "Z" }
        ) throw PatchException("Maps paid place metadata changed.")

        val classifier = ImmutableMethod(
            SEARCH_RESULTS, "mapsAddonHideSearchPlace", listOf(ImmutableMethodParameter(PLACE, null, null)),
            "Z", AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, null, null, MutableMethodImplementation(2),
        ).toMutable()
        classifier.addInstructions(0, """
            sget-boolean v0, $SHAPES->HIDE_ADS:Z
            if-eqz v0, :keep
            if-eqz p0, :keep
            invoke-virtual {p0}, $PLACE->cv()Z
            move-result v0
            if-nez v0, :drop
            invoke-virtual {p0}, $PLACE->K()Lcbli;
            move-result-object v0
            if-eqz v0, :keep
            iget-object v0, v0, Lcbli;->c:Lcblk;
            if-eqz v0, :keep
            :drop
            const/4 v0, 1
            return v0
            :keep
            const/4 v0, 0
            return v0
        """)
        search.methods.add(classifier)

        // This is the indexed place loop in SearchListFragment, before its cached card and
        // placeholder paths. Keep native indices and advance the original loop for paid rows.
        val panel = mutableClassDefBy("Lavnt;").methods.single {
            it.name == "aX" && it.parameterTypes.joinToString("") == SEARCH_RESULTS && it.returnType == "V"
        }
        val panelCode = panel.implementation!!.instructions
        val panelPlace = panelCode.indices.singleOrNull { i ->
            panelCode[i].opcode == Opcode.CHECK_CAST &&
                (panelCode[i] as ReferenceInstruction).reference.toString() == PLACE &&
                (panelCode.getOrNull(i - 2) as? ReferenceInstruction)?.reference.toString() ==
                    "Laxmz;->b(Laxmz;)Ljava/io/Serializable;" &&
                (panelCode.getOrNull(i + 1) as? ReferenceInstruction)?.reference.toString() == "Lont;->d()Lons;" &&
                panelCode.getOrNull(i + 2)?.opcode == Opcode.MOVE_RESULT_OBJECT
        } ?: throw PatchException("Maps phone search-list place loop changed.")
        panel.skipSponsoredResult(
            panelPlace + 1, (panelCode[panelPlace] as OneRegisterInstruction).registerA,
            (panelCode[panelPlace + 2] as OneRegisterInstruction).registerA, counter = 15,
        )

        // The same panel also reads the alternate typed-place list from this getter.
        val typedList = search.methods.single {
            it.name == "L" && it.parameterTypes.isEmpty() && it.returnType == "Ljava/util/List;"
        }
        val typedCode = typedList.implementation!!.instructions
        val typedAdd = typedCode.indices.singleOrNull { i ->
            val add = typedCode[i] as? Instruction35c
            add?.opcode == Opcode.INVOKE_INTERFACE && add.reference.toString() == "Ljava/util/List;->add(Ljava/lang/Object;)Z" &&
                typedCode.getOrNull(i - 1)?.opcode == Opcode.MOVE_RESULT_OBJECT &&
                (typedCode.getOrNull(i - 2) as? ReferenceInstruction)?.reference.toString() == "Lavvv;->b()Lolg;" &&
                typedCode.getOrNull(i - 3)?.opcode == Opcode.IF_EQZ
        } ?: throw PatchException("Maps alternate search result list changed.")
        typedList.skipSponsoredResult(
            typedAdd, (typedCode[typedAdd] as Instruction35c).registerD,
            (typedCode[typedAdd - 3] as OneRegisterInstruction).registerA, counter = 2,
        )

        val card = mutableClassDefBy("Lauqq;").methods.singleOrNull {
            it.name == "ci" && it.parameterTypes.joinToString("") == "Lasgf;Ldxl;I" && it.returnType == "V" &&
                AccessFlags.STATIC.isSet(it.accessFlags)
        } ?: throw PatchException("Maps phone result card renderer changed.")

        // The full card delegates to the card layout. The layout's title uses k() to add
        // the paid disclosure through the About this ad renderer.
        val title = classDefBy("Lauqq;").methods.single { it.name == "cn" }
        val badge = classDefBy("Ljvx;").methods.single { it.name == "c" && it.parameterTypes.joinToString("") == "ZLdxl;I" }
        if (!card.calls("Lauqq;->cm(Lasgf;Lcugs;Lejq;Ldxl;I)V") || !title.calls(AD_DETAILS) ||
            !title.calls("Ljvx;->h(Lejq;Ljava/lang/String;ZLbod;Ldxl;I)V") ||
            badge.implementation?.instructions?.none { (it as? NarrowLiteralInstruction)?.narrowLiteral == 0x7f1401bd } != false
        ) throw PatchException("Maps Sponsored disclosure path changed.")

        val code = card.implementation ?: throw PatchException("Maps result card has no implementation.")
        val first = code.instructions.first()
        if (code.registerCount <= 3 || first.opcode == Opcode.RETURN_VOID || first.location.labels.isNotEmpty()) {
            throw PatchException("Maps result card entry changed.")
        }
        // Return before opening the Compose group. Organic rows continue through the original
        // card renderer unchanged, and all cards follow stock behavior when the switch is off.
        card.addInstructionsWithLabels(
            0,
            """
                sget-boolean v0, $SHAPES->HIDE_ADS:Z
                if-eqz v0, :native_card
                invoke-virtual/range {p0 .. p0}, $AD_DETAILS
                move-result-object v0
                if-eqz v0, :native_card
                return-void
            """,
            ExternalLabel("native_card", first),
        )
    }
}
