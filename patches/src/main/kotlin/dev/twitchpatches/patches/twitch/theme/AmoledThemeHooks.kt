package dev.twitchpatches.patches.twitch.theme

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.literal
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import dev.twitchpatches.patches.twitch.shared.*
import dev.twitchpatches.patches.twitch.shared.hermes.HermesBundle
import dev.twitchpatches.patches.twitch.shared.hermes.themePaletteModule

private const val AMOLED = "Ldev/twitchpatches/extension/theme/AmoledTheme;"

// Twitch's two darkest greys: the page body and the raised base surface.
internal val amoledSurfaces = listOf(0xFF0E0E10L, 0xFF18181BL)

// Compose screens read the greys from a generated palette class instead of resources.
private object ComposePaletteFingerprint : Fingerprint(
    name = "<clinit>",
    returnType = "V",
    filters = listOf(literal(0xFF0E0E10L), literal(0xFF18181BL)),
)

internal fun renderAmoledPalette(bundle: HermesBundle): String =
    assetSource("amoled.js").replace("__TWITCH_PALETTE_MODULE__", themePaletteModule(bundle).toString())

internal fun BytecodePatchContext.injectAmoledPalette() {
    val palette = ComposePaletteFingerprint.matchAll().map { it.originalMethod }.uniqueHook("Compose colour palette")
    val initializer = mutableClassDefBy(palette.definingClass).methods.single { it.name == "<clinit>" }
    val targets = amoledSurfaces.map { value ->
        initializer.code().withIndex().filter { (_, instruction) ->
            instruction.opcode == Opcode.CONST_WIDE && (instruction as WideLiteralInstruction).wideLiteral == value
        }.singleOrNull() ?: throw PatchException("UI settings: Compose surface colour is ambiguous.")
    }
    targets.sortedByDescending { it.index }.forEach { (index, instruction) ->
        val register = (instruction as OneRegisterInstruction).registerA
        initializer.addInstructions(index + 1, """
            invoke-static/range {v$register .. v${register + 1}}, $AMOLED->surface(J)J
            move-result-wide v$register
        """)
    }
}
