package pt.aguiarvieira.vigilum.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.test.FakeImageLoaderEngine
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pt.aguiarvieira.vigilum.R
import pt.aguiarvieira.vigilum.data.FeedItem
import pt.aguiarvieira.vigilum.data.FolderItem
import pt.aguiarvieira.vigilum.data.ListLayout
import pt.aguiarvieira.vigilum.data.ReaderSettings
import pt.aguiarvieira.vigilum.data.Source
import pt.aguiarvieira.vigilum.data.SourcesOverview
import pt.aguiarvieira.vigilum.data.ThemeMode
import pt.aguiarvieira.vigilum.data.db.EntryEntity
import pt.aguiarvieira.vigilum.data.db.EntryListItem
import pt.aguiarvieira.vigilum.data.db.FolderEntity
import pt.aguiarvieira.vigilum.data.db.SubscriptionEntity
import pt.aguiarvieira.vigilum.media.AudioPlayer
import pt.aguiarvieira.vigilum.reader.ArticleParser
import pt.aguiarvieira.vigilum.testing.testAccount
import pt.aguiarvieira.vigilum.ui.articles.ArticleActions
import pt.aguiarvieira.vigilum.ui.common.LocalNow
import pt.aguiarvieira.vigilum.ui.articles.ArticlesContent
import pt.aguiarvieira.vigilum.ui.articles.ArticlesUiState
import pt.aguiarvieira.vigilum.ui.reader.ArticlePage
import pt.aguiarvieira.vigilum.ui.reader.PageState
import pt.aguiarvieira.vigilum.ui.reader.ReaderToolbar
import pt.aguiarvieira.vigilum.ui.sources.SourcesContent
import pt.aguiarvieira.vigilum.ui.sources.SourcesUiState
import pt.aguiarvieira.vigilum.ui.theme.VigilumTheme
import java.util.Calendar
import kotlin.coroutines.EmptyCoroutineContext

/**
 * The store listing's pictures (fastlane/metadata/android/en-US/images),
 * drawn from the app's own screens with made-up feeds. They are written only
 * when recording (`-Pscreenshots`), which CI does on pushes to main; other
 * test runs just compose the screens.
 */
