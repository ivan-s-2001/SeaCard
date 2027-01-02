package ru.merrcurys.seacard.features.wallet

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.graphics.Brush
import ru.merrcurys.seacard.features.quick.CardMotionOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import java.io.File
import ru.merrcurys.seacard.core.design.wallet.*

@Composable internal fun StoreLogo(model:Any?,name:String) {
    var loaded by remember(model){mutableStateOf(false)}
    Box(Modifier.size(WalletGrid.LogoWidth,WalletGrid.LogoHeight).clip(RoundedCornerShape(WalletGrid.S)).background(Border),contentAlignment=Alignment.Center) {
        if(!loaded)Text(name.take(1).ifBlank{"К"},fontSize=20.sp,fontWeight=FontWeight.Bold,color=Ink)
        if(model!=null)AsyncImage(model=model,contentDescription=null,contentScale=ContentScale.Crop,
            modifier=Modifier.fillMaxSize().then(if(loaded)Modifier.testTag("cover-ready-"+name) else Modifier),
            onSuccess={loaded=true},onError={loaded=false})
    }
}
internal val WalletFace.openLabel: String
    get() = when {
        this is WalletFace.Linked -> "Открыть онлайн-карту"
        type == "none" -> "Открыть карту"
        else -> "Открыть код"
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WalletCardRow(
    item: WalletItem, illustrated: Boolean, modifier: Modifier,
    onManage: () -> Unit, onClick: () -> Unit
) {
    val context = LocalContext.current
    val card = item.face
    val model = card.frontCoverPath?.let {
        if (it.startsWith("cards/")) "file:///android_asset/" + MascotCatalog.cover(context, it, illustrated) else File(it)
    }
    Row(
        modifier.fillMaxWidth().clip(WalletShapes.medium).background(Panel)
            .combinedClickable(role = Role.Button, onClickLabel = card.openLabel,
                onLongClickLabel = "Управление картой", onLongClick = onManage, onClick = onClick)
            .heightIn(min = 76.dp).padding(start = WalletGrid.M, end = WalletGrid.XS, top = WalletGrid.S, bottom = WalletGrid.S),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StoreLogo(model, card.name)
        Spacer(Modifier.width(WalletGrid.M))
        Column(Modifier.weight(1f)) {
            Text(card.name, style = MaterialTheme.typography.titleMedium, color = Ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.favorite) {
                    Icon(Icons.Default.Star, "Избранная карта", tint = Accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(WalletGrid.XS))
                }
                Text(item.caption, color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        IconButton(onClick = onManage) { Icon(Icons.Default.MoreHoriz, "Действия с картой ${card.name}", tint = Muted) }
    }
}

/** Full card faces with exactly one exposed, clickable header per overlapping card. */
@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun WalletDeck(cards:List<WalletItem>,illustrated:Boolean,modifier:Modifier=Modifier,onManage:(WalletFace)->Unit,onCard:(WalletFace,CardMotionOrigin?)->Unit) {
    val context=LocalContext.current
    val screenHeight=LocalConfiguration.current.screenHeightDp
    val density=LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val faceWidth=maxWidth
        val faceHeight=(maxWidth/1.62f).coerceIn(148.dp,232.dp)
        val exposed=((screenHeight-faceHeight.value-375f)/(cards.size-1).coerceAtLeast(1)).coerceIn(76f,100f).dp
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(exposed-faceHeight)) {
            cards.forEachIndexed { index, item ->
                val card = item.face
                val star = item.favorite
                key(card.key){
                    val front=index==cards.lastIndex
                    val art=if(illustrated) MascotCatalog.art(context,card.frontCoverPath) else null
                    val tone=Color(art?.background?:WalletPalette.cardTone(card.color))
                    val foreground=Color(art?.foreground?:WalletPalette.cardForeground(WalletPalette.cardTone(card.color)))
                    val interaction=remember{MutableInteractionSource()}
                    val pressed by interaction.collectIsPressedAsState()
                    val origin=remember(card.key){arrayOfNulls<CardMotionOrigin>(1)}
                    val pressScale by animateFloatAsState(if(pressed)0.991f else 1f,spring(dampingRatio=0.85f,stiffness=700f),label="card-press")
                    // The click target is exactly the exposed header, not the obscured full face.
                    // Otherwise Compose/accessibility taps the center of the hidden card and opens its neighbour.
                    Surface(modifier=Modifier.fillMaxWidth().height(faceHeight).zIndex(index.toFloat()).onGloballyPositioned{coords->
                        val point=coords.positionInWindow()
                        origin[0]=CardMotionOrigin.of(point.x,point.y,coords.size.width,coords.size.height,with(density){(if(front)faceHeight else exposed).toPx()})
                    }.graphicsLayer{scaleX=pressScale;scaleY=pressScale},
                        shape=WalletShapes.large,color=tone,border=BorderStroke(0.7.dp,lerp(tone,Color.White,0.22f)),
                        shadowElevation=if(front)5.dp else 2.dp) {
                        Box(Modifier.fillMaxSize()){
                            if(art!=null){
                                var loaded by remember(art.file){mutableStateOf(false)}
                                val imageSize=if(front)minOf(faceHeight*0.90f,faceWidth*0.455f) else faceWidth*0.31f
                                AsyncImage(model="file:///android_asset/"+art.mascotPath,contentDescription=null,
                                    contentScale=ContentScale.Fit,
                                    modifier=Modifier.align(if(front)Alignment.CenterEnd else Alignment.TopEnd)
                                        .padding(end=faceWidth*(if(front)0.027f else 0.055f),top=faceWidth*(if(front)0.035f else 0.019f))
                                        .size(imageSize)
                                        .then(if(loaded)Modifier.testTag("cover-ready-"+card.name) else Modifier),
                                    onSuccess={loaded=true})
                            }
                            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color.White.copy(alpha=0.07f),Color.Transparent,Color.Black.copy(alpha=0.035f)))))
                            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(if(front)faceHeight else exposed)
                                .combinedClickable(interactionSource=interaction,indication=null,role=Role.Button,onClickLabel=card.openLabel,onLongClickLabel="Управление картой",onLongClick={onManage(card)}){onCard(card,origin[0])}){
                                if(art!=null){
                                    Column(Modifier.align(Alignment.TopStart).fillMaxWidth(if(front)0.57f else 0.64f)
                                        .heightIn(min=exposed).padding(start=18.dp,end=8.dp,top=if(front)16.dp else 6.dp,bottom=if(front)8.dp else 4.dp),
                                        verticalArrangement=if(front)Arrangement.Top else Arrangement.Center){
                                        val preferred=(if(front)(faceWidth.value*(if(card.name.length>18)0.067f else 0.085f)).coerceIn(23f,31f) else (faceWidth.value*0.063f).coerceIn(18f,23f)).sp
                                        val titleSize=fitCardTitle(card.name,faceWidth*(if(front)0.57f else 0.64f)-26.dp-(if(star)20.dp else 0.dp),preferred,MaterialTheme.typography.titleLarge)
                                        Row(verticalAlignment=Alignment.CenterVertically){
                                            Text(card.name,modifier=Modifier.weight(1f,fill=false),style=MaterialTheme.typography.titleLarge,
                                                fontSize=titleSize,
                                                lineHeight=(titleSize.value*1.14f).sp,fontWeight=FontWeight.Bold,color=foreground,
                                                maxLines=if(front)3 else if(exposed>=90.dp)2 else 1,overflow=TextOverflow.Ellipsis)
                                            if(star){Spacer(Modifier.width(4.dp));Icon(Icons.Default.Star,"Избранная карта",tint=foreground,modifier=Modifier.size(16.dp))}
                                        }
                                        if (!front) FaceCaption(item, tone)
                                    }
                                    if (front) FaceCaption(item, tone, Modifier.align(Alignment.BottomStart).padding(WalletGrid.Edge))
                                }else{
                                    val model=card.frontCoverPath?.let{if(it.startsWith("cards/"))"file:///android_asset/"+it else File(it)}
                                    if(front&&model!=null){
                                        var artworkReady by remember(model){mutableStateOf(false)}
                                        AsyncImage(model=model,contentDescription=null,contentScale=ContentScale.Fit,
                                            modifier=Modifier.fillMaxSize().padding(top=exposed,bottom=8.dp,start=12.dp,end=12.dp)
                                                .then(if(artworkReady)Modifier.testTag("cover-ready-"+card.name) else Modifier),
                                            onSuccess={artworkReady=true},onError={artworkReady=false})
                                    }
                                    Row(Modifier.align(Alignment.TopStart).fillMaxWidth().height(exposed).padding(horizontal=WalletGrid.M),
                                        verticalAlignment=Alignment.CenterVertically){
                                        if(!front||model==null){StoreLogo(model,card.name);Spacer(Modifier.width(WalletGrid.M))}
                                        Column(Modifier.weight(1f)) {
                                            Text(card.name, style = MaterialTheme.typography.titleMedium, color = foreground,
                                                maxLines = if (exposed >= 90.dp) 2 else 1, overflow = TextOverflow.Ellipsis)
                                            FaceCaption(item, tone)
                                        }
                                        if(star)Icon(Icons.Default.Star,"Избранная карта",tint=foreground,modifier=Modifier.size(18.dp))
                                        Spacer(Modifier.width(WalletGrid.S))
                                        Icon(if(card.type=="none") Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.Default.QrCodeScanner,null,tint=foreground,modifier=Modifier.size(23.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FaceCaption(item: WalletItem, tone: Color, modifier: Modifier = Modifier) {
    val ink = Color(WalletPalette.cardForeground(tone.toArgb()))
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        val icon = when {
            item.face is WalletFace.Linked -> Icons.Default.Wifi
            item.face.type == "none" -> Icons.Default.CreditCard
            item.face.type == "qr" -> Icons.Default.QrCode2
            else -> Icons.Default.QrCodeScanner
        }
        Icon(icon, null, Modifier.size(16.dp), tint = ink)
        Text(item.caption, color = ink, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
    }
}
