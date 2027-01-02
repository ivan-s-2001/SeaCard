package ru.merrcurys.seacard.features.main

import ru.merrcurys.seacard.core.design.wallet.*
import ru.merrcurys.seacard.features.wallet.searchKey
import ru.merrcurys.seacard.features.live.LiveShop
import ru.merrcurys.seacard.features.wallet.storeKeys

import android.graphics.drawable.BitmapDrawable
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.IOException
import java.text.Collator
import java.util.Locale
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.ui.layout.ContentScale
import ru.merrcurys.seacard.core.utils.CoverNames.coverNameMap
import ru.merrcurys.seacard.core.utils.SortType
import androidx.compose.material.icons.filled.Wallet
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import ru.merrcurys.seacard.core.design.GradientBackground
import ru.merrcurys.seacard.core.design.GradientUtils
import kotlin.text.substringBeforeLast

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardCoverPickerScreen(
    onCoverSelected: (String?) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val assetManager = context.assets
    val illustrated=rememberMascotStyle()
    val largeText=LocalDensity.current.fontScale>1.15f
    var loading by remember { mutableStateOf(true) }
    var coverList by remember { mutableStateOf(listOf<String>()) }
    var searchQuery by remember { mutableStateOf("") }
    var localOnly by remember { mutableStateOf(true) }
    val liveFiles = remember { LiveShop.entries.associateBy { it.file } }
    val localCatalog=remember(context){MascotCatalog.localCatalog(context) + liveFiles.keys}
    var currentSortType by remember { mutableStateOf(SortType.NAME_ASC) }
    var showFilterMenu by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    val availableSortTypes = remember {
        listOf(
            SortType.NAME_ASC,
            SortType.NAME_DESC,
            SortType.NAME_ASC_LATIN,
            SortType.NAME_DESC_LATIN
        )
    }
    val gradientColor = GradientUtils.loadGradientColorPref(context)
    GradientBackground(gradientColor = gradientColor) {
        BackHandler(onBack = onBack)
        LaunchedEffect(Unit) {
            try {
                coverList = withContext(Dispatchers.IO){assetManager.list("cards")?.filter { it.endsWith(".webp") && it !in setOf("perekrestok.webp","x5.webp","bristol.webp","chizhik.webp","krasnoebeloe.webp") } ?: emptyList()}
            } catch (e: IOException) {
                coverList = emptyList()
            } finally { loading=false }
        }
        val ruCollator = remember { Collator.getInstance(Locale.forLanguageTag("ru")).apply { strength = Collator.PRIMARY } }
        val enCollator = remember { Collator.getInstance(Locale.ENGLISH).apply { strength = Collator.PRIMARY } }
        val filteredCovers = remember(coverList, searchQuery, currentSortType, localOnly,localCatalog) {
            val normQuery = searchKey(searchQuery)
            coverList
                .filter { !localOnly || it in localCatalog }
                .filter { file ->
                    val name = coverNameMap[file] ?: file.substringBeforeLast('.')
                    storeKeys(name,file).any{normQuery in it}
                }
                .sortedWith { a, b ->
                    val left = coverNameMap[a] ?: a.substringBeforeLast('.')
                    val right = coverNameMap[b] ?: b.substringBeforeLast('.')
                    when (currentSortType) {
                        SortType.NAME_ASC -> ruCollator.compare(left, right)
                        SortType.NAME_DESC -> ruCollator.compare(right, left)
                        SortType.NAME_ASC_LATIN -> enCollator.compare(left, right)
                        SortType.NAME_DESC_LATIN -> enCollator.compare(right, left)
                        else -> ruCollator.compare(left, right)
                    }
                }
        }
        // Смена сортировки сбрасывает позицию через requestScrollToItem (до пересортировки),
        // а при поиске просто возвращаемся к началу списка.
        LaunchedEffect(searchQuery,localOnly) {
            if (filteredCovers.isNotEmpty()) {
                gridState.scrollToItem(0, 0)
            }
        }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        WalletTitle("Выберите магазин")
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = MaterialTheme.colorScheme.onSurface)
                        }
                    },
                    actions = {
                        IconButton(onClick = { showFilterMenu = true }) {
                            Icon(
                                imageVector = Icons.Default.FilterAlt,
                                contentDescription = "Сортировка",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                )
            },
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .consumeWindowInsets(innerPadding)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = innerPadding.calculateTopPadding()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    WalletSearchField(searchQuery,{searchQuery=it},"Найти магазин",
                        Modifier.padding(horizontal=WalletGrid.Edge,vertical=WalletGrid.S))
                    WalletSegments("Рыбинск", "Все обложки", !localOnly, { localOnly = !it },
                        modifier = Modifier.padding(horizontal = WalletGrid.Edge, vertical = WalletGrid.XS))
                    if(loading){
                        Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){CircularProgressIndicator()}
                    } else if (filteredCovers.isEmpty()) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(bottom = innerPadding.calculateBottomPadding())
                                ,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SearchOff,
                                contentDescription = "Нет карт",
                                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.18f),
                                modifier = Modifier.size(72.dp)
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Text(
                                text = "Магазин не найден",
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 30.sp,
                                modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Adaptive(minSize=if(largeText)220.dp else 136.dp),
                            contentPadding = PaddingValues(
                                start = WalletGrid.Edge,
                                top = WalletGrid.S,
                                end = WalletGrid.Edge,
                                bottom = innerPadding.calculateBottomPadding() + 84.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            flingBehavior = ScrollableDefaults.flingBehavior(),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filteredCovers, key = { it }) { coverName ->
                                val assetPath = "cards/$coverName"
                                val displayName = coverNameMap[coverName] ?: coverName.substringBeforeLast('.')
                                val interaction = remember { MutableInteractionSource() }
                                Surface(onClick = { onCoverSelected(assetPath) }, interactionSource = interaction,
                                    modifier = Modifier.walletPress(interaction), shape = WalletShapes.medium, color = Color.Transparent) {
                                    if(largeText){
                                        Row(Modifier.fillMaxWidth().heightIn(min=76.dp).padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                                            CatalogueCover(assetPath,displayName,illustrated,Modifier.width(88.dp).aspectRatio(1.574f),false)
                                            Spacer(Modifier.width(WalletGrid.M))
                                            Column(Modifier.weight(1f)) {
                                                Text(displayName,style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                                            }
                                        }
                                    }else{
                                        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                            CatalogueCover(assetPath,displayName,illustrated,Modifier.fillMaxWidth().aspectRatio(1.574f),true)
                                            if(!illustrated || coverName !in localCatalog)Text(displayName,style=MaterialTheme.typography.bodyMedium,
                                                maxLines=2,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(horizontal=4.dp,vertical=2.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Surface(color=Bg,modifier=Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    WalletPrimaryButton(onClick={onCoverSelected(null)},modifier=Modifier
                        .padding(horizontal=WalletGrid.Edge)
                        .padding(bottom=innerPadding.calculateBottomPadding()+WalletGrid.S,top=WalletGrid.S)
                        .fillMaxWidth()){
                        Icon(Icons.Filled.Add,null);Spacer(Modifier.width(WalletGrid.S));Text("Добавить вручную")
                    }
                }
            }
        }

        if (showFilterMenu) {
            SortTypeSheet(
                currentSortType = currentSortType,
                sortTypes = availableSortTypes,
                onSelect = { sortType ->
                    if (sortType != currentSortType) {
                        // Сбрасываем позицию на самый верх ДО пересортировки: иначе LazyGrid
                        // сначала «прилипнет» к первой карточке по ключу, а потом прыгнет наверх.
                        gridState.requestScrollToItem(0, 0)
                    }
                    currentSortType = sortType
                    showFilterMenu = false
                },
                onDismiss = { showFilterMenu = false }
            )
        }
    }
}

@Composable
internal fun CatalogueCover(assetPath:String,displayName:String,illustrated:Boolean,modifier:Modifier,showPlaceholderTitle:Boolean){
    val context=LocalContext.current
    val art=remember(assetPath,illustrated){if(illustrated)MascotCatalog.art(context,assetPath) else null}
    val model = remember(context, assetPath, illustrated) {
        "file:///android_asset/" + (art?.mascotPath ?: assetPath)
    }
    // Keep layout out of asynchronous image requests. Coil decodes a bounded
    // thumbnail and a main-thread effect publishes the completed bitmap once.
    val width = with(LocalDensity.current) { (if (showPlaceholderTitle) 180.dp else 88.dp).roundToPx() }
    var bitmap by remember(model, width) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(model, width) {
        val request = ImageRequest.Builder(context).data(model)
            .size(width, if (art != null) width else (width / 1.574f).toInt().coerceAtLeast(1)).build()
        val result = context.imageLoader.execute(request) as? SuccessResult
        bitmap = (result?.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
    }
    val shape = if (showPlaceholderTitle) WalletShapes.medium else RoundedCornerShape(14.dp)
    BoxWithConstraints(modifier.clip(shape).background(art?.let { Color(it.background) } ?: Panel),
        contentAlignment = Alignment.Center) {
        val cover = bitmap
        if (art != null) {
            MatteCardBackground(art.material, Modifier.fillMaxSize(), compact = true)
            if (showPlaceholderTitle) {
                val inset = maxWidth * .055f
                val titleSize = fitCardTitle(displayName, maxWidth * .54f - inset, (maxWidth.value * .081f)
                    .coerceIn(12f, 18f).sp, MaterialTheme.typography.titleLarge, minimum = 11.sp)
                Text(displayName, Modifier.align(Alignment.TopStart).fillMaxWidth(.54f)
                    .padding(start = inset, top = inset), style = MaterialTheme.typography.titleLarge,
                    fontSize = titleSize, lineHeight = (titleSize.value * 1.17f).sp,
                    color = Color(art.foreground), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            if (cover != null) {
                val position = if (showPlaceholderTitle) Alignment.CenterEnd else Alignment.Center
                Image(cover, null, modifier = Modifier.align(position)
                    .size(if (showPlaceholderTitle) maxWidth * .49f else maxHeight)
                    .testTag("catalogue-cover-ready"), contentScale = ContentScale.Fit)
            }
        } else if (cover != null) {
            Image(bitmap = cover, contentDescription = if (showPlaceholderTitle) displayName else null,
                modifier = Modifier.fillMaxSize().testTag("catalogue-cover-ready"), contentScale = ContentScale.Crop)
        } else if (showPlaceholderTitle) {
            Text(displayName, style = MaterialTheme.typography.titleMedium, color = Muted,
                modifier = Modifier.padding(8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
