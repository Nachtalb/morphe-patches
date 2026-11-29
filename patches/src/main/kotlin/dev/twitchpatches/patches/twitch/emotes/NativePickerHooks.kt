package dev.twitchpatches.patches.twitch.emotes

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import dev.twitchpatches.patches.twitch.shared.*

internal const val PICKER_RUNTIME = "Ldev/twitchpatches/extension/emotes/EmotePickerRuntime;"
internal const val PICKER_BRIDGE = "Ldev/twitchpatches/extension/emotes/EmotePickerBridge;"
internal const val PICKER_LIST = "Ljava/util/List;"
internal const val PICKER_STRING = "Ljava/lang/String;"

/** Sets the smooth scroller's target position: a field before 32.1.0, a setter afterwards. */
internal data class PickerScrollTarget(val owner: String, val smali: String)

internal data class NativePickerHooks(
    val presenter: ClassDef, val start: Method, val event: Method, val delegate: Method,
    val generic: Method, val input: Method, val unlocked: Method, val model: Method,
    val header: Method, val section: Method, val entries: FieldReference,
    val state: FieldReference, val update: MethodReference, val delegateList: FieldReference,
    val layout: FieldReference, val smooth: MethodReference, val target: PickerScrollTarget,
    val scroll: MethodReference, val url: Method, val imageBinder: Method,
)

private class PickerModelFingerprint(marker: String) : Fingerprint(
    name = "toString",
    strings = listOf(marker),
)

private object NativePickerPresenterFingerprint : Fingerprint(
    name = "<init>",
    strings = listOf("createEmotePickerState"),
)

private object PickerImageHelperFingerprint : Fingerprint(
    strings = listOf(
        "https://static-cdn.jtvnw.net/emoticons/v2/",
        "/",
    ),
)

private object PickerImageUrlFingerprint : Fingerprint(
    classFingerprint = PickerImageHelperFingerprint,
    parameters = listOf("Landroid/content/Context;", PICKER_STRING, "Ljava/lang/Float;"),
    returnType = PICKER_STRING,
)

private class PickerImageBinderFingerprint(urlRef: String) : Fingerprint(
    returnType = "V",
    filters = listOf(
        methodCall(urlRef),
    ),
)

internal fun BytecodePatchContext.resolveNativePickerHooks(): NativePickerHooks {
    fun model(marker: String) = PickerModelFingerprint(marker).originalClassDef
    fun ClassDef.constructor(parameters: List<String>) = methods.filter {
        it.name == "<init>" && it.parameterTypes.map(CharSequence::toString) == parameters
    }.uniqueHook("picker $type constructor")
    val generic = model("Generic(id=")
    val input = model("EmoteMessageInput(code=")
    val unlocked = model("Unlocked(emote=")
    val emote = model("EmoteUiModel(id=")
    val header = model("EmoteHeaderNamedUiModel(loginName=")
    val section = model("EmoteUiSet(header=")
    val event = model("NewEmoteSets(emotes=")
    val presenter = NativePickerPresenterFingerprint.originalClassDef
    val start = presenter.methods.filter { method -> method.returnType == "V" &&
        method.parameterTypes.size == 2 && method.parameterTypes.first().toString() == CHANNEL_ID &&
        method.references().filterIsInstance<MethodReference>().any { it.definingClass == "Ltv/twitch/android/util/RxHelperKt;" }
    }.uniqueHook("native picker catalog subscription")
    val viewBinding = presenter.methods.filter { it.isInstance(
        listOf("Ltv/twitch/android/core/mvp/viewdelegate/BaseViewDelegate;"), "V") }
        .uniqueHook("native picker delegate binding")
    val delegateRegister = requireNotNull(viewBinding.implementation).registerCount - 1
    val delegateType = viewBinding.code().filter { it.opcode == Opcode.CHECK_CAST &&
        (it as OneRegisterInstruction).registerA == delegateRegister }.mapNotNull {
        ((it as? ReferenceInstruction)?.reference as? TypeReference)?.type
    }.uniqueHook("native picker delegate cast")
    val delegateField = viewBinding.references().filterIsInstance<FieldReference>().filter {
        it.definingClass == presenter.type && it.type == delegateType
    }.distinctBy { it.toString() }.uniqueHook("native picker delegate field")
    val delegate = classDefBy(delegateField.type).methods.filter { it.name == "<init>" &&
        it.parameterTypes.take(2).map(CharSequence::toString) == listOf("Landroid/content/Context;", "Landroid/view/View;")
    }.uniqueHook("native picker delegate constructor")
    val render = classDefBy(delegate.definingClass).methods.filter { it.isInstance(
        listOf("Ltv/twitch/android/core/mvp/viewdelegate/ViewDelegateState;"), "V") }
        .uniqueHook("native picker delegate render")
    val fields = render.references().filterIsInstance<FieldReference>()
    val layout = fields.filter { it.type == "Landroidx/recyclerview/widget/GridLayoutManager;" }.uniqueHook("picker grid layout")
    val delegateList = fields.filter { it.definingClass == delegate.definingClass && it.type == layout.definingClass }
        .uniqueHook("picker content list")
    val smooth = render.references().filterIsInstance<MethodReference>().filter {
        it.name == "<init>" && it.parameterTypes.map(CharSequence::toString) ==
            listOf("Ljava/lang/Object;", "Landroid/content/Context;", "I")
    }.uniqueHook("picker smooth scroller")
    val renderCode = render.code()
    val created = renderCode.indexOfFirst { (it as? ReferenceInstruction)?.reference?.toString() == smooth.toString() }
    val target = when (val next = renderCode.getOrNull(created + 1)) {
        null -> null
        else -> when (val ref = (next as? ReferenceInstruction)?.reference) {
            is FieldReference -> if (next.opcode == Opcode.IPUT && ref.type == "I")
                PickerScrollTarget(ref.definingClass, "iput p2, v2, $ref") else null
            is MethodReference -> if (next.opcode == Opcode.INVOKE_VIRTUAL && ref.returnType == "V" &&
                ref.parameterTypes.map(CharSequence::toString) == listOf("I"))
                PickerScrollTarget(ref.definingClass, "invoke-virtual {v2, p2}, $ref") else null
            else -> null
        }
    } ?: error("Emotes: expected one picker scroll target after the smooth scroller.")
    val scroll = render.references().filterIsInstance<MethodReference>().filter {
        it.parameterTypes.map(CharSequence::toString) == listOf(target.owner) && it.returnType == "V"
    }.distinctBy { it.toString() }.uniqueHook("picker scroll invocation")
    val state = presenter.fields.filter { it.type == "Ltv/twitch/android/core/mvp/presenter/StateMachine;" }
        .uniqueHook("picker state machine")
    val update = classDefBy(state.type).methods.filter { it.isInstance(
        listOf("Ltv/twitch/android/core/mvp/presenter/StateUpdateEvent;"), "V") }
        .uniqueHook("picker update dispatch")
    val genericConstructor = generic.methods.filter { it.name == "<init>" && it.parameterTypes.size == 4 }
        .uniqueHook("picker generic emote constructor")
    val assetType = genericConstructor.parameterTypes[2].toString()
    val descriptor = emote.methods.filter { it.name == "<init>" && it.parameterTypes.size == 4 }
        .uniqueHook("picker emote model constructor")
    val entries = section.fields.filter { it.type == PICKER_LIST }.uniqueHook("picker section entries")
    val url = PickerImageUrlFingerprint.originalMethod
    val imageBinder = PickerImageBinderFingerprint(url.reference).matchAll()
        .single { it.originalMethod.references().any { ref -> ref.toString() == emote.type } }
        .originalMethod
    return NativePickerHooks(presenter, start, event.constructor(listOf(PICKER_LIST, "Z")), delegate,
        genericConstructor, input.constructor(listOf(PICKER_STRING, PICKER_STRING, "Z")),
        unlockedConstructor(unlocked, generic.superclass.orEmpty(), input.type), descriptor,
        header.constructor(listOf(PICKER_STRING, PICKER_STRING, PICKER_STRING, "Z")),
        section.constructor(listOf(header.superclass.orEmpty(), PICKER_LIST)), entries,
        state, update, delegateList, layout, smooth, target, scroll, url, imageBinder).also {
        classDefBy(assetType).fields.filter { field -> field.name in setOf("STATIC", "ANIMATED") }.let { fields ->
            require(fields.size == 2) { "Emotes: picker asset types changed." }
        }
    }
}

/** The full Unlocked constructor (emote, input, modifier, variants); 32.1.0 dropped the two-argument default. */
private fun unlockedConstructor(unlocked: ClassDef, emote: String, input: String) = unlocked.methods.filter {
    val parameters = it.parameterTypes.map(CharSequence::toString)
    it.name == "<init>" && parameters.size == 4 && parameters.take(2) == listOf(emote, input) && parameters[3] == PICKER_LIST
}.uniqueHook("picker unlocked emote constructor")
