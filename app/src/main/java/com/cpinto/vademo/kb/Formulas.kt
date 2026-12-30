package com.cpinto.vademo.kb

/** A formula's LaTeX source; [display] when it was written between `$$` signs. */
data class Formula(val tex: String, val display: Boolean)

/**
 * Formulas in a note: `$...$` on one line and `$$...$$`.
 *
 * The markdown renderer shows a formula as its source, so before rendering
 * [mark] swaps each one inside a line for an inline code span holding a
 * private-use character and the formula's place in a list, which the note
 * screen draws. A `$$...$$` on lines of its own is a block instead (see
 * [blockAt]).
 *
 * Notes are full of prices, so a formula has no space just inside its signs
 * and no letter, digit or `$` just outside them: `$5 to $10`, `$100–$200` and
 * `US$5` are text.
 */
object Formulas {

    private const val MARK = ''

    private val FORMULA = Regex(
        """(?<!\\)\$\$(?!\$)((?:\\.|[^\\$\n])+?)\$\$(?!\$)""" +
            """|(?<![\\$\w])\$(?![\s$])((?:\\.|[^\\$\n])*?)(?<!\s)\$(?![\w$])"""
    )
    private val MARKED = Regex("`$MARK(\\d+)`")

    /** [text] with each formula outside code swapped for its mark, and the formulas in order. */
    fun mark(text: String): Pair<String, List<Formula>> {
        val formulas = mutableListOf<Formula>()
        val marked = WikiLinks.mapProse(text) { prose ->
            FORMULA.replace(prose) { match ->
                val display = match.groups[1]
                formulas += Formula((display ?: match.groups[2]!!).value.trim(), display != null)
                "`$MARK${formulas.lastIndex}`"
            }
        }
        return marked to formulas
    }

    /** The place in [mark]'s list of the formula that the code span [source] stands for; null for real code. */
    fun indexOf(source: String): Int? = MARKED.matchEntire(source)?.groupValues?.get(1)?.toInt()

    /**
     * The `$$...$$` block starting at line [start] of [lines], as its source
     * and the number of lines it takes; null when there is none. It may hold
     * line breaks but no blank line, and nothing else shares its lines.
     */
    fun blockAt(lines: List<String>, start: Int): Pair<String, Int>? {
        val first = lines[start]
        if (first.length - first.trimStart(' ').length > 3 ||
            !first.trimStart().startsWith("$$")
        ) {
            return null
        }
        val source = StringBuilder()
        for (i in start until lines.size) {
            if (lines[i].isBlank()) return null
            if (i > start) source.append('\n')
            source.append(lines[i].trim())
            val inner = source.drop(2)
            val end = inner.indexOf("$$")
            if (end < 0) continue
            val tex = inner.substring(0, end).trim()
            val alone = end + 2 == inner.length
            return if (alone && tex.isNotEmpty() && '$' !in tex) tex to i - start + 1 else null
        }
        return null
    }
}
