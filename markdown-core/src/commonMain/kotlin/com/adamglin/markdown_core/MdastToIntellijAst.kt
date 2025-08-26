package com.adamglin.markdown_core

import kotlinx.serialization.Serializable
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.MarkdownFlavourDescriptor
import org.intellij.markdown.flavours.commonmark.CommonMarkFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import kotlin.math.max

// Minimal mdast model. Extend if你的JSON包含更多字段。
@Serializable
data class MdastNode(
    val type: String,
    val value: String? = null,
    val lang: String? = null,
    val url: String? = null,
    val title: String? = null,
    val alt: String? = null,
    val depth: Int? = null,
    val ordered: Boolean? = null,
    val start: Int? = null,
    val spread: Boolean? = null,
    val checked: Boolean? = null,
    val align: List<String?>? = null,
    val children: List<MdastNode>? = null
)

object MdastToIntellijAst {
    // 主入口：将 mdast 转换为 (AST, 源Markdown字符串)
    fun convert(
        root: MdastNode,
        useGfm: Boolean = true,                           // 开启 GFM（表格/任务/删除线）
        flavour: MarkdownFlavourDescriptor? = null        // 自定义风味（留空走 useGfm）
    ): Pair<ASTNode, String> {
        val md = renderMarkdown(root, useGfm)
        val f = flavour ?: if (useGfm) GFMFlavourDescriptor() else CommonMarkFlavourDescriptor()
        val ast = MarkdownParser(f).buildMarkdownTreeFromString(md)
        return ast to md
    }

    // ========== Markdown 生成 ==========
    private fun renderMarkdown(root: MdastNode, useGfm: Boolean): String {
        val sb = StringBuilder()
        renderBlock(root, sb, indent = "", useGfm = useGfm)
        // 末尾统一换行，便于解析器处理
        if (!sb.endsWith("\n")) sb.append('\n')
        return sb.toString()
    }

    private fun renderBlock(node: MdastNode, out: StringBuilder, indent: String, useGfm: Boolean) {
        when (node.type.lowercase()) {
            "root" -> {
                var first = true
                for (c in node.children.orEmpty()) {
                    if (!first) ensureBlankLine(out)
                    renderBlock(c, out, indent, useGfm)
                    first = false
                }
            }

            "heading" -> {
                val depth = (node.depth ?: 1).coerceIn(1, 6)
                out.append(indent).append("#".repeat(depth)).append(' ')
                renderInlines(node.children.orEmpty(), out, useGfm)
                out.append('\n')
            }

            "paragraph" -> {
                out.append(indent)
                renderInlines(node.children.orEmpty(), out, useGfm)
                out.append('\n')
            }

            "blockquote" -> {
                // 先渲染内部，再逐行加 "> "
                val inner = StringBuilder()
                var first = true
                for (c in node.children.orEmpty()) {
                    if (!first) ensureBlankLine(inner)
                    renderBlock(c, inner, indent = "", useGfm = useGfm)
                    first = false
                }
                val lines = inner.toString().trimEnd('\n').split('\n')
                for (line in lines) {
                    out.append(indent).append("> ")
                    out.append(line).append('\n')
                }
            }

            "list" -> {
                val ordered = node.ordered == true
                val start = (node.start ?: 1).coerceAtLeast(1)
                val items = node.children.orEmpty().filter { it.type.equals("listItem", ignoreCase = true) }
                items.forEachIndexed { idx, item ->
                    if (idx > 0 && (node.spread == true)) out.append('\n')
                    val marker = if (ordered) "${start + idx}." else "-"
                    renderListItem(item, out, indent, marker, useGfm)
                }
            }

            "thematicbreak" -> {
                out.append(indent).append("---\n")
            }

            "code" -> {
                val code = node.value ?: ""
                val fenceTicks = pickFenceTicks(code)
                val lang = node.lang?.trim().orEmpty()
                out.append(indent).append(fenceTicks)
                if (lang.isNotEmpty()) out.append(lang)
                out.append('\n')
                out.append(code)
                if (!code.endsWith("\n")) out.append('\n')
                out.append(indent).append(fenceTicks).append('\n')
            }

            "html" -> {
                val html = node.value ?: ""
                out.append(indent).append(html)
                if (!html.endsWith("\n")) out.append('\n')
            }

            "table" -> {
                // GFM 表格
                val rows = node.children.orEmpty().filter { it.type.equals("tableRow", ignoreCase = true) }
                if (rows.isEmpty()) return
                val header = rows.first()
                val body = rows.drop(1)
                val headerCells = cellsOf(header).ifEmpty { listOf("") }
                val colCount = max(headerCells.size, body.maxOfOrNull { cellsOf(it).size } ?: headerCells.size)
                val aligns = normalizeAlign(node.align, colCount)

                out.append(indent)
                out.append("| ")
                out.append(headerCells.padTo(colCount).joinToString(" | ") { escapeTableInline(it, useGfm) })
                out.append(" |\n")

                out.append(indent).append("| ")
                out.append(aligns.joinToString(" | ") { alignMarker(it) })
                out.append(" |\n")

                for (r in body) {
                    val cells = cellsOf(r).padTo(colCount)
                    out.append(indent).append("| ")
                    out.append(cells.joinToString(" | ") { escapeTableInline(it, useGfm) })
                    out.append(" |\n")
                }
            }

            "listitem" -> {
                // 若上层未按 list 调用（罕见），默认按无序项
                renderListItem(node, out, indent, "-", useGfm)
            }

            else -> {
                // 兜底：若有 value 当作段落纯文本；否则递归 children 为段落
                out.append(indent)
                if (!node.value.isNullOrEmpty()) {
                    out.append(escapeText(node.value!!))
                } else {
                    renderInlines(node.children.orEmpty(), out, useGfm)
                }
                out.append('\n')
            }
        }
    }

