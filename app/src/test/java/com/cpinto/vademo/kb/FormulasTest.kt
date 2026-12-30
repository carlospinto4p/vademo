package com.cpinto.vademo.kb

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class FormulasTest {

    private fun inline(text: String) = Formulas.mark(text).second

    @Test
    fun `each formula is swapped for a mark that finds it again`() {
        val (marked, formulas) = Formulas.mark("Let \$a_1 < b\$ and \$\$x^2\$\$, (\$|x|_p\$).")
        assertEquals(
            listOf(Formula("a_1 < b", false), Formula("x^2", true), Formula("|x|_p", false)),
            formulas
        )
        val spans = Regex("`[^`]+`").findAll(marked).map { it.value }.toList()
        assertEquals(listOf(0, 1, 2), spans.map(Formulas::indexOf))
        assertEquals("Let ~ and ~, (~).", marked.replace(Regex("`[^`]+`"), "~"))
    }

    @Test
    fun `an escaped sign inside a formula does not end it`() {
        assertEquals(listOf(Formula("\\{1, \\$2\\}", false)), inline("\$\\{1, \\$2\\}\$"))
    }

    @Test
    fun `prices are not formulas`() {
        for (text in listOf(
            "From \$5 to \$10 a month.",
            "Costs \$100–\$200, or \$5/\$10.",
            "It was US\$5 and US\$9.",
            "About ~\$10 (was \$20) and \$30.",
            "\$249/mo\", described as \"unlimited\ncredits\" (\$2,988 a year)",
            "\\\$x\\\$",
            "A lone \$ sign, and \$\$ two."
        )) {
            assertEquals(text to emptyList<Formula>(), Formulas.mark(text))
        }
    }

    @Test
    fun `code is left alone`() {
        assertEquals(emptyList<Formula>(), inline("`\$x\$`\n```\n\$y\$\n```"))
        assertNull(Formulas.indexOf("`x`"))
    }

    @Test
    fun `a block on its own lines is a part of the note`() {
        assertEquals(
            listOf(
                WikiLinks.NotePart.Markdown("Before:"),
                WikiLinks.NotePart.Formula("\\sum a_n\n+ b \\\\\n- c"),
                WikiLinks.NotePart.Markdown("after \$x\$."),
                WikiLinks.NotePart.Formula("y^2")
            ),
            WikiLinks.parts(
                "Before:\n\$\$\n\\sum a_n\n+ b \\\\\n- c\n\$\$\nafter \$x\$.\n\$\$y^2\$\$"
            )
        )
    }

    @Test
    fun `a block that is not closed, is empty or shares its line stays text`() {
        for (text in listOf(
            "\$\$ never\n\nclosed \$\$",
            "\$\$\n\$\$",
            "\$\$x\$\$ and more",
            "    \$\$x\$\$",
            "```\n\$\$x\$\$\n```"
        )) {
            assertEquals(listOf(WikiLinks.NotePart.Markdown(text)), WikiLinks.parts(text))
        }
    }
}
