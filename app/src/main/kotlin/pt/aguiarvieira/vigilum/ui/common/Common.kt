package pt.aguiarvieira.vigilum.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import pt.aguiarvieira.vigilum.account.Account
import pt.aguiarvieira.vigilum.ui.images.ImageWidth
import pt.aguiarvieira.vigilum.ui.images.imageUrl

/** A feed's icon from the server, or its first letter. */
@Composable
fun FeedIcon(account: Account, icon: String, title: String, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    val url = imageUrl(account, icon, ImageWidth.ICON)
    val shape = RoundedCornerShape(size / 4)
    if (url == null) {
        Letter(title, size, modifier.clip(shape))
        return
    }
    SubcomposeAsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.size(size).clip(shape),
        error = { Letter(title, size, Modifier) },
        loading = { Box(Modifier.size(size).background(MaterialTheme.colorScheme.surfaceContainerHighest)) },
    )
}

@Composable
private fun Letter(title: String, size: Dp, modifier: Modifier) {
    val letter = title.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier.size(size).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            letter,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.5f).sp,
        )
    }
}

/** A small dot marking unread articles. */
@Composable
fun UnreadDot(modifier: Modifier = Modifier) {
    Box(modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
}

/** A centred message for empty or failed screens. */
@Composable
fun EmptyState(title: String, text: String?, modifier: Modifier = Modifier, extra: @Composable () -> Unit = {}) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center)
            if (text != null) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            extra()
        }
    }
}

