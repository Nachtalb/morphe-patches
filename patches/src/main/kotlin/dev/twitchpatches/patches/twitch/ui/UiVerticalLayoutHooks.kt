package dev.twitchpatches.patches.twitch.ui

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.literal
import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import dev.twitchpatches.patches.twitch.reload.nativeReloadMethod
import dev.twitchpatches.patches.twitch.shared.*

private class ViewLayoutSelectorFingerprint(splitId: Long) : Fingerprint(
    returnType = "V",
    filters = listOf(literal(splitId)),
)

internal fun BytecodePatchContext.restoreVerticalLayoutControls(contract: UiCompositionContract) {
    val selector = ViewLayoutSelectorFingerprint(uiResourceIds.getValue("string/view_mode_classic_split")).matchAll()
        .map { it.originalMethod }
        .filter { method ->
            method.returnType == "V" && method.parameterTypes.size == 7 &&
                method.parameterTypes[4].toString() == contract.composer && method.references().any {
                    it is FieldReference && it.name == "VerticalView"
                }
        }.uniqueHook("native view layout selector")
    val vertical = classDefBy(selector.parameterTypes[1].toString()).fields.filter { it.name == "VerticalView" &&
        it.type == selector.parameterTypes[1] }.uniqueHook("native Vertical View identity")
    val target = contract.vertical
    val callback = selector.parameterTypes[2]
    require(target.parameterTypes[10] == callback && target.parameterTypes[24] == contract.composer &&
        target.parameterTypes.none { it == "J" || it == "D" }) { "UI settings: vertical layout callback contract changed." }
    val code = target.code()
    val volumeIndex = code.withIndex().filter { (_, instruction) ->
        val ref = (instruction as? ReferenceInstruction)?.reference as? MethodReference
        ref?.parameterTypes == listOf("Z", callback, contract.composer, "I") && ref.returnType == "V"
    }.uniqueHook("vertical volume position").index
    val endTarget = composeGroupEndTarget(classDefBy(contract.end.definingClass).methods
        .single { it.reference == contract.end.toString() }, contract.concrete)
        ?: error("UI settings: native composition group end changed.")
    val addresses = code.runningFold(0) { address, instruction -> address + instruction.codeUnits }
    fun calls(index: Int, reference: String) =
        ((code.getOrNull(index) as? ReferenceInstruction)?.reference as? MethodReference)?.toString() == reference
    fun writes(index: Int, register: Int) = code.getOrNull(index)?.let {
        it.opcode.setsRegister() && (it as? OneRegisterInstruction)?.registerA == register
    } == true
    // Twitch 31.x: start(key); end(); <parent end>; the next instruction reuses the key register.
    // Twitch 32.1: const/4 vZ, 0; start(key); end(vZ = false); goto -> instruction reusing the key register.
    fun emptySlot(index: Int): Boolean {
        val group = code[index] as? FiveRegisterInstruction ?: return false
        val key = code.getOrNull(index - 1) as? OneRegisterInstruction ?: return false
        if (!calls(index, contract.start.toString()) || group.registerCount != 2 || code[index - 1].opcode != Opcode.CONST ||
            key.registerA != group.registerD || key.registerA == group.registerC) return false
        val end = code.getOrNull(index + 1) as? FiveRegisterInstruction ?: return false
        if (calls(index + 1, contract.end.toString())) {
            return end.registerC == group.registerC && writes(index + 3, key.registerA) &&
                ((code.getOrNull(index + 2) as? ReferenceInstruction)?.reference as? MethodReference)?.let {
                    it.definingClass == contract.concrete && it.parameterTypes.isEmpty() && it.returnType == "V" &&
                        it.toString() != contract.end.toString()
                } == true
        }
        val zero = code.getOrNull(index - 2)
        val jump = code.getOrNull(index + 2) as? OffsetInstruction ?: return false
        val target = addresses.indexOf(addresses[index + 2] + jump.codeOffset)
        return calls(index + 1, endTarget.toString()) && end.registerCount == 2 && end.registerC == group.registerC &&
            zero?.opcode == Opcode.CONST_4 && (zero as NarrowLiteralInstruction).narrowLiteral == 0 &&
            (zero as OneRegisterInstruction).registerA == end.registerD && end.registerD != key.registerA &&
            code[index + 2].opcode in setOf(Opcode.GOTO, Opcode.GOTO_16, Opcode.GOTO_32) && target in code.indices &&
            writes(target, key.registerA)
    }
    val slots = code.withIndex().filter { (index, _) -> index >= 2 && emptySlot(index) }
        .filter { (index, _) -> index < volumeIndex && code.take(index).any {
        val ref = (it as? ReferenceInstruction)?.reference as? MethodReference
        ref?.definingClass == target.definingClass && ref.parameterTypes == listOf("I", contract.composer, callback, callback, "Z")
    } }.uniqueHook("empty vertical layout control slot")
    val parameters = requireNotNull(target.implementation).registerCount - target.parameterTypes.size
    require(code.take(slots.index).none { it.opcode.setsRegister() && it is OneRegisterInstruction &&
        it.registerA == parameters + 10 }) { "UI settings: vertical layout callback is overwritten." }
    val group = slots.value as FiveRegisterInstruction
    val key = code[slots.index - 1] as OneRegisterInstruction
    val owner = mutableClassDefBy("Ldev/twitchpatches/extension/ui/UiComposeBridge;")
    val render = nativeReloadMethod(owner.type, "verticalLayoutControls", listOf(callback.toString(), contract.composer), "V", 9, """
        const/4 v0, 0x0
        sget-object v1, $vertical
        move-object v2, p0
        const/4 v3, 0x0
        move-object v4, p1
        const/16 v5, 0x30
        const/16 v6, 0x9
        invoke-static/range {v0 .. v6}, ${selector.reference}
        return-void
    """, static = true)
    owner.methods.add(render)
    mutableClassDefBy(target.definingClass).methods.single { it.reference == target.reference }
        .addInstructions(slots.index + 1, """
            move-object/from16 v${key.registerA}, p10
            invoke-static {v${key.registerA}, v${group.registerC}}, ${render.reference}
        """)
}