    private fun renderListItem(
        item: MdastNode,
        out: StringBuilder,
        indent: String,
        marker: String,
        useGfm: Boolean
    ) {
        // 前缀（任务列表）
        val taskPrefix = when (item.checked) {
            true -> "[x] "
            false -> "[ ] "
            else -> ""
        }
        val bullet = "$marker $taskPrefix"

        // 拿到第一子块（尽量合并为“带内容的同一行”）
        val blocks = item.children.orEmpty().ifEmpty { listOf(MdastNode(type = "paragraph", value = "")) }

        // 渲染第一块，尽量同一行
        out.append(indent).append(bullet)
        val first = blocks.first()
        when (first.type.lowercase()) {
            "paragraph" -> {
                renderInlines(first.children.orEmpty(), out, useGfm)
                out.append('\n')
            }

            else -> {
                // 不是段落，换行后缩进子内容（4 空格最佳兼容）
                out.append('\n')
                renderBlock(first, out, indent + "    ", useGfm)
            }
        }

        // 剩余块级内容，统一缩进渲染
        for (i in 1 until blocks.size) {
            renderBlock(blocks[i], out, indent + "    ", useGfm)
        }
    }

    // ========== Inline 渲染 ==========
    private fun renderInlines(children: List<MdastNode>, out: StringBuilder, useGfm: Boolean) {
        for (n in children) {
            when (n.type.lowercase()) {
                "text" -> out.append(escapeText(n.value.orEmpty()))
                "emphasis" -> {
                    out.append('*'); renderInlines(n.children.orEmpty(), out, useGfm); out.append('*')
                }

                "strong" -> {
                    out.append("**"); renderInlines(n.children.orEmpty(), out, useGfm); out.append("**")
                }

                "delete" -> {
                    // GFM 删除线
                    out.append("~~"); renderInlines(n.children.orEmpty(), out, useGfm); out.append("~~")
                }

                "inlinecode" -> {
                    val code = n.value.orEmpty()
                    val ticks = pickInlineTicks(code)
                    out.append(ticks).append(code).append(ticks)
                }

                "link" -> {
                    val label = StringBuilder().also { renderInlines(n.children.orEmpty(), it, useGfm) }.toString()
                    out.append('[').append(escapeBracketText(label)).append(']')
                    val dest = n.url.orEmpty()
                    if (n.title.isNullOrEmpty()) {
                        out.append('(').append(escapeLinkDest(dest)).append(')')
                    } else {
                        out.append('(')
                            .append(escapeLinkDest(dest))
                            .append(" \"").append(escapeLinkTitle(n.title!!)).append("\")")
                    }
                }

                "image" -> {
                    out.append("![")
                        .append(escapeBracketText(n.alt.orEmpty()))
                        .append("](")
                        .append(escapeLinkDest(n.url.orEmpty()))
                    if (!n.title.isNullOrEmpty()) {
                        out.append(" \"").append(escapeLinkTitle(n.title!!)).append('"')
                    }
                    out.append(')')
                }

                "break" -> {
                    // 硬换行：两个空格+换行
                    out.append("  \n")
                }

                else -> {
                    // 未知内联，作为纯文本兜底
                    out.append(escapeText(n.value.orEmpty()))
                }
            }
        }
    }

