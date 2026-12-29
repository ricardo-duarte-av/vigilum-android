package pt.aguiarvieira.vigilum.reader

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import pt.aguiarvieira.vigilum.reader.Block.Paragraph

class ArticleParserTest {
    private fun parse(html: String) = ArticleParser.parse(html, "https://site.example/posts/1")

    @Test
    fun paragraphsCollapseWhitespaceLikeABrowser() {
        val blocks = parse("<p>  Hello\n   <b>bold</b>   world </p>loose text<br>after break<div><p>nested</p></div>")
        assertThat(blocks).containsExactly(
            Paragraph(RichText("Hello bold world", listOf(Span.Style(6, 10, TextStyle.Bold)))),
            Paragraph(RichText("loose text\nafter break")),
            Paragraph(RichText("nested")),
        ).inOrder()
    }

    @Test
    fun inlineStylesAndLinks() {
        val p = parse("""<p><a href="/other">rel <em>it</em></a>, <a href="javascript:alert(1)">bad</a>, <code>x()</code> H<sub>2</sub>O</p>""")
            .single() as Paragraph
        assertThat(p.text.text).isEqualTo("rel it, bad, x() H2O")
        assertThat(p.text.spans).containsExactly(
            Span.Style(4, 6, TextStyle.Italic),
            Span.Link(0, 6, "https://site.example/other"),
            Span.Style(13, 16, TextStyle.Code),
            Span.Style(18, 19, TextStyle.Subscript),
        )
    }

    @Test
    fun onlyProxiedImagesAndNoTrackingPixels() {
        val blocks = parse(
            """<p>a<img src="https://tracker.example/x.gif">b</p>
               <img src="/img/s/u?x=1" alt=" A cat " width="640" height="480">
               <img src="/img/s/pixel" width="1" height="1">
               <a href="https://site.example/big"><img src="/img/s/linked"></a>""",
        )
        assertThat(blocks).containsExactly(
            Paragraph(RichText("ab")),
            Block.Image("/img/s/u?x=1", "A cat", null, 640, 480),
            Block.Image("/img/s/linked", "", null, null, null, link = "https://site.example/big"),
        ).inOrder()
    }

    @Test
    fun aParagraphSplitByAnImageKeepsItsStyles() {
        val blocks = parse("""<p><b>before <img src="/img/s/i"> after</b></p>""")
        assertThat(blocks).containsExactly(
            Paragraph(RichText("before", listOf(Span.Style(0, 6, TextStyle.Bold)))),
            Block.Image("/img/s/i", ""),
            Paragraph(RichText("after", listOf(Span.Style(0, 5, TextStyle.Bold)))),
        ).inOrder()
    }

    @Test
    fun figuresHeadingsQuotesListsCodeAndRules() {
        val blocks = parse(
            """<h2>Title <i>here</i></h2>
               <figure><picture><source srcset="/img/s/a 2x"><img src="/img/s/a"></picture><figcaption>The <b>cap</b></figcaption></figure>
               <blockquote><p>Quoted</p><p>Twice</p></blockquote>
               <ol start="3"><li>three</li><li>four<ul><li>inner</li></ul></li></ol>
               <pre><code>  indented
  code</code></pre>
               <hr><script>alert(1)</script>""",
        )
        assertThat(blocks).containsExactly(
            Block.Heading(2, RichText("Title here", listOf(Span.Style(6, 10, TextStyle.Italic)))),
            Block.Image("/img/s/a", "", RichText("The cap", listOf(Span.Style(4, 7, TextStyle.Bold)))),
            Block.Quote(listOf(Paragraph(RichText("Quoted")), Paragraph(RichText("Twice")))),
            Block.ListBlock(
                ordered = true,
                start = 3,
                items = listOf(
                    listOf(Paragraph(RichText("three"))),
                    listOf(Paragraph(RichText("four")), Block.ListBlock(false, 1, listOf(listOf(Paragraph(RichText("inner")))))),
                ),
            ),
            Block.Code("  indented\n  code"),
            Block.Rule,
        ).inOrder()
    }

    @Test
    fun tablesAndMedia() {
        val blocks = parse(
            """<table><tr><th>Name</th><th>Value</th></tr><tr><td>a</td><td><b>1</b></td></tr></table>
               <video poster="/img/s/poster" src="/media/s/v"></video>
               <audio><source src="/media/s/a"></audio>
               <audio src="https://cdn.example/not-proxied.mp3"></audio>
               <iframe src="https://www.youtube-nocookie.com/embed/abc" title="A talk"></iframe>
               <video src="javascript:x"></video>""",
        )
        assertThat(blocks).containsExactly(
            Block.Table(
                listOf(
                    listOf(Block.Cell(RichText("Name"), true), Block.Cell(RichText("Value"), true)),
                    listOf(Block.Cell(RichText("a"), false), Block.Cell(RichText("1", listOf(Span.Style(0, 1, TextStyle.Bold))), false)),
                ),
            ),
            Block.Media(MediaKind.Video, "/media/s/v", "/img/s/poster"),
            Block.Media(MediaKind.Audio, "/media/s/a"),
            Block.Media(MediaKind.Embed, "https://www.youtube-nocookie.com/embed/abc", title = "A talk"),
        ).inOrder()
    }

    @Test
    fun emptyAndBlank() {
        assertThat(parse("")).isEmpty()
        assertThat(parse("<p> </p><div>\n</div>")).isEmpty()
    }

    @Test
    fun thumbnailLinkingToItsFullImage() {
        val html = """<p><a href="https://w.example/full/a.jpg" data-image="/img/s/full"><img src="/img/s/thumb?w=1280" alt="a"></a></p>""" +
            """<p><a href="https://w.example/full/a.jpg" data-image="/img/s/full">Full image</a> · <a href="https://w.example/w/a">Page</a>""" +
            """ <a href="https://w.example/b.jpg" data-image="https://evil.example/b.jpg">bad</a></p>"""
        val image = parse(html).first() as Block.Image
        assertThat(image.src).isEqualTo("/img/s/thumb?w=1280")
        assertThat(image.link).isEqualTo("https://w.example/full/a.jpg")
        assertThat(image.full).isEqualTo("/img/s/full")
        // Only server paths count; the page link is no image.
        assertThat(ArticleParser.imageLinks(html, "https://site.example/")).containsExactly("https://w.example/full/a.jpg", "/img/s/full")
    }
}
