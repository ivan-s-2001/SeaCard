package ru.merrcurys.seacard.features.main

import ru.merrcurys.seacard.core.design.wallet.*

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import ru.merrcurys.seacard.features.wallet.searchKey
import ru.merrcurys.seacard.features.wallet.storeKeys
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.dp
import java.io.IOException
import java.text.Collator
import java.util.Locale
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.ui.layout.ContentScale
import ru.merrcurys.seacard.core.utils.CoverNames.coverNameMap
import ru.merrcurys.seacard.core.utils.SortType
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
    val cache = remember { ThumbnailCache() }
    val focus = LocalFocusManager.current
    val illustrated=rememberMascotStyle()
    val largeText=LocalDensity.current.fontScale>1.15f
    var loading by remember { mutableStateOf(true) }
    var coverList by remember { mutableStateOf(listOf<String>()) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var currentSortType by rememberSaveable { mutableStateOf(SortType.NAME_ASC) }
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
    fun search(value: String) {
        gridState.requestScrollToItem(0)
        searchQuery = value.take(100)
    }
    val gradientColor = GradientUtils.loadGradientColorPref(context)
    GradientBackground(gradientColor = gradientColor) {
        BackHandler { if (searchQuery.isNotEmpty()) search("") else onBack() }
        LaunchedEffect(Unit) {
            try {
                coverList = withContext(Dispatchers.IO){assetManager.list("cards")?.filter { it.endsWith(".webp") } ?: emptyList()}
            } catch (e: IOException) {
                coverList = emptyList()
            } finally { loading=false }
        }
        val ruCollator = remember { Collator.getInstance(Locale.forLanguageTag("ru")).apply { strength = Collator.PRIMARY } }
        val enCollator = remember { Collator.getInstance(Locale.ENGLISH).apply { strength = Collator.PRIMARY } }
        val index = remember(coverList) {
            coverList.associateWith { file -> storeKeys(coverNameMap[file] ?: file.substringBeforeLast('.'), file) }
        }
        val sorted = remember(coverList, currentSortType) {
            coverList.sortedWith { a, b ->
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
        val filteredCovers = remember(sorted, searchQuery) {
            val query = searchKey(searchQuery)
            if (query.isBlank()) sorted else sorted.filter { file -> index.getValue(file).any { query in it } }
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
                    WalletSearchField(searchQuery,::search,"Найти магазин",
                        Modifier.padding(horizontal=WalletGrid.Edge,vertical=WalletGrid.S))
                    if(loading){
                        Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){CircularProgressIndicator()}
                    } else if (filteredCovers.isEmpty()) {
                        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                            .padding(bottom = innerPadding.calculateBottomPadding() + 84.dp)) {
                            WalletEmpty("Магазин не найден", "Попробуйте другое название или отсканируйте карту без обложки.",
                                Icons.Filled.SearchOff, if (searchQuery.isNotEmpty()) "Сбросить поиск" else null) {
                                search("")
                                focus.clearFocus()
                            }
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
                                Surface(onClick={onCoverSelected(assetPath)},shape=WalletShapes.large,color=Color.Transparent) {
                                    if(largeText){
                                        Row(Modifier.fillMaxWidth().heightIn(min=76.dp).padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                                            CatalogueCover(cache,assetPath,displayName,illustrated,Modifier.width(88.dp).aspectRatio(1.574f),false)
                                            Spacer(Modifier.width(WalletGrid.M))
                                            Text(displayName,style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
                                        }
                                    }else{
                                        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                            CatalogueCover(cache,assetPath,displayName,illustrated,Modifier.fillMaxWidth().aspectRatio(1.574f),true)
                                            if(!illustrated)Text(displayName,style=MaterialTheme.typography.bodyMedium,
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
                        Icon(Icons.Filled.Add,null);Spacer(Modifier.width(WalletGrid.S));Text("Сканировать без обложки")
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

/** Bound decoded memory to the lifetime of the picker. No measuring Compose nodes on the decoder. */
private class ThumbnailCache : LruCache<String, Bitmap>(8 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
}

@Composable
private fun CatalogueCover(
    cache: ThumbnailCache, assetPath: String, displayName: String, illustrated: Boolean,
    modifier: Modifier, showPlaceholderTitle: Boolean
) {
    val context = LocalContext.current
    val art = remember(assetPath, illustrated) { if (illustrated) MascotCatalog.art(context, assetPath) else null }
    val path = art?.coverPath ?: assetPath
    val sample = if (showPlaceholderTitle) 1 else 2
    val cacheKey = "$path@$sample"
    val bitmap by key(cacheKey) {
        produceState<Bitmap?>(initialValue = cache.get(cacheKey)) {
            if (value != null) return@produceState
            val decoded = withContext(Dispatchers.IO) {
                try {
                    context.assets.open(path).use { stream ->
                        BitmapFactory.decodeStream(stream, null, BitmapFactory.Options().apply { inSampleSize = sample })
                    }?.also { cache.put(cacheKey, it) }
                } catch (_: IOException) { null }
            }
            withContext(Dispatchers.Main.immediate) { value = decoded }
        }
    }
    Box(modifier.background(art?.let { Color(it.background) } ?: Panel, WalletShapes.medium).clip(WalletShapes.medium),
        contentAlignment = Alignment.Center) {
        val thumb = bitmap
        if (thumb != null) {
            Image(thumb.asImageBitmap(), if (showPlaceholderTitle) displayName else null,
                modifier = Modifier.fillMaxSize().testTag("catalogue-cover-ready"), contentScale = ContentScale.Crop)
        } else if (showPlaceholderTitle) {
            Text(displayName, style = MaterialTheme.typography.titleMedium,
                color = art?.let { Color(WalletPalette.cardForeground(it.background)) } ?: Muted,
                modifier = Modifier.padding(WalletGrid.S), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
