package com.cpinto.vademo.ui.note

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import com.cpinto.vademo.kb.Formula
import com.cpinto.vademo.kb.Formulas
import com.hrm.latex.renderer.Latex
import com.hrm.latex.renderer.measure.rememberLatexMeasurer
import com.hrm.latex.renderer.model.LatexConfig
import com.hrm.latex.renderer.model.LatexTheme
import com.mikepenz.markdown.compose.components.MarkdownComponents
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.model.MarkdownTypography
import com.mikepenz.markdown.model.markdownAnnotator
import com.mikepenz.markdown.model.markdownInlineContent
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.getTextInNode

/** The size and colour of the text around it, read aloud by TalkBack. */
@Composable
private fun formulaConfig(): LatexConfig {
    val size: TextUnit = MaterialTheme.typography.bodyLarge.fontSize
    val colour: Color = MaterialTheme.colorScheme.onSurface
    return remember(size, colour) {
        LatexConfig(
            fontSize = size,
            theme = LatexTheme.light(color = colour),
            accessibilityEnabled = true
        )
    }
}

/** A `$$...$$` block: centred, scrolling sideways when wider than the screen. */
@Composable
fun FormulaBlock(tex: String) {
    Box(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center
    ) {
        Latex(tex, config = formulaConfig())
    }
}

/**
 * Markdown made by [Formulas.mark], with its [formulas] drawn in the text. One
 * that cannot be drawn shows its source between `$` signs.
 */
@Composable
fun MarkdownWithFormulas(
    markdown: String,
    formulas: List<Formula>,
    typography: MarkdownTypography,
    components: MarkdownComponents,
    modifier: Modifier = Modifier
) {
    if (formulas.isEmpty()) {
        Markdown(
            content = markdown,
            typography = typography,
            components = components,
            modifier = modifier
        )
        return
    }
    val measurer = rememberLatexMeasurer(formulaConfig())
    val drawn = remember(formulas, measurer) {
        formulas.mapIndexedNotNull { i, formula ->
            val tex = if (formula.display) "\\displaystyle ${formula.tex}" else formula.tex
            measurer.inlineContent(tex)?.let { id(i) to it }
        }.toMap()
    }
    val annotator = remember(formulas, drawn) {
        markdownAnnotator { content, child ->
            val i = if (child.type == MarkdownElementTypes.CODE_SPAN) {
                Formulas.indexOf(child.getTextInNode(content).toString())
            } else {
                null
            }
            val formula = i?.let(formulas::getOrNull)
            if (formula == null) {
                false
            } else {
                val source = "$${formula.tex}$"
                if (id(i) in drawn) appendInlineContent(id(i), source) else append(source)
                true
            }
        }
    }
    Markdown(
        content = markdown,
        typography = typography,
        components = components,
        annotator = annotator,
        inlineContent = markdownInlineContent(drawn),
        modifier = modifier
    )
}

private fun id(index: Int) = "formula-$index"
