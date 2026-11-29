package dev.twitchpatches.patches.twitch.ui

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import dev.twitchpatches.patches.twitch.shared.*

private const val STREAM = "Ltv/twitch/android/models/PartialStreamModel;"

// The experiment helper that decides between the classic and the vertical theatre.
private object VerticalFormatFingerprint : Fingerprint(
    returnType = "Z",
    parameters = listOf("Ltv/twitch/android/models/Playable;"),
    filters = listOf(methodCall(definingClass = STREAM, name = "isVerticalOrDualFormat")),
)

internal fun BytecodePatchContext.disableNativeVerticalView() {
    val owner = VerticalFormatFingerprint.originalClassDef
    val launch = owner.methods.filter { method ->
        val params = method.parameterTypes.map { it.toString() }
        method.returnType == "Z" && params.size == 4 && params[0] == "Ljava/lang/String;" &&
            params[1].startsWith("L") && params[2] == "Z" && params[3] == "Z" && method.implementation != null
    }.uniqueHook("vertical theatre launch decision")
    val available = launch.references().filterIsInstance<MethodReference>().filter {
        it.definingClass == owner.type && it.parameterTypes.isEmpty() && it.returnType == "Z"
    }.distinctBy { it.toString() }.uniqueHook("vertical theatre availability")
    val gate = owner.methods.filter { it.name == available.name && it.parameterTypes.isEmpty() && it.returnType == "Z" }
        .uniqueHook("vertical theatre availability definition")
    // Both results are filtered at their returns; the availability getter has no spare register.
    listOf<Method>(launch, gate).forEach { target ->
        val method = mutableClassDefBy(owner.type).methods.single { it.reference == target.reference }
        val returns = method.code().withIndex().filter { it.value.opcode == Opcode.RETURN }
        require(returns.isNotEmpty()) { "UI settings: vertical theatre gate has no boolean result." }
        returns.map { it.index to (it.value as OneRegisterInstruction).registerA }.asReversed().forEach { (index, register) ->
            method.insertBeforeWithLabels(index, """
                invoke-static/range {v$register .. v$register}, $UI_SETTINGS->verticalView(Z)Z
                move-result v$register
            """)
        }
    }
}
