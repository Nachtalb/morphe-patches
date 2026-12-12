package dev.twitchpatches.patches.twitch.shared.hermes

import org.junit.Assert.*
import org.junit.Test

class HermesFeedThemeTest {
    private val opcodes = HermesOpcodes.of(98)
    private val strings = listOf("useTheme", "darkTheme")
    private fun code(parent: Int = 47) = listOf(
        HermesInstruction("GetByIdShort", listOf(12, 12, 0, 0)),
        HermesInstruction("Call1", listOf(47, 12, 5)),
        HermesInstruction("Mov", listOf(17, parent)),
        HermesInstruction("JmpFalse", listOf(18, 57)),
        HermesInstruction("GetByIndex", listOf(27, 13, 37)),
        HermesInstruction("Call2", listOf(27, 18, 5, 27)),
        HermesInstruction("GetById", listOf(17, 27, 111, 1))
    )

    @Test fun retainsInstructionWidthAndUsesDerivedParentThemeRegister() {
        for (opcodes in listOf(98, 99).map(HermesOpcodes::of)) {
            val (index, bytes) = HermesFeedTheme.replacements(code(), strings, opcodes).single()
            assertEquals(6, index)
            assertEquals(opcodes.size(code()[index]), bytes.size)
            assertEquals(listOf(HermesInstruction("Mov", listOf(17, 47)),
                HermesInstruction("Mov", listOf(17, 17))), opcodes.decode(bytes, 0, bytes.size))
        }
    }

    @Test fun replacesEveryForcedDarkSelection() {
        val second = listOf(HermesInstruction("Mov", listOf(30, 47)), HermesInstruction("JmpFalse", listOf(18, 58)),
            HermesInstruction("GetByIndex", listOf(31, 13, 37)), HermesInstruction("Call2", listOf(31, 18, 5, 31)),
            HermesInstruction("GetById", listOf(30, 31, 112, 1)))
        val code = code() + second
        assertEquals(listOf(6, 11), HermesFeedTheme.replacements(code, strings, opcodes).map { it.first })
        assertThrows(IllegalArgumentException::class.java) {
            HermesFeedTheme.replacements(code + second.drop(1), strings, opcodes)
        }
    }

    @Test fun rejectsUnrelatedSourceRegister() {
        assertThrows(IllegalArgumentException::class.java) { HermesFeedTheme.replacements(code(45), strings, opcodes).single() }
    }

    @Test fun rejectsAmbiguousDarkThemeReads() {
        assertThrows(IllegalArgumentException::class.java) { HermesFeedTheme.replacements(code() + code().last(), strings, opcodes).single() }
    }

    @Test fun rejectsChangedThemeHookFlow() {
        val changed = code().toMutableList()
        changed[1] = HermesInstruction("Call1", listOf(47, 11, 5))
        assertThrows(IllegalArgumentException::class.java) { HermesFeedTheme.replacements(changed, strings, opcodes).single() }
    }

    @Test fun supportsTheParentRegisterRetainedByTheNewCompiler() {
        val changed = code().toMutableList()
        changed[2] = HermesInstruction("StoreToEnvironment", listOf(9, 3, 57))
        changed[6] = HermesInstruction("GetById", listOf(47, 27, 111, 1))
        val (index, bytes) = HermesFeedTheme.replacements(changed, strings, opcodes).single()
        assertEquals(6, index)
        assertEquals(listOf(HermesInstruction("Mov", listOf(47, 47)),
            HermesInstruction("Mov", listOf(47, 47))), opcodes.decode(bytes, 0, bytes.size))
        changed.add(2, HermesInstruction("LoadConstNull", listOf(47)))
        assertThrows(IllegalArgumentException::class.java) { HermesFeedTheme.replacements(changed, strings, opcodes).single() }
    }
}
