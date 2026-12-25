package com.georgehalltuition.library.core

/** The parts of Markdown that answers use, ready to draw. */
sealed interface MarkdownBlock {
    data class Paragraph(val text: List<Run>) : MarkdownBlock
    data class Heading(val level: Int, val text: List<Run>) : MarkdownBlock
    data class Item(val depth: Int, val marker: String, val text: List<Run>) : MarkdownBlock
    data class Quote(val text: List<Run>) : MarkdownBlock
    data class Code(val text: String) : MarkdownBlock
    data class Table(val rows: List<List<List<Run>>>) : MarkdownBlock
    data object Rule : MarkdownBlock
}

data class Run(val text: String, val bold: Boolean = false, val italic: Boolean = false, val code: Boolean = false, val struck: Boolean = false)

object Markdown {
    private val HEADING = Regex("^ {0,3}(#{1,6})\\s+(.*?)\\s*#*$")
    private val ITEM = Regex("^(\\s*)([-*+]|\\d{1,3}[.)])\\s+(.*)$")
    private val RULE = Regex("^ {0,3}([-*_])(\\s*\\1){2,}\\s*$")
    private val DIVIDER = Regex("^\\s*\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?\\s*$")
    private val LINK = Regex("^!?\\[([^\\]]*)]\\([^)\\s]*(?:\\s+\"[^\"]*\")?\\)")

    fun parse(source: String): List<MarkdownBlock> {
        val blocks = ArrayList<MarkdownBlock>()
        val open = StringBuilder() // Lines of the paragraph, list item or quote being gathered.
        var finish: ((List<Run>) -> MarkdownBlock)? = null
        var quoting = false

        fun close() {
            finish?.let { if (open.isNotBlank()) blocks += it(inline(open.toString().trim())) }
            open.clear()
            finish = null
            quoting = false
        }
        fun begin(text: String, make: (List<Run>) -> MarkdownBlock) {
            close()
            open.append(text)
            finish = make
        }

        val lines = source.replace("\r\n", "\n").split('\n')
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val item = ITEM.find(line)
            val heading = HEADING.find(line)
            when {
                line.isBlank() -> close()
                line.trimStart().startsWith("```") -> {
                    close()
                    val end = (i + 1 until lines.size).firstOrNull { lines[it].trimStart().startsWith("```") } ?: lines.size
                    blocks += MarkdownBlock.Code(lines.subList(i + 1, end).joinToString("\n"))
                    i = end
                }
                heading != null -> {
                    close()
                    blocks += MarkdownBlock.Heading(heading.groupValues[1].length, inline(heading.groupValues[2]))
                }
                RULE.matches(line) -> { close(); blocks += MarkdownBlock.Rule }
                line.trimStart().startsWith(">") -> {
                    val text = line.trimStart().removePrefix(">").trim()
                    if (quoting) open.append('\n').append(text)
                    else begin(text) { MarkdownBlock.Quote(it) }
                    quoting = true
                }
                item != null -> {
                    val (space, marker, text) = item.destructured
                    val depth = (space.replace("\t", "    ").length / 2).coerceAtMost(3)
                    begin(text) { MarkdownBlock.Item(depth, if (marker[0].isDigit()) marker.dropLast(1) + "." else "•", it) }
                }
                line.contains('|') && i + 1 < lines.size && lines[i + 1].contains('-') && DIVIDER.matches(lines[i + 1]) -> {
                    close()
                    val rows = arrayListOf(cells(line))
                    i += 2
                    while (i < lines.size && lines[i].contains('|')) rows += cells(lines[i++])
                    val width = rows[0].size
                    blocks += MarkdownBlock.Table(rows.map { r -> List(width) { r.getOrElse(it) { emptyList() } } })
                    i--
                }
                finish != null -> open.append(if (open.endsWith("  ")) "\n" else " ").append(line.trim())
                else -> begin(line.trimStart()) { MarkdownBlock.Paragraph(it) }
            }
            i++
        }
        close()
        return blocks
    }

    private fun cells(line: String) = line.trim().removePrefix("|").removeSuffix("|").split('|').map { inline(it.trim()) }

    fun inline(text: String): List<Run> {
        val runs = ArrayList<Run>()
        val plain = StringBuilder()
        var style = Run("")
        fun flush() {
            if (plain.isNotEmpty()) runs += style.copy(text = plain.toString())
            plain.clear()
        }
        fun closes(mark: String, from: Int): Boolean {
            var at = text.indexOf(mark, from)
            while (at > 0 && (text[at - 1].isWhitespace() || at == from)) at = text.indexOf(mark, at + 1)
            return at > 0
        }
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val twice = i + 1 < text.length && text[i + 1] == c
            val nextIsText = { n: Int -> i + n < text.length && !text[i + n].isWhitespace() }
            // An underscore inside a word is just an underscore.
            val inWord = c == '_' && i > 0 && text[i - 1].isLetterOrDigit() &&
                i + 1 < text.length && text[i + 1].isLetterOrDigit()
            when {
                c == '\\' && i + 1 < text.length && !text[i + 1].isLetterOrDigit() && !text[i + 1].isWhitespace() -> {
                    plain.append(text[i + 1]); i += 2
                }
                c == '`' && text.indexOf('`', i + 1) > i -> {
                    val end = text.indexOf('`', i + 1)
                    flush()
                    runs += style.copy(text = text.substring(i + 1, end), code = true)
                    i = end + 1
                }
                (c == '*' || c == '_') && twice && !inWord && (style.bold || nextIsText(2) && closes("$c$c", i + 2)) -> {
                    flush(); style = style.copy(bold = !style.bold); i += 2
                }
                c == '~' && twice && (style.struck || closes("~~", i + 2)) -> {
                    flush(); style = style.copy(struck = !style.struck); i += 2
                }
                (c == '*' || c == '_') && !twice && !inWord && (style.italic || nextIsText(1) && closes("$c", i + 1)) -> {
                    flush(); style = style.copy(italic = !style.italic); i++
                }
                c == '[' || c == '!' && i + 1 < text.length && text[i + 1] == '[' -> {
                    val link = LINK.find(text.substring(i))
                    if (link != null) {
                        plain.append(link.groupValues[1]); i += link.value.length
                    } else {
                        plain.append(c); i++
                    }
                }
                else -> { plain.append(c); i++ }
            }
        }
        flush()
        return runs
    }

    /** The words alone, for a screen reader. */
    fun plain(source: String): String = parse(source).joinToString("\n") { b ->
        fun List<Run>.words() = joinToString("") { it.text }
        when (b) {
            is MarkdownBlock.Paragraph -> b.text.words()
            is MarkdownBlock.Heading -> b.text.words()
            is MarkdownBlock.Item -> b.text.words()
            is MarkdownBlock.Quote -> b.text.words()
            is MarkdownBlock.Code -> b.text
            is MarkdownBlock.Table -> b.rows.joinToString("\n") { r -> r.joinToString(", ") { it.words() } }
            MarkdownBlock.Rule -> ""
        }
    }.trim()
}
