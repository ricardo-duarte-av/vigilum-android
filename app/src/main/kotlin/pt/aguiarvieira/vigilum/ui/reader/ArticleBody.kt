package pt.aguiarvieira.vigilum.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.data.ReaderSettings
import pt.aguiarvieira.vigilum.reader.Block
import pt.aguiarvieira.vigilum.reader.MediaKind
import pt.aguiarvieira.vigilum.reader.RichText
import pt.aguiarvieira.vigilum.reader.Span
import pt.aguiarvieira.vigilum.ui.images.ImageWidth
import pt.aguiarvieira.vigilum.ui.images.imageUrl
import pt.aguiarvieira.vigilum.ui.images.mediaUrl
import pt.aguiarvieira.vigilum.reader.TextStyle as RichStyle

/** Text styles for an article, from the reader settings. */
class ArticleTypography(
    val body: TextStyle,
    val headings: List<TextStyle>,
    val caption: TextStyle,
    val code: TextStyle,
    val link: SpanStyle,
    val codeSpan: SpanStyle,
    val highlight: SpanStyle,
)

@Composable
fun rememberArticleTypography(settings: ReaderSettings): ArticleTypography {
    val t = MaterialTheme.typography
    val c = MaterialTheme.colorScheme
    return remember(settings, t, c) {
        val family = if (settings.serif) FontFamily.Serif else FontFamily.Default
        fun TextStyle.scaled() = copy(fontSize = fontSize * settings.textScale, lineHeight = lineHeight * settings.textScale)
        val body = t.bodyLarge.scaled().copy(fontFamily = family, lineHeight = t.bodyLarge.lineHeight * settings.textScale * 1.2f)
        ArticleTypography(
            body = body,
            headings = listOf(t.headlineSmall, t.titleLarge, t.titleMedium, t.titleMedium, t.titleSmall, t.titleSmall)
                .map { it.scaled().copy(fontWeight = FontWeight.SemiBold) },
            caption = t.bodySmall.scaled().copy(color = c.onSurfaceVariant, fontStyle = FontStyle.Italic),
            code = t.bodyMedium.scaled().copy(fontFamily = FontFamily.Monospace),
            link = SpanStyle(color = c.primary, textDecoration = TextDecoration.Underline),
            codeSpan = SpanStyle(fontFamily = FontFamily.Monospace, background = c.surfaceContainerHighest),
            highlight = SpanStyle(background = c.tertiaryContainer, color = c.onTertiaryContainer),
        )
    }
}

/** RichText as an AnnotatedString; links call [onLink] (the user tapped them). */
fun RichText.toAnnotated(typo: ArticleTypography, onLink: (String) -> Unit): AnnotatedString = buildAnnotatedString {
    append(text)
    for (s in spans) {
        when (s) {
            is Span.Link -> addLink(
                LinkAnnotation.Clickable(s.url, TextLinkStyles(typo.link)) { onLink(s.url) },
                s.start, s.end,
            )
            is Span.Style -> addStyle(
                when (s.style) {
                    RichStyle.Bold -> SpanStyle(fontWeight = FontWeight.Bold)
                    RichStyle.Italic -> SpanStyle(fontStyle = FontStyle.Italic)
                    RichStyle.Underline -> SpanStyle(textDecoration = TextDecoration.Underline)
                    RichStyle.Strike -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                    RichStyle.Code -> typo.codeSpan
                    RichStyle.Superscript -> SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em)
                    RichStyle.Subscript -> SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.75.em)
                    RichStyle.Highlight -> typo.highlight
                },
                s.start, s.end,
            )
        }
    }
}

/** One block of an article. */
@Composable
fun ArticleBlock(block: Block, account: Account, typo: ArticleTypography, onLink: (String) -> Unit, modifier: Modifier = Modifier) {
    when (block) {
        is Block.Paragraph -> Text(block.text.toAnnotated(typo, onLink), style = typo.body)
        is Block.Heading -> Text(
            block.text.toAnnotated(typo, onLink),
            style = typo.headings[(block.level - 1).coerceIn(0, 5)],
            modifier = Modifier.padding(top = 8.dp),
        )
        is Block.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.primary))
            Column(Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                block.blocks.forEach { ArticleBlock(it, account, typo, onLink) }
            }
        }
        is Block.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            block.items.forEachIndexed { i, item ->
                Row {
                    Text(
                        if (block.ordered) "${block.start + i}." else "•",
                        style = typo.body,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.widthIn(min = 28.dp).padding(end = 8.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        item.forEach { ArticleBlock(it, account, typo, onLink) }
                    }
                }
            }
        }
        is Block.Code -> Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                block.text,
                style = typo.code,
                softWrap = false,
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(16.dp),
            )
        }
        is Block.Image -> ArticleImage(block, account, typo, onLink, modifier)
        Block.Rule -> HorizontalDivider(Modifier.padding(vertical = 8.dp))
        is Block.Table -> ArticleTable(block, typo, onLink)
        is Block.Media -> {
            val audio = LocalArticleAudio.current
            val playable = if (audio != null) mediaUrl(account, block.url) else null
            if (block.kind == MediaKind.Audio && playable != null) {
                AudioCard(playable, block.title, audio!!)
            } else if (block.kind == MediaKind.Video && playable != null) {
                VideoCard(playable, imageUrl(account, block.poster.orEmpty(), ImageWidth.CARD), block.title, audio!!)
            } else {
                MediaCard(block, account, onLink)
            }
        }
    }
}