    // ========== 工具 ==========
    private fun ensureBlankLine(out: StringBuilder) {
        val s = out.toString()
        if (!s.endsWith("\n\n")) {
            if (!s.endsWith("\n")) out.append('\n')
            out.append('\n')
        }
    }

    private fun pickFenceTicks(code: String): String {
        // 选择不会与内容冲突的反引号围栏：内容中最长连续`数 + 1
        var maxRun = 2
        var cur = 0
        for (ch in code) {
            if (ch == '`') {
                cur++
                maxRun = max(maxRun, cur)
            } else cur = 0
        }
        return "`".repeat(maxRun + 1)
    }

    private fun pickInlineTicks(code: String): String {
        // 行内同理，至少1个；若内容含反引号，则使用更多
        var maxRun = 0
        var cur = 0
        for (ch in code) {
            if (ch == '`') {
                cur++; maxRun = max(maxRun, cur)
            } else cur = 0
        }
        return "`".repeat(maxRun + 1)
    }

    private fun escapeText(s: String): String {
        // 最小必要转义以避免误触发 Markdown 语法
        return buildString(s.length) {
            s.forEachIndexed { i, ch ->
                when (ch) {
                    '\\', '*', '_', '`', '[', ']', '(', ')', '#', '!', '<', '>', '{', '}', '+' -> append('\\').append(ch)
                    '&' -> append("&amp;")
                    else -> append(ch)
                }
            }
        }
    }

    private fun escapeBracketText(s: String): String =
        s.replace("[", "\\[").replace("]", "\\]")

    private fun escapeLinkDest(s: String): String =
        s.replace(" ", "%20").replace("(", "%28").replace(")", "%29")

    private fun escapeLinkTitle(s: String): String =
        s.replace("\"", "\\\"")

    private fun cellsOf(row: MdastNode): List<String> =
        row.children.orEmpty().filter { it.type.equals("tableCell", ignoreCase = true) }
            .map {
                val b = StringBuilder()
                renderInlines(it.children.orEmpty(), b, useGfm = true)
                b.toString()
            }

    private fun List<String>.padTo(n: Int): List<String> =
        if (size >= n) this else this + List(n - size) { "" }

    // add this:
    private fun List<String?>.padToNullable(n: Int): List<String?> =
        if (size >= n) this else this + List(n - size) { null }

    private fun normalizeAlign(align: List<String?>?, n: Int): List<String?> =
        (align ?: emptyList()).padToNullable(n).map {
            when (it?.lowercase()) {
                "left" -> "left"
                "right" -> "right"
                "center" -> "center"
                else -> null
            }
        }

    private fun alignMarker(a: String?): String = when (a) {
        "left" -> ":---"
        "right" -> "---:"
        "center" -> ":---:"
        else -> "---"
    }

    private fun escapeTableInline(s: String, useGfm: Boolean): String =
        s.replace("|", "\\|")
}