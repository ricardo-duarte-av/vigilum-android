package pt.aguiarvieira.vigilum.reader

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Turns the server's sanitized article HTML into [Block]s. Images are kept
 * only when they point at the server's image proxy; links only when they
 * are http(s) or mailto.
 */
object ArticleParser {
    fun parse(html: String, baseUrl: String? = null): List<Block> {
        if (html.isBlank()) return emptyList()
        val body = Jsoup.parseBodyFragment(html, baseUrl.orEmpty()).body()
        return Walker(inlineOnly = false).apply { children(body) }.finish()
    }

    /**
     * Links to image files and the server's proxied copy of each (the
     * server marks them with data-image), for showing such an image in the
     * app when no other app takes the link.
     */
    fun imageLinks(html: String, baseUrl: String? = null): Map<String, String> {
        if (!html.contains("data-image")) return emptyMap()
        val body = Jsoup.parseBodyFragment(html, baseUrl.orEmpty()).body()
        return body.select("a[data-image]").mapNotNull { a ->
            val url = safeLink(a) ?: return@mapNotNull null
            val image = serverImage(a.attr("data-image")) ?: return@mapNotNull null
            url to image
        }.toMap()
    }

    /** The text of [e] as one RichText (headings, captions, table cells). */
    internal fun inline(e: Element): RichText = Walker(inlineOnly = true).apply { children(e) }.text()

    internal fun serverImage(src: String): String? {
        val s = src.trim()
        return s.takeIf { it.startsWith("/img/") || it.startsWith("data:image/") }
    }

    internal fun safeLink(e: Element): String? {
        val url = e.absUrl("href").ifEmpty { e.attr("href") }.trim()
        val scheme = url.substringBefore(':', "").lowercase()
        return url.takeIf { scheme == "http" || scheme == "https" || scheme == "mailto" }
    }
}

private class Walker(private val inlineOnly: Boolean) {
    private val blocks = mutableListOf<Block>()
    private val buf = StringBuilder()
    private val spans = mutableListOf<Span>()

    /** Styles and links still open; their start moves to 0 when a paragraph ends. */
    private class Open(val style: TextStyle?, val link: String?, var start: Int, val image: String? = null)
    private val open = ArrayDeque<Open>()

    /** The innermost link: an image inside a link takes it. */
    private val currentLink: String? get() = open.lastOrNull { it.link != null }?.link

    /** The proxied image the innermost link points at, when it is an image file. */
    private val currentLinkImage: String? get() = open.lastOrNull { it.link != null }?.image

    fun finish(): List<Block> {
        flush()
        return blocks
    }

    fun text(): RichText {
        val t = take()
        return t ?: RichText("")
    }

    fun children(e: Element) = e.childNodes().forEach(::node)

    private fun node(n: Node) {
        when (n) {
            is TextNode -> appendText(n.wholeText)
            is Element -> element(n)
        }
    }

    private fun element(e: Element) {
        when (val tag = e.normalName()) {
            "script", "style", "noscript", "template", "head", "svg", "math", "button", "input", "form" -> Unit
            "br" -> newline()
            "b", "strong" -> styled(e, TextStyle.Bold)
            "i", "em", "cite", "dfn", "var" -> styled(e, TextStyle.Italic)
            "u", "ins" -> styled(e, TextStyle.Underline)
            "s", "strike", "del" -> styled(e, TextStyle.Strike)
            "code", "kbd", "samp", "tt" -> styled(e, TextStyle.Code)
            "sup" -> styled(e, TextStyle.Superscript)
            "sub" -> styled(e, TextStyle.Subscript)
            "mark" -> styled(e, TextStyle.Highlight)
            "a" -> {
                val url = ArticleParser.safeLink(e)
                if (url == null) {
                    children(e)
                } else {
                    wrap(Open(null, url, buf.length, ArticleParser.serverImage(e.attr("data-image")))) { children(e) }
                }
            }
            "h1", "h2", "h3", "h4", "h5", "h6" -> block {
                val text = ArticleParser.inline(e)
                if (!text.isBlank) blocks += Block.Heading(tag[1].digitToInt(), text)
            }
            "p", "div", "section", "article", "header", "footer", "main", "aside", "center", "details", "summary",
            "dl", "dt", "dd", "address", "nav",
            -> {
                flush()
                children(e)
                flush()
            }
            "hr" -> block { blocks += Block.Rule }
            "blockquote" -> block {
                val inner = Walker(false).apply { children(e) }.finish()
                if (inner.isNotEmpty()) blocks += Block.Quote(inner)
            }
            "ul", "ol" -> block { list(e, ordered = tag == "ol") }
            "li" -> { // a stray item outside a list
                flush()
                children(e)
                flush()
            }
            "pre" -> block {
                val code = e.wholeText().trimEnd().trimStart('\n')
                if (code.isNotBlank()) blocks += Block.Code(code)
            }
            "img" -> image(e, caption = null)
            "picture" -> e.selectFirst("img")?.let { image(it, caption = null) }
            "figure" -> figure(e)
            "table" -> block { table(e) }
            "video" -> media(e, MediaKind.Video)
            "audio" -> media(e, MediaKind.Audio)
            "iframe" -> media(e, MediaKind.Embed)
            else -> children(e) // span, small, abbr, time, q, font, … : just their text
        }
    }

