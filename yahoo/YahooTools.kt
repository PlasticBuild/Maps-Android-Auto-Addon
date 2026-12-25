// SPDX-License-Identifier: GPL-3.0
package app.jofslash.patches.yahoomail.ads

import app.jofslash.patches.shared.editManifest
import app.jofslash.patches.shared.setMetaData
import app.jofslash.patches.yahoomail.shared.Constants.COMPATIBILITY_YAHOO_MAIL
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.Opcode
import java.util.function.Supplier
import org.w3c.dom.Element

private const val TOOLS = "org.ungoogled.addon.yahoo."
private val localSettingsPrivacy = resourcePatch {
    execute {
        document("res/xml/backup.xml").use { doc ->
            val root = doc.documentElement
            if (root.tagName != "full-backup-content") throw PatchException("Yahoo backup rules changed")
            root.appendChild(doc.createElement("exclude").apply {
                setAttribute("domain", "sharedpref")
                setAttribute("path", "local_mail_tools.xml")
            })
        }
    }
}

private val localToolsExtension = bytecodePatch {
    dependsOn(localSettingsPrivacy)
    extendWith(Supplier {
        object {}.javaClass.getResourceAsStream("/extensions/yahoo-mail-tools.mpe")
            ?: throw PatchException("Yahoo Mail tools extension is missing")
    })
    execute {
        // Some standalone installations use BasicActivity as a launcher before
        // switching to MailPlusPlusActivity. The split build lacks BasicActivity.
        val main = "Lcom/yahoo/mail/ui/activities/MailPlusPlusActivity;"
        val basic = "Lcom/yahoo/mail/ui/activities/BasicActivity;"
        val activities = mutableSetOf<String>()
        classDefForEach { if (it.type == main || it.type == basic) activities += it.type }
        if (main !in activities) throw PatchException("Yahoo Mail main activity missing")
        for (type in activities) {
            val method = mutableClassDefBy(type).methods.singleOrNull {
                it.name == "onCreate" && it.parameterTypes.map { p -> p.toString() } == listOf("Landroid/os/Bundle;")
            } ?: throw PatchException("Unsupported Yahoo activity $type")
            val end = method.implementation!!.instructions.withIndex().singleOrNull {
                it.value.opcode == Opcode.RETURN_VOID
            } ?: throw PatchException("Unsupported Yahoo activity exit $type")
            method.addInstructions(end.index,
                "invoke-static/range {p0 .. p0}, Lorg/ungoogled/addon/yahoo/MailTools;->attach(Landroid/app/Activity;)V")
        }
    }
}

private fun feature(key: String) = resourcePatch {
    execute {
        editManifest { doc ->
            doc.setMetaData(TOOLS + key, "true")
            if (key == "reminders") {
                val app = doc.getElementsByTagName("application").item(0) as Element
                val receiver = doc.createElement("receiver")
                receiver.setAttribute("android:name", TOOLS + "ReminderReceiver")
                receiver.setAttribute("android:exported", "false")
                val filter = doc.createElement("intent-filter")
                for (action in listOf("BOOT_COMPLETED", "MY_PACKAGE_REPLACED")) {
                    filter.appendChild(doc.createElement("action").apply {
                        setAttribute("android:name", "android.intent.action." + action)
                    })
                }
                receiver.appendChild(filter)
                app.appendChild(receiver)
            }
        }
    }
}

val emailsToMyselfPatch = bytecodePatch(
    name = "Emails to Myself",
    description = "Find mail you sent to yourself with Yahoo search from the movable Mail tools menu.",
    default = true
) {
    category("Interface")
    compatibleWith(COMPATIBILITY_YAHOO_MAIL)
    dependsOn(localToolsExtension, feature("self"))
    execute { installSelfSearch() }
}

val localDomainsPatch = bytecodePatch(
    name = "Local domain blocking",
    description = "Hide matching inbox rows using the Mail tools menu. Delivery and notifications are unchanged.",
    default = true
) {
    category("Privacy")
    compatibleWith(COMPATIBILITY_YAHOO_MAIL)
    dependsOn(localToolsExtension, feature("domains"))
    execute { installDomainFilter() }
}

val localRemindersPatch = bytecodePatch(
    name = "Reply reminders",
    description = "Set a local reminder on an open email from Mail tools. Requires notifications for Yahoo Mail.",
    default = true
) {
    category("Interface")
    compatibleWith(COMPATIBILITY_YAHOO_MAIL)
    dependsOn(localToolsExtension, feature("reminders"))
    execute { installReplyHooks() }
}