@OptIn(ExperimentalCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xxhdpi")
class StoreScreenshots {
    @get:Rule val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val account = testAccount("https://vigilum.example/api/v1").copy(name = "Me")

    @Before
    fun fakeImages() {
        val engine = FakeImageLoaderEngine.Builder().apply {
            PICTURES.forEach { name ->
                val bitmap = javaClass.classLoader!!.getResourceAsStream("screenshots/$name")!!.use(BitmapFactory::decodeStream)
                val path = "/img/s/" + name.substringBefore('.')
                intercept({ it.toString().substringBefore('?').endsWith(path) }, bitmap.asImage())
            }
        }.build()
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(context).components { add(engine) }.coroutineContext(EmptyCoroutineContext).build(),
        )
    }

    @After
    fun resetImages() = SingletonImageLoader.reset()

    @Test
    fun sources() = shot("1_sources") {
        VigilumTheme(ThemeMode.Light) {
            SourcesContent(
                account, SourcesUiState(OVERVIEW), selected = null,
                onOpen = {}, onSignOut = {}, onRefresh = {}, onToggleFolder = {},
            )
        }
    }

    @Test
    fun cards() = shot("2_cards") {
        VigilumTheme(ThemeMode.Light) {
            ArticlesContent(
                account, Source.All, ArticlesUiState(loaded = true, items = ARTICLES, layout = ListLayout.Cards),
                selectedId = null, showBack = true, snackbar = SnackbarHostState(), actions = NoActions,
            )
        }
    }

    @Test
    fun reader() = shot("3_reader") {
        VigilumTheme(ThemeMode.Light) { Reader() }
    }

    @Test
    fun gallery() = shot("4_gallery") {
        VigilumTheme(ThemeMode.Dark) {
            ArticlesContent(
                account, Source.Folder(2, "Photography"),
                ArticlesUiState(loaded = true, items = ARTICLES.sortedBy { it.title.length }, layout = ListLayout.Gallery, unreadOnly = false),
                selectedId = null, showBack = true, snackbar = SnackbarHostState(), actions = NoActions,
            )
        }
    }

    @Test
    fun list() = shot("5_list") {
        VigilumTheme(ThemeMode.Black) {
            ArticlesContent(
                account, Source.All, ArticlesUiState(loaded = true, items = ARTICLES, layout = ListLayout.List, unreadOnly = false),
                selectedId = null, showBack = true, snackbar = SnackbarHostState(), actions = NoActions,
            )
        }
    }

    @Test
    @Config(qualifiers = "w512dp-h512dp-mdpi")
    fun icon() = shot("icon", dir = IMAGES) {
        Box(Modifier.fillMaxSize().background(colorResource(R.color.ic_launcher_background))) {
            Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.fillMaxSize())
        }
    }

    @Test
    @Config(qualifiers = "w1024dp-h500dp-mdpi")
    fun featureGraphic() = shot("featureGraphic", dir = IMAGES) {
        val brand = colorResource(R.color.ic_launcher_background)
        Box(
            Modifier.fillMaxSize().background(Brush.linearGradient(listOf(brand, Color(0xFF6A4FB3), Color(0xFFE9785E)))),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                Box(Modifier.size(200.dp).clip(RoundedCornerShape(48.dp)).background(brand)) {
                    Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.fillMaxSize())
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Vigilum", color = Color.White, fontSize = 88.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Your feeds, on your own server.\nOffline, private, with push.",
                        color = Color.White.copy(alpha = 0.9f), fontSize = 30.sp, lineHeight = 40.sp,
                    )
                }
            }
        }
    }

    @Composable
    private fun Reader() {
        val entry = EntryEntity(
            id = 3, feedId = 30, feedTitle = "Tidewater Journal", url = "https://tidewater.example/harbor",
            title = "The harbour at dusk, when the working boats come home",
            author = "Marta Costa", summary = "", content = ARTICLE_HTML, image = "/img/s/harbor", icon = "/img/s/icon_wave",
            enclosures = "[]", publishedAt = at(9, 30), read = false, starred = true, readAt = 0, starredAt = 0, updatedAt = 0,
        )
        val state = PageState.Ready(entry, ArticleParser.parse(ARTICLE_HTML, entry.url), showHero = true, showSummary = false)
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {},
                    navigationIcon = { IconButton(onClick = {}) { Icon(painterResource(R.drawable.ic_arrow_back), null) } },
                    actions = { IconButton(onClick = {}) { Icon(painterResource(R.drawable.ic_text_size), null) } },
                )
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                ArticlePage(account, state, ReaderSettings(), AudioPlayer(context), {}, { _, _ -> }, shared = false)
                ReaderToolbar(entry, {}, {}, {}, {}, Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
            }
        }
    }

    private fun shot(name: String, dir: String = PHONE, content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalNow provides { at(12, 0) }) { MaterialTheme { content() } }
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("$dir/$name.png")
    }

    private object NoActions : ArticleActions {
        override fun back() = Unit
        override fun open(item: EntryListItem) = Unit
        override fun toggleRead(item: EntryListItem) = Unit
        override fun toggleStar(item: EntryListItem) = Unit
        override fun markAllRead() = Unit
        override fun refresh() = Unit
        override fun setUnreadOnly(unreadOnly: Boolean) = Unit
        override fun setLayout(layout: ListLayout?) = Unit
    }

    private companion object {
        /** Relative to the app module, where Gradle runs the tests. */
        const val IMAGES = "../fastlane/metadata/android/en-US/images"
        const val PHONE = "$IMAGES/phoneScreenshots"

        val PICTURES = listOf("dawn", "alpine", "harbor", "forest", "dunes", "night", "city").map { "$it.jpg" } +
            listOf("orbit", "leaf", "wave", "bolt", "lens", "book").map { "icon_$it.png" }

        /** Today at a fixed time, so the pictures do not change from run to run. */
        fun at(hour: Int, minute: Int): Long = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        fun article(id: Long, feed: Feed, title: String, summary: String, image: String, hour: Int, minute: Int, read: Boolean = false, starred: Boolean = false) =
            EntryListItem(
                id = id, feedId = feed.id, feedTitle = feed.title, url = "", title = title, summary = summary,
                image = if (image.isEmpty()) "" else "/img/s/$image", icon = "/img/s/icon_${feed.icon}",
                publishedAt = at(hour, minute), read = read, starred = starred,
            )

        class Feed(val id: Long, val title: String, val icon: String)

        val ORBITAL = Feed(10, "Orbital Weekly", "orbit")
        val FIELD = Feed(20, "Green Field Notes", "leaf")
        val TIDE = Feed(30, "Tidewater Journal", "wave")
        val CIRCUITS = Feed(40, "Small Circuits", "bolt")
        val LENS = Feed(50, "Lens & Light", "lens")
        val LONG = Feed(60, "The Long Read", "book")

        val ARTICLES = listOf(
            article(1, LENS, "Chasing the first light over the ridge", "Four mornings, one tripod and a lot of patience: notes from a week above the clouds.", "dawn", 11, 40),
            article(2, ORBITAL, "A quiet moon, a loud week for launches", "Three missions lift off in five days, and one of them carries a telescope the size of a fridge.", "night", 11, 5, starred = true),
            article(3, TIDE, "The harbour at dusk, when the working boats come home", "Fishing crews, net menders and the last ferry: an evening on the quay.", "harbor", 9, 30),
            article(4, FIELD, "What an old forest teaches about patience", "Some of these trees were saplings when the town was founded.", "forest", 8, 50, read = true),
            article(5, CIRCUITS, "Building a tiny weather station that runs for a year on two batteries", "A microcontroller, three sensors and a lot of sleeping.", "", 8, 15),
            article(6, LONG, "The city that never quite sleeps", "Night shifts, bakeries and the people who keep the lights on.", "city", 7, 45, read = true),
            article(7, LENS, "Alpine lakes, in colour", "Why the water up there looks unreal, and how to photograph it honestly.", "alpine", 7, 10),
            article(8, FIELD, "Dunes on the move", "Wind, sand and a coastline that redraws itself every winter.", "dunes", 6, 30, read = true),
        )

        fun sub(feed: Feed, folderId: Long?) = SubscriptionEntity(
            id = feed.id, feedId = feed.id, folderId = folderId, title = feed.title, customTitle = "", feedUrl = "", siteUrl = "",
            icon = "/img/s/icon_${feed.icon}", push = false, lastSuccessAt = 0, errorCount = 0, lastError = "",
        )

        fun latest(feed: Feed) = ARTICLES.firstOrNull { it.feedId == feed.id }

        val OVERVIEW = SourcesOverview(
            unread = 42, starred = 7,
            folders = listOf(
                FolderItem(FolderEntity(1, "Science", 0), listOf(FeedItem(sub(ORBITAL, 1), 12, latest(ORBITAL)), FeedItem(sub(CIRCUITS, 1), 5, latest(CIRCUITS)))),
                FolderItem(FolderEntity(2, "Photography", 1), listOf(FeedItem(sub(LENS, 2), 9, latest(LENS)), FeedItem(sub(FIELD, 2), 4, latest(FIELD)))),
            ),
            unfiled = listOf(FeedItem(sub(TIDE, null), 8, latest(TIDE)), FeedItem(sub(LONG, null), 4, latest(LONG))),
            latest = ARTICLES.first(),
            latestStarred = ARTICLES[1],
        )

        val ARTICLE_HTML = """
            <p>By six the light has gone gold and the first of the working boats rounds the breakwater, gulls in tow.
            Within the hour the quay is full: crates, ropes, engines ticking as they cool.</p>
            <h2>Nets, knots and the last ferry</h2>
            <p>Mending a net is slow work. Most of the menders learned it from a parent, and most of them say
            the same thing: <em>you never finish, you just stop for the day.</em></p>
            <blockquote><p>The sea gives you the schedule. You only get to choose your coffee.</p></blockquote>
            <ul><li>First boats: around 18:00</li><li>Auction: 19:30, weekdays</li><li>Last ferry: 21:10</li></ul>
            <p>When the ferry leaves, the harbour goes quiet all at once.</p>
        """.trimIndent()
    }
}