    /** A block-level element: in inline mode it only separates lines. */
    private inline fun block(add: () -> Unit) {
        if (inlineOnly) {
            newline()
            return
        }
        flush()
        add()
    }

    private fun styled(e: Element, style: TextStyle) = wrap(Open(style, null, buf.length)) { children(e) }

    private inline fun wrap(o: Open, inside: () -> Unit) {
        open.addLast(o)
        inside()
        open.removeLast()
        close(o)
    }

    private fun close(o: Open) {
        val end = buf.length
        if (end <= o.start) return
        spans += if (o.link != null) Span.Link(o.start, end, o.link) else Span.Style(o.start, end, o.style!!)
    }

    private fun appendText(raw: String) {
        for (ch in raw) {
            if (ch.isWhitespace()) {
                // Collapse whitespace as browsers do; none at a line start.
                if (buf.isNotEmpty() && buf.last() != ' ' && buf.last() != '\n') buf.append(' ')
            } else {
                buf.append(ch)
            }
        }
    }

    private fun newline() {
        while (buf.isNotEmpty() && buf.last() == ' ') buf.setLength(buf.length - 1)
        if (buf.isNotEmpty()) buf.append('\n')
    }

    /** Ends the current paragraph. */
    private fun flush() {
        if (inlineOnly) {
            newline()
            return
        }
        take()?.let { blocks += Block.Paragraph(it) }
    }

    /** Takes the text so far, trimmed, with its spans; open ranges continue after it. */
    private fun take(): RichText? {
        open.forEach(::close)
        var end = buf.length
        while (end > 0 && buf[end - 1].isWhitespace()) end--
        val text = buf.substring(0, end)
        val result = if (text.isBlank()) {
            null
        } else {
            RichText(text, spans.mapNotNull { s -> clip(s, end) })
        }
        buf.setLength(0)
        spans.clear()
        open.forEach { it.start = 0 }
        return result
    }

    private fun clip(s: Span, len: Int): Span? {
        val end = minOf(s.end, len)
        if (end <= s.start) return null
        return when (s) {
            is Span.Style -> s.copy(end = end)
            is Span.Link -> s.copy(end = end)
        }
    }

    private fun list(e: Element, ordered: Boolean) {
        val items = e.children().filter { it.normalName() == "li" }.map { li ->
            Walker(false).apply { children(li) }.finish()
        }.filter { it.isNotEmpty() }
        if (items.isNotEmpty()) {
            blocks += Block.ListBlock(ordered, e.attr("start").toIntOrNull() ?: 1, items)
        }
    }

    private fun image(e: Element, caption: RichText?) {
        val src = ArticleParser.serverImage(e.attr("src")) ?: return
        val w = e.attr("width").toIntOrNull()
        val h = e.attr("height").toIntOrNull()
        if ((w != null && w <= 2) || (h != null && h <= 2)) return // tracking pixels
        if (inlineOnly) return
        flush()
        blocks += Block.Image(src, e.attr("alt").trim(), caption, w, h, currentLink, currentLinkImage)
    }

    private fun figure(e: Element) {
        val caption = e.selectFirst("figcaption")?.let(ArticleParser::inline)?.takeUnless { it.isBlank }
        val img = e.selectFirst("img")
        val media = e.selectFirst("video, audio, iframe")
        when {
            img != null -> image(img, caption)
            media != null -> media(media, when (media.normalName()) {
                "video" -> MediaKind.Video
                "audio" -> MediaKind.Audio
                else -> MediaKind.Embed
            })
            else -> {
                flush()
                children(e)
                flush()
            }
        }
    }

    private fun table(e: Element) {
        val rows = e.select("tr").filter { it.closest("table") == e }.map { tr ->
            tr.children().filter { it.normalName() == "td" || it.normalName() == "th" }
                .map { Block.Cell(ArticleParser.inline(it), header = it.normalName() == "th") }
        }.filter { it.isNotEmpty() }
        if (rows.isNotEmpty()) blocks += Block.Table(rows)
    }

    private fun media(e: Element, kind: MediaKind) {
        if (inlineOnly) return
        // Audio and video come proxied by the server (/media/…); embeds
        // (iframes) stay on their sites and only ever open externally.
        val raw = e.attr("src").trim().ifEmpty { e.selectFirst("source[src]")?.attr("src")?.trim().orEmpty() }
        val url = if (raw.startsWith("/media/")) raw else {
            val abs = e.absUrl("src").ifEmpty { e.selectFirst("source[src]")?.absUrl("src").orEmpty() }.ifEmpty { raw }
            val scheme = abs.substringBefore(':', "").lowercase()
            if (kind != MediaKind.Embed || (scheme != "http" && scheme != "https")) return
            abs
        }
        flush()
        val poster = ArticleParser.serverImage(e.attr("poster"))
        blocks += Block.Media(kind, url, poster, e.attr("title").trim())
    }
}
