package dev.twitchpatches.patches.twitch.shared

import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/** The `end(false)` call that a no-argument replaceable-group end shim forwards to, if [method] is such a shim. */
internal fun composeGroupEndTarget(method: Method, concrete: String): MethodReference? {
    if (!method.isInstance(emptyList(), "V") || method.definingClass != concrete) return null
    val code = method.code()
    val self = (method.implementation?.registerCount ?: return null) - 1
    val literal = code.getOrNull(0) as? NarrowLiteralInstruction ?: return null
    val call = code.getOrNull(1) as? FiveRegisterInstruction ?: return null
    val target = (call as? ReferenceInstruction)?.reference as? MethodReference ?: return null
    return target.takeIf {
        code.size == 3 && code[0].opcode == Opcode.CONST_4 && literal.narrowLiteral == 0 &&
            code[1].opcode == Opcode.INVOKE_VIRTUAL && call.registerCount == 2 && call.registerC == self &&
            call.registerD == (code[0] as OneRegisterInstruction).registerA && code[2].opcode == Opcode.RETURN_VOID &&
            it.definingClass == concrete && it.parameterTypes == listOf("Z") && it.returnType == "V"
    }
}

/**
 * Resolves the composer's no-argument replaceable-group end. Twitch 31.x calls it directly after the group start;
 * from 32.1 R8 inlines it as `end(false)`, so the first no-argument call after the start is an unrelated node call.
 */
internal fun BytecodePatchContext.composeGroupEnd(concrete: String, renderer: Method, start: MethodReference): MethodReference {
    val shims = classDefBy(concrete).methods.filter { composeGroupEndTarget(it, concrete) != null }
    val startIndex = renderer.code().indexOfFirst { (it as? ReferenceInstruction)?.reference?.toString() == start.toString() }
    val direct = renderer.code().drop(startIndex + 1).mapNotNull { (it as? ReferenceInstruction)?.reference as? MethodReference }
        .firstOrNull { it.definingClass == concrete && it.parameterTypes.isEmpty() && it.returnType == "V" }
    // Every shim is `end(false)`; prefer the one the renderer calls when it still calls one directly.
    if (shims.isEmpty() || shims.map { composeGroupEndTarget(it, concrete).toString() }.distinct().size != 1)
        throw PatchException("Twitch patches: expected one native composition group end, found ${shims.size}.")
    return shims.firstOrNull { it.toString() == direct?.toString() } ?: shims.first()
}
