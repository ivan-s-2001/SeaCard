package ru.merrcurys.seacard.features.wallet

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import ru.merrcurys.seacard.core.design.wallet.*
import java.io.File

internal data class FaceMetrics(
    val widthPx: Int, val heightPx: Int, val titleWidthPx: Int, val titleLines: Int,
    val titleFontSp: Float, val hasImage: Boolean
)

@Composable
internal fun FormatMark(face: WalletFace, ink: Color, modifier: Modifier) {
    when {
        face.live != null -> Icon(Icons.Default.Sync, null, modifier, tint = ink)
        face.type == "none" -> Icon(Icons.Default.CreditCard, null, modifier, tint = ink)
        face.square -> Icon(Icons.Default.QrCode2, null, modifier, tint = ink)
        else -> Canvas(modifier) {
            val unit = size.width / 21f
            for (x in intArrayOf(1, 4, 6, 10, 13, 17, 19)) {
                drawRect(ink, Offset(x * unit, size.height * .16f),
                    Size(if (x == 1 || x == 6 || x == 13) 2 * unit else unit, size.height * .68f))
            }
        }
    }
}

/**
 * The heading measures each exposed strip. Only the background extends behind the
 * next rounded corners. The title, the caption and the hit target always agree.
 */
@Composable
internal fun SharedCardFace(
    face: WalletFace, star: Boolean, modifier: Modifier = Modifier,
    onImageReady: () -> Unit = {}, onMetrics: (FaceMetrics) -> Unit = {},
    attachmentProgress: Float = 0f, folded: Boolean = false, inDeck: Boolean = false,
    visibleFraction: () -> Float = { 1f }, draftPhoto: android.graphics.Bitmap? = null
) {
    val context = LocalContext.current
    val art = remember(face.frontCoverPath, face.live) {
        MascotCatalog.art(context, face.frontCoverPath)
            ?: face.live?.let { MascotArt(it.file, MatteCardColors.of(it.color)) }
    }
    val model = remember(face.frontCoverPath, art, draftPhoto) {
        draftPhoto ?: art?.let { "file:///android_asset/" + it.mascotPath }
            ?: face.frontCoverPath?.let { if (it.startsWith("cards/")) "file:///android_asset/$it" else File(it) }
    }
    val colors = remember(art, face.color) { art?.material ?: MatteCardColors.of(face.color) }
    val ink = Color(colors.foreground)
    val density = LocalDensity.current
    val ready by rememberUpdatedState(onImageReady)
    val metrics by rememberUpdatedState(onMetrics)
    val attached = attachmentProgress.coerceIn(0f, 1f)
    val radius = CheckoutDesign.CARD_RADIUS.dp
    val lower = radius * (1f - attached)
    val shape = RoundedCornerShape(radius, radius, lower, lower)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = maxWidth
        val height = if (inDeck) CheckoutDesign.faceHeight(width.value).dp else maxHeight
        val textFraction = if (model == null) 1f else .57f
        val small = height <= 126.dp || density.fontScale > 1.3f
        val inset = if (small) 14.dp else 19.dp
        val area = if (folded) Modifier.heightIn(min = 88.dp, max = height) else Modifier.height(height)
        Box(Modifier.fillMaxWidth().then(area)) {
            // Reserve exactly one full face for the shader, independent of title length.
            Box(Modifier.matchParentSize().drawWithContent {
                val bleed = (radius + 3.dp).toPx()
                clipRect(-bleed, -bleed, size.width + bleed, size.height + bleed) { this@drawWithContent.drawContent() }
            }) {
                Surface(
                    Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).height(height),
                    shape = shape, color = Color(colors.background),
                    shadowElevation = if (inDeck) 2.dp else 0.dp,
                    border = if (attached == 1f) null else BorderStroke(.7.dp, Color(colors.rim).copy(alpha = 1f - attached))
                ) {
                    MatteCardBackground(colors, Modifier.fillMaxSize())
                }
            }
            if (model != null) {
                var loaded by remember(model) { mutableStateOf(false) }
                BoxWithConstraints(Modifier.matchParentSize()) {
                    val visible = maxHeight
                    val side = minOf(height, width * if (art != null) .5f else .41f)
                    val photo = if (art == null) Modifier.clip(WalletShapes.medium) else Modifier
                    AsyncImage(
                        model = model, contentDescription = null, contentScale = ContentScale.Fit,
                        modifier = Modifier.align(Alignment.TopEnd).padding(end = width * if (art == null) .035f else .01f)
                            .wrapContentHeight(Alignment.Top, unbounded = true).size(side)
                            .graphicsLayer {
                                val exposed = if (folded) visible.toPx() else height.toPx() * visibleFraction()
                                val scale = (exposed * 1.06f / size.height.coerceAtLeast(1f)).coerceAtMost(1f)
                                scaleX = scale
                                scaleY = scale
                                translationY = (exposed - size.height) / 2f
                            }.then(photo).then(if (loaded) Modifier.testTag("cover-ready-" + face.name) else Modifier),
                        onSuccess = { loaded = true; ready() }, onError = { loaded = false; ready() })
                }
            } else LaunchedEffect(face.key) { ready() }

            val preferred = if (small) 19.sp else (width.value * .069f).coerceIn(20f, 26f).sp
            val titleStyle = MaterialTheme.typography.titleLarge
            val titleSize = fitCardTitle(face.name, width * textFraction - inset - 8.dp,
                preferred, titleStyle, weight = FontWeight.Bold)
            Column(Modifier.fillMaxWidth(textFraction)
                .padding(start = inset, end = 8.dp, top = if (small) 10.dp else 17.dp, bottom = if (small) 6.dp else 16.dp)) {
                Text(face.name, Modifier.testTag("face-title-" + face.name),
                    fontSize = titleSize, lineHeight = (titleSize.value * 1.16f).sp,
                    style = titleStyle, fontWeight = FontWeight.Bold, color = ink,
                    maxLines = if (small) 2 else 3, overflow = TextOverflow.Ellipsis,
                    onTextLayout = { layout ->
                        metrics(FaceMetrics(with(density) { width.roundToPx() }, with(density) { height.roundToPx() },
                            layout.size.width, layout.lineCount, titleSize.value, model != null))
                    })
                Spacer(Modifier.height(if (small) 4.dp else 7.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (star) Icon(Icons.Default.Star, "Избранная карта", Modifier.size(16.dp), tint = ink)
                    FormatMark(face, ink, Modifier.size(18.dp))
                    val captionSpace = width * textFraction - inset - 8.dp - 23.dp - (if (star) 21.dp else 0.dp)
                    val label = when {
                        face.live == null || captionSpace.value >= 134f * density.fontScale -> face.caption
                        face.live.pdf417 -> "Код онлайн"
                        else -> "QR онлайн"
                    }
                    Text(label, fontSize = 13.sp, lineHeight = 17.sp, color = ink, maxLines = 2,
                        fontWeight = FontWeight.Medium, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
