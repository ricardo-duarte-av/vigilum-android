package pt.aguiarvieira.vigilum.reader

/** Text with styled and linked ranges ([start], [end]) into [text]. */
data class RichText(val text: String, val spans: List<Span> = emptyList()) {
    val isBlank: Boolean get() = text.isBlank()
}

enum class TextStyle { Bold, Italic, Underline, Strike, Code, Superscript, Subscript, Highlight }

sealed interface Span {
    val start: Int
    val end: Int

    data class Style(override val start: Int, override val end: Int, val style: TextStyle) : Span
    data class Link(override val start: Int, override val end: Int, val url: String) : Span
}

/** An article as a list of blocks, rendered natively. */
sealed interface Block {
    data class Paragraph(val text: RichText) : Block
    data class Heading(val level: Int, val text: RichText) : Block
    data class Quote(val blocks: List<Block>) : Block
    data class ListBlock(val ordered: Boolean, val start: Int, val items: List<List<Block>>) : Block
    data class Code(val text: String) : Block

    /**
     * [src] is a server image path (/img/…); [width]/[height] give its aspect
     * ratio when known. [full]: the image [link] points at (a server path),
     * when the image is a thumbnail linking to its full size.
     */
    data class Image(
        val src: String,
        val alt: String,
        val caption: RichText? = null,
        val width: Int? = null,
        val height: Int? = null,
        val link: String? = null,
        val full: String? = null,
    ) : Block

    data object Rule : Block
    data class Table(val rows: List<List<Cell>>) : Block
    data class Cell(val text: RichText, val header: Boolean)

    /**
     * Audio, video or an embedded player. [url] is on another site, so it is
     * only ever opened when the user taps it. [poster] is a server image.
     */
    data class Media(val kind: MediaKind, val url: String, val poster: String? = null, val title: String = "") : Block
}

enum class MediaKind { Video, Audio, Embed }
