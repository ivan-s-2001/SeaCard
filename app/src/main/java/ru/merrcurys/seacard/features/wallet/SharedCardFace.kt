package ru.merrcurys.seacard.features.wallet

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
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

/** The face is a physical object, not a second layout for the checkout.
 * The stack clips the same full face at its exposed edge. The ticket only reveals
 * more of that face and adds paper below; it never rearranges the face's children. */
internal data class FaceMetrics(
    val widthPx:Int,val heightPx:Int,val titleWidthPx:Int,val titleLines:Int,
    val titleFontSp:Float,val hasImage:Boolean
)
@Composable
internal fun SharedCardFace(
    face:WalletFace,star:Boolean,modifier:Modifier=Modifier,
    onImageReady:()->Unit={},onMetrics:(FaceMetrics)->Unit={},attachmentProgress:Float=0f
){
    val context=LocalContext.current
    val catalogArt=remember(face.frontCoverPath){MascotCatalog.art(context,face.frontCoverPath)}
    val art=catalogArt?:face.live?.let{MascotArt(it.file,MatteCardColors.of(it.color))}
    val model=remember(face.frontCoverPath,face.live,catalogArt){
        catalogArt?.let{"file:///android_asset/"+it.mascotPath} ?:face.live?.illustration
            ?:face.frontCoverPath?.let{if(it.startsWith("cards/"))"file:///android_asset/"+it else File(it)}
    }
    val argb=art?.background?:WalletPalette.cardTone(face.color)
    val tone=Color(argb)
    val foreground=Color(art?.foreground?:WalletPalette.cardForeground(argb))
    val density=LocalDensity.current
    val latestReady by rememberUpdatedState(onImageReady)
    val latestMetrics by rememberUpdatedState(onMetrics)
    val attached=attachmentProgress.coerceIn(0f,1f)
    val corner=CheckoutDesign.CARD_RADIUS.dp
    val lowerCorner=corner*(1f-attached)
    // The closed wallet face has four rounded corners. Once paper is attached,
    // the lower edge becomes straight, without a second outline or white wedges.
    val shape=if(attached==0f)WalletShapes.large else RoundedCornerShape(
        topStart=corner,topEnd=corner,bottomEnd=lowerCorner,bottomStart=lowerCorner)
    val rim=art?.let{Color(it.material.rim)}?:lerp(tone,Color.White,.22f)
    Surface(modifier=modifier,shape=shape,color=tone,
        border=if(attached==1f)null else BorderStroke(.7.dp,rim.copy(alpha=1f-attached))){
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width=maxWidth
            val height=maxHeight
            val titleFraction=if(model==null)1f else .57f
            if(art!=null)MatteCardBackground(art.material,Modifier.fillMaxSize(),compact=false)
            else Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color.White.copy(alpha=.07f),Color.Transparent,Color.Black.copy(alpha=.035f)))))
            if(model!=null){
                var loaded by remember(model){mutableStateOf(false)}
                val imageSize=if(art!=null)minOf(height*.99f,width*.63f) else minOf(height*.82f,width*.43f)
                AsyncImage(model=model,contentDescription=null,contentScale=ContentScale.Fit,
                    modifier=Modifier.align(Alignment.TopEnd).padding(top=width*.025f,end=width*.027f)
                        .size(imageSize).then(if(loaded)Modifier.testTag("cover-ready-"+face.name) else Modifier),
                    onSuccess={loaded=true;latestReady()},onError={loaded=false;latestReady()})
            }else LaunchedEffect(face.key){latestReady()}
            val preferred=(width.value*(if(face.name.length>18).065f else .073f)).coerceIn(19f,27f).sp
            val titleSize=fitCardTitle(face.name,width*titleFraction-26.dp-(if(star)20.dp else 0.dp),
                preferred,MaterialTheme.typography.titleLarge,weight=FontWeight.SemiBold)
            Row(Modifier.align(Alignment.TopStart).fillMaxWidth(titleFraction)
                .padding(start=18.dp,end=8.dp,top=14.dp,bottom=4.dp),
                verticalAlignment=Alignment.CenterVertically){
                Text(face.name,Modifier.weight(1f,fill=false).testTag("face-title-"+face.name),
                    fontSize=titleSize,lineHeight=(titleSize.value*1.14f).sp,
                    style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold,
                    color=foreground,maxLines=3,overflow=TextOverflow.Ellipsis,
                    onTextLayout={layout->
                        latestMetrics(FaceMetrics(with(density){width.roundToPx()},with(density){height.roundToPx()},
                            layout.size.width,layout.lineCount,titleSize.value,model!=null))
                    })
                if(star){Spacer(Modifier.width(4.dp));Icon(Icons.Default.Star,"Избранная карта",tint=foreground,modifier=Modifier.size(16.dp))}
            }
            Row(Modifier.align(Alignment.BottomStart).padding(18.dp),verticalAlignment=Alignment.CenterVertically){
                Icon(if(face.type=="none")Icons.Default.KeyboardArrowRight else Icons.Default.QrCodeScanner,
                    null,tint=foreground,modifier=Modifier.size(26.dp))
            }
        }
    }
}
