package dev.twitchpatches.patches.twitch.ads

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderSwitchPayload
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import dev.twitchpatches.patches.twitch.shared.*

internal data class BrowseNoFill(val empty: MethodReference, val single: MethodReference)

internal fun browseNoFill(method: Method): BrowseNoFill {
    val code = method.code()
    return code.indices.mapNotNull { index ->
        val empty = (code[index] as? ReferenceInstruction)?.reference as? MethodReference ?: return@mapNotNull null
        if (code[index].opcode != Opcode.INVOKE_STATIC ||
            empty.definingClass != $$"Ltv/twitch/android/util/Optional$Companion;" ||
            empty.parameterTypes.isNotEmpty() || empty.returnType != "Ltv/twitch/android/util/Optional;")
            return@mapNotNull null
        val move = code.getOrNull(index + 1) as? OneRegisterInstruction ?: return@mapNotNull null
        val call = code.getOrNull(index + 2) as? FiveRegisterInstruction ?: return@mapNotNull null
        val single = (call as? ReferenceInstruction)?.reference as? MethodReference ?: return@mapNotNull null
        val result = code.getOrNull(index + 3) as? OneRegisterInstruction ?: return@mapNotNull null
        val exit = code.getOrNull(index + 4) ?: return@mapNotNull null
        // 32.x merges the request into a switch lambda whose cases share one return.
        val returns = exit.opcode == Opcode.RETURN_OBJECT && (exit as OneRegisterInstruction).registerA == result.registerA ||
            exit.opcode in setOf(Opcode.GOTO, Opcode.GOTO_16, Opcode.GOTO_32)
        if (move.opcode != Opcode.MOVE_RESULT_OBJECT || call.opcode != Opcode.INVOKE_STATIC ||
            call.registerCount != 1 || call.registerC != move.registerA ||
            single.definingClass != "Lio/reactivex/u;" || single.parameterTypes != listOf("Ljava/lang/Object;") ||
            !single.returnType.startsWith("Lio/reactivex/internal/operators/") ||
            result.opcode != Opcode.MOVE_RESULT_OBJECT || !returns) return@mapNotNull null
        BrowseNoFill(empty, single)
    }.uniqueHook("browse display-ad no-fill completion")
}

private object FollowingHeadlinerRequestFingerprint : Fingerprint(
    isStatic = false,
    parameters = listOf("Ljava/lang/Object;"),
    returnType = "Ljava/lang/Object;",
    strings = listOf("show_headliner_ad", "ad_request_format_declined"),
)

/** Entry index and scratch register of the headliner request, standalone or a merged switch case. */
private fun headlinerEntry(request: MutableMethod): Pair<Int, Int> {
    val code = request.implementation!!.instructions
    val cases = code.filterIsInstance<BuilderSwitchPayload>()
        .flatMap { payload -> payload.switchElements.map { it.target.location.index } }
    if (cases.isEmpty()) {
        if (request.implementation!!.registerCount <= 2)
            throw PatchException("Browse display ads: no local register at request entry.")
        return 0 to 0
    }
    val marker = code.indexOfFirst {
        ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "show_headliner_ad"
    }
    val start = cases.filter { it <= marker }.maxOrNull()
        ?: throw PatchException("Browse display ads: headliner request is outside its switch case.")
    val parameter = request.implementation!!.registerCount - 1
    // Inject before the case loads the request argument; that register is overwritten there on every path.
    for (index in start until marker) {
        val instruction = code[index]
        if (index > start && instruction.location.labels.isNotEmpty()) break
        if (instruction.opcode in setOf(Opcode.MOVE_OBJECT, Opcode.MOVE_OBJECT_FROM16, Opcode.MOVE_OBJECT_16)) {
            val move = instruction as TwoRegisterInstruction
            if (move.registerB == parameter && move.registerA < 16) return index to move.registerA
        }
        val kind = instruction.opcode.name.lowercase().replace('_', '-')
        if (!instruction.opcode.canContinue() || kind.startsWith("if-") || kind.endsWith("-switch")) break
    }
    throw PatchException("Browse display ads: headliner case entry changed.")
}

internal fun BytecodePatchContext.blockBrowseDisplayAds() {
    val noFill = browseNoFill(FollowingHeadlinerRequestFingerprint.originalMethod)
    val request = FollowingHeadlinerRequestFingerprint.method
    val (entry, r) = headlinerEntry(request)
    request.addInstructionsWithLabels(entry, """
        invoke-static {}, $AD_SETTINGS->displayAdsBlocked()Z
        move-result v$r
        if-eqz v$r, :original
        invoke-static {}, ${noFill.empty}
        move-result-object v$r
        invoke-static {v$r}, ${noFill.single}
        move-result-object v$r
        return-object v$r
    """, ExternalLabel("original", request.code()[entry]))
}