@Composable
private fun ArticleImage(block: Block.Image, account: Account, typo: ArticleTypography, onLink: (String) -> Unit, modifier: Modifier = Modifier) {
    // A thumbnail linking to its full size shows the full one (resized by the server).
    val url = imageUrl(account, block.full ?: block.src, ImageWidth.CARD) ?: return
    val ratio = if (block.full == null && (block.width ?: 0) > 0 && (block.height ?: 0) > 0) block.width!!.toFloat() / block.height!! else null
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AsyncImage(
            model = url,
            contentDescription = block.alt.ifEmpty { null },
            contentScale = ContentScale.Fit,
            modifier = modifier
                .then(if (ratio != null) Modifier.fillMaxWidth().aspectRatio(ratio.coerceIn(0.3f, 4f)) else Modifier.fillMaxWidth().heightIn(min = 48.dp))
                .clip(RoundedCornerShape(12.dp))
                .then(if (block.link != null) Modifier.clickable { onLink(block.link) } else Modifier),
        )
        block.caption?.let { Text(it.toAnnotated(typo, onLink), style = typo.caption) }
    }
}

/**
 * A table whose columns line up: each column is as wide as its widest cell
 * wants (within limits, so long text wraps), each row as tall as its
 * tallest cell. Wide tables scroll sideways.
 */
@Composable
private fun ArticleTable(block: Block.Table, typo: ArticleTypography, onLink: (String) -> Unit) {
    val line = MaterialTheme.colorScheme.outlineVariant
    val headerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val columns = block.rows.maxOf { it.size }
    val cellStyle = typo.body.copy(fontSize = typo.body.fontSize * 0.9f, lineHeight = typo.body.lineHeight * 0.9f)
    Box(
        Modifier.horizontalScroll(rememberScrollState())
            .border(1.dp, line, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp)),
    ) {
        Layout(
            content = {
                for (row in block.rows) {
                    for (c in 0 until columns) {
                        val cell = row.getOrNull(c)
                        Box(
                            Modifier
                                .background(if (cell?.header == true) headerColor else Color.Transparent)
                                .drawBehind {
                                    val w = 1.dp.toPx()
                                    if (c < columns - 1) drawRect(line, Offset(size.width - w, 0f), Size(w, size.height))
                                    drawRect(line, Offset(0f, size.height - w), Size(size.width, w))
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            if (cell != null) {
                                Text(
                                    cell.text.toAnnotated(typo, onLink),
                                    style = if (cell.header) cellStyle.copy(fontWeight = FontWeight.SemiBold) else cellStyle,
                                )
                            }
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val minW = 64.dp.roundToPx()
            val maxW = 260.dp.roundToPx()
            val rows = measurables.chunked(columns)
            val widths = IntArray(columns) { c ->
                rows.maxOf { it[c].maxIntrinsicWidth(Constraints.Infinity) }.coerceIn(minW, maxW)
            }
            val heights = rows.map { row -> row.indices.maxOf { c -> row[c].minIntrinsicHeight(widths[c]) } }
            val placeables = rows.mapIndexed { r, row ->
                row.mapIndexed { c, m -> m.measure(Constraints.fixed(widths[c], heights[r])) }
            }
            layout(widths.sum(), heights.sum()) {
                var y = 0
                placeables.forEachIndexed { r, row ->
                    var x = 0
                    row.forEachIndexed { c, p ->
                        p.place(x, y)
                        x += widths[c]
                    }
                    y += heights[r]
                }
            }
        }
    }
}

/** Media lives on other sites: a card that opens it only when tapped. */
@Composable
fun MediaCard(block: Block.Media, account: Account, onOpen: (String) -> Unit) {
    // Proxied video opens from the server in the browser; embeds on their site.
    val target = mediaUrl(account, block.url) ?: block.url
    val host = remember(target) { runCatching { java.net.URI(target).host.removePrefix("www.") }.getOrNull().orEmpty() }
    val label = when {
        block.kind == MediaKind.Audio -> stringResource(R.string.media_audio)
        host.contains("youtube") -> stringResource(R.string.media_youtube)
        host.contains("vimeo") -> stringResource(R.string.media_vimeo)
        else -> stringResource(R.string.media_video)
    }
    OutlinedCard(onClick = { onOpen(target) }, modifier = Modifier.fillMaxWidth()) {
        imageUrl(account, block.poster.orEmpty(), ImageWidth.CARD)?.let {
            AsyncImage(
                model = it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            )
        }
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(if (block.kind == MediaKind.Audio) R.drawable.ic_headphones else R.drawable.ic_play),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp),
            )
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Text(block.title.ifBlank { label }, style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.media_opens, host.ifEmpty { target }),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null)
        }
    }
}
