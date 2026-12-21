package dev.hermeskotlin.designsystem.components

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * What a screen does with a tapped `[[wikilink]]`. A screen that has notes to open provides one through
 * [LocalWikiLinks]; without it (a chat reply) the text is left as written.
 *
 * [titles] maps a slug to the note's title, so `[[some-slug]]` can read as the title when it has no `|text`.
 */
@Immutable
class WikiLinkHandler(
    val titles: Map<String, String> = emptyMap(),
    val strictTargets: Boolean = false,
    val showBookIcon: Boolean = false,
    val onOpen: (slug: String) -> Unit,
) {
    constructor(
        titles: Map<String, String>,
        onOpen: (slug: String) -> Unit,
    ) : this(titles = titles, strictTargets = false, showBookIcon = false, onOpen = onOpen)
}

/** The handler for `[[wikilinks]]` in the Markdown under it; null (the default) leaves `[[...]]` as written. */
val LocalWikiLinks = staticCompositionLocalOf<WikiLinkHandler?> { null }

/**
 * Obsidian-style `[[slug]]` and `[[slug|shown text]]` links. With a handler they become links the renderer can
 * tap (`kn-note:<slug>`); without one they become the shown text, no brackets. Code spans and fences are left alone.
 */
object WikiLinks {

    const val SCHEME = "kn-note:"

    private val WIKI = Regex("""\[\[([^\[\]|\r\n]+?)(?:\|([^\[\]\r\n]*?))?]]""")

    /** [markdown] with its wikilinks turned into links ([titles] and [linked]) or plain text. */
    fun prepare(
        markdown: String,
        linked: Boolean,
        titles: Map<String, String> = emptyMap(),
        strictTargets: Boolean = false,
    ): String {
        if ("[[" !in markdown) return markdown
        val mask = MathMarkup.protectedMask(markdown.toCharArray())
        val out = StringBuilder(markdown.length)
        var last = 0
        for (match in WIKI.findAll(markdown)) {
            val start = match.range.first
            if (mask[start] || (start > 0 && markdown[start - 1] == '!')) continue
            // `[[1]](url)` and `[[1]]: url` are a bracketed link or reference, not a wikilink.
            val after = markdown.getOrNull(match.range.last + 1)
            if (after == '(' || after == ':') continue
            val rawInner = match.groupValues[1]
            val rawAlias = match.groupValues[2]
            if (strictTargets) {
                if (rawInner.firstOrNull()?.isWhitespace() == true) continue
                if (match.groups[2] == null && rawInner.lastOrNull()?.isWhitespace() == true) continue
                // `[[a || b]]` splits on the first `|` so the alias starts with `|`.
                if (rawAlias.startsWith('|')) continue
            }
            val slug = rawInner.trim().substringBefore('#').trim()
            if (slug.isEmpty()) continue
            if (strictTargets && !isStrictWikiSlug(slug)) continue
            val alias = rawAlias.trim().takeIf { it.isNotEmpty() }
            val shown = alias ?: titles[slug] ?: slug
            out.append(markdown, last, start)
            out.append(if (linked) "[${escapeText(shown)}]($SCHEME${encode(slug)})" else shown)
            last = match.range.last + 1
        }
        if (last == 0) return markdown
        out.append(markdown, last, markdown.length)
        return out.toString()
    }

    private fun isStrictWikiSlug(slug: String): Boolean {
        if (slug.all { it.isDigit() }) return false
        if (slug.startsWith('-') || slug.startsWith('$')) return false
        return SHELL_OPERATORS.none { it in slug }
    }

    private val SHELL_OPERATORS = listOf("==", "!=", "&&", "||", "=~")

    /** The slug a link made by [prepare] carries, or null for any other link. */
    fun slug(link: String): String? =
        link.takeIf { it.startsWith(SCHEME, ignoreCase = true) }?.substring(SCHEME.length)?.let(::decode)?.takeIf { it.isNotEmpty() }

    private fun escapeText(text: String): String = buildString {
        for (c in text) {
            if (c == '[' || c == ']' || c == '\\') append('\\')
            append(c)
        }
    }

