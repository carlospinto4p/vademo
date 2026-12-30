package com.cpinto.vademo

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cpinto.vademo.kb.Formulas
import com.cpinto.vademo.kb.WikiLinks
import com.cpinto.vademo.ui.note.FormulaBlock
import com.cpinto.vademo.ui.note.MarkdownWithFormulas
import com.cpinto.vademo.ui.note.NoteTable
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.m3.markdownTypography
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Formulas are drawn in a paragraph, in a table cell and as a block, with the prices around them as text. */
@RunWith(AndroidJUnit4::class)
class NoteFormulaTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun formulasAreDrawn() {
        val (marked, formulas) = Formulas.mark(
            "The size \$|x|_p = p^{-v_p(x)}\$ costs \$10 to \$20.\n\n" +
                "| Name | Value |\n|---|---|\n| Half | \$\\frac{1}{2}\$ |\n"
        )
        compose.setContent {
            MaterialTheme {
                Surface {
                    Column {
                        MarkdownWithFormulas(
                            WikiLinks.toMarkdown(marked),
                            formulas,
                            markdownTypography(),
                            remember { markdownComponents(table = { NoteTable(it) }) },
                            Modifier.fillMaxWidth()
                        )
                        FormulaBlock("\\sum_{n=1}^{\\infty} \\frac{1}{n^2}\n  = \\frac{\\pi^2}{6}")
                    }
                }
            }
        }
        // The renderer describes each drawn formula for TalkBack; the source is in no text.
        val described = hasContentDescription("", substring = true)
        compose.waitUntil(5_000) {
            compose.onAllNodes(described, useUnmergedTree = true).fetchSemanticsNodes().size >= 3
        }
        val prices = hasText("costs \$10 to \$20.", substring = true)
        assertTrue(
            compose.onAllNodes(prices, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        )

        // Without its fonts the renderer draws in the phone's font.
        val fonts = InstrumentationRegistry.getInstrumentation().targetContext.assets
            .list("composeResources/com.hrm.latex.fonts.katex.resources/font").orEmpty()
        assertTrue("the formula fonts are not in the app", fonts.isNotEmpty())
    }
}