    private const val SAFE = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~"

    private fun encode(slug: String): String = buildString {
        for (b in slug.encodeToByteArray()) {
            val c = (b.toInt() and 0xFF).toChar()
            if (c in SAFE) append(c) else append('%').append(HEX[(b.toInt() shr 4) and 0xF]).append(HEX[b.toInt() and 0xF])
        }
    }

    private fun decode(text: String): String {
        val bytes = ArrayList<Byte>(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '%' && i + 2 < text.length) {
                val v = text.substring(i + 1, i + 3).toIntOrNull(16)
                if (v != null) {
                    bytes.add(v.toByte())
                    i += 3
                    continue
                }
            }
            bytes.addAll(c.toString().encodeToByteArray().toList())
            i++
        }
        return bytes.toByteArray().decodeToString()
    }

    private val HEX = "0123456789ABCDEF"
}

/** The kinds of Obsidian callout the renderer styles; anything else is a plain quote. */
enum class CalloutKind(val key: String, val aliases: List<String> = emptyList()) {
    Note("note"),
    Info("info"),
    Important("important"),
    Tip("tip", listOf("hint")),
    Warning("warning", listOf("caution", "attention")),
    Contradiction("contradiction"),
    Example("example"),
    Quote("quote", listOf("cite")),
    Success("success", listOf("check", "done")),
    Danger("danger", listOf("error", "failure", "bug")),
    Question("question", listOf("help", "faq")),
    Summary("summary", listOf("abstract", "tldr"));

    companion object {
        fun of(name: String): CalloutKind? {
            val key = name.lowercase()
            return entries.firstOrNull { key == it.key || key in it.aliases }
        }
    }
}

/**
 * Splits Markdown into its Obsidian callouts (`> [!important] Title`, then `> ` lines) and the text between
 * them. Only top-level callouts count; code fences are left alone. An unknown kind stays a plain quote.
 */
object Callouts {

    sealed interface Part {
        data class Text(val markdown: String) : Part

        /** [body] is the lines after the title with one `> ` level taken off; it may be empty. */
        data class Callout(val kind: CalloutKind, val title: String, val body: String) : Part
    }

    private val OPEN = Regex("""^ {0,3}>[ \t]?\[!([A-Za-z][A-Za-z0-9_-]*)][+-]?[ \t]*(.*)$""")
    private val QUOTE = Regex("""^ {0,3}>[ \t]?(.*)$""")

    fun split(markdown: String): List<Part> {
        if ("[!" !in markdown) return listOf(Part.Text(markdown))
        val text = markdown.replace("\r\n", "\n").replace('\r', '\n')
        val mask = MathMarkup.protectedMask(text.toCharArray())
        val lines = text.split('\n')
        val offsets = IntArray(lines.size)
        var at = 0
        for (i in lines.indices) {
            offsets[i] = at
            at += lines[i].length + 1
        }
        val parts = ArrayList<Part>()
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) {
                parts += Part.Text(plain.toString().trimEnd('\n'))
                plain.clear()
            }
        }
        var i = 0
        while (i < lines.size) {
            val open = if (lines[i].isNotEmpty() && mask[offsets[i]]) null else OPEN.matchEntire(lines[i])
            if (open == null) {
                plain.append(lines[i]).append('\n')
                i++
                continue
            }
            var end = i + 1
            val body = ArrayList<String>()
            while (end < lines.size && !(lines[end].isNotEmpty() && mask[offsets[end]])) {
                val quote = QUOTE.matchEntire(lines[end]) ?: break
                body += quote.groupValues[1]
                end++
            }
            val kind = CalloutKind.of(open.groupValues[1])
            val title = open.groupValues[2].trim()
            if (kind == null) {
                // A plain quote: the marker goes, the title stays as its first line.
                if (title.isNotEmpty()) plain.append("> ").append(title).append('\n')
                for (line in body) plain.append("> ").append(line).append('\n')
            } else {
                flush()
                parts += Part.Callout(kind, title, body.joinToString("\n").trim('\n'))
            }
            i = end
        }
        flush()
        return parts.ifEmpty { listOf(Part.Text("")) }
    }
}
