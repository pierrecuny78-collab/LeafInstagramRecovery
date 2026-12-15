package com.leafvibe.leafinstagramrecovery

import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Switch
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Bibliothèque de savoir en vidéo, inspirée de Wikipédia pour la recherche
 * et d'Instagram pour le défilement vertical — mais uniquement dans la
 * bibliothèque de Pierre, sans retourner dans Instagram.
 *
 * Couches de données :
 *  - JSON originaux déposés : copies immuables + registre (page Paramètres) ;
 *  - bibliothèque/playlists : modifiables librement, sans jamais toucher aux originaux.
 */
class InstagramLibraryActivity : ComponentActivity() {
    private lateinit var db: InstagramLibraryDb
    private lateinit var jsonStore: JsonSourceStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = InstagramLibraryDb(this)
        jsonStore = JsonSourceStore(File(filesDir, "json_originals"))
        val sharedPrefs = getSharedPreferences("leaf_recovery", MODE_PRIVATE)
        val themeChoice = sharedPrefs.getString("theme_choice", "Violet") ?: "Violet"
        val initialPreferences = LibraryPreferences.fromMap(
            LibraryPreferences().toMap().keys.associateWith { sharedPrefs.getString(it, null) }
        )
        requestedOrientation = when (initialPreferences.rotationMode) {
            RotationMode.SYSTEME -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            RotationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            RotationMode.PAYSAGE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        val colors = when (themeChoice) {
            "Océan" -> lightColorScheme(
                primary = Color(0xFF006A75), secondary = Color(0xFF4B6268),
                background = Color(0xFFF2FAFB), surface = Color(0xFFF2FAFB)
            )
            "Forêt" -> lightColorScheme(
                primary = Color(0xFF386A45), secondary = Color(0xFF52634F),
                background = Color(0xFFF4F8F1), surface = Color(0xFFF4F8F1)
            )
            "Sombre" -> darkColorScheme(primary = Color(0xFFD0BCFF))
            "Rose" -> lightColorScheme(
                primary = Color(0xFF985477), secondary = Color(0xFF765568),
                background = Color(0xFFFFF7FA), surface = Color(0xFFFFF7FA)
            )
            else -> lightColorScheme(
                primary = Color(0xFF6750A4), secondary = Color(0xFF625B71),
                background = Color(0xFFFFF7FF), surface = Color(0xFFFFF7FF)
            )
        }
        setContent {
            MaterialTheme(colorScheme = colors) {
                LibraryApp(db, jsonStore, initialPreferences, ::exportLibrary, ::openExternal)
            }
        }
    }

    private fun openExternal(item: InstagramLibraryItem) {
        if (item.permalink.isNotBlank()) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.permalink))) }
        }
    }

    private fun exportLibrary(uri: Uri, done: (String) -> Unit) {
        lifecycleScope.launch {
            runCatching {
                val json = withContext(Dispatchers.IO) { db.exportJson() }
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)
                        ?.use { it.write(json) } ?: error("Impossible de créer le fichier.")
                }
                done("Bibliothèque exportée (playlists, notes, favoris inclus).")
            }.onFailure { done("Export impossible : ${it.message}") }
        }
    }
}

private data class PendingImport(
    val record: JsonSourceRecord,
    val preview: InstagramImportPreview,
    val alreadyDeposited: Boolean
)

private data class FeedOverlay(
    val title: String,
    val items: List<InstagramLibraryItem>,
    val startIndex: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryApp(
    db: InstagramLibraryDb,
    jsonStore: JsonSourceStore,
    initialPreferences: LibraryPreferences,
    export: (Uri, (String) -> Unit) -> Unit,
    openExternal: (InstagramLibraryItem) -> Unit
) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    var preferences by remember { mutableStateOf(initialPreferences) }
    var pageName by rememberSaveable { mutableStateOf(initialPreferences.defaultPage.name) }
    val page = LibraryPage.fromName(pageName)
    var feedOverlay by remember { mutableStateOf<FeedOverlay?>(null) }
    var homeCategory by rememberSaveable { mutableStateOf(HomeFeedFilter.ALL) }

    fun updatePreferences(updated: LibraryPreferences) {
        preferences = updated
        val editor = context.getSharedPreferences(
            "leaf_recovery", android.content.Context.MODE_PRIVATE
        ).edit()
        updated.toMap().forEach { (key, value) -> editor.putString(key, value) }
        editor.apply()
        activity?.requestedOrientation = when (updated.rotationMode) {
            RotationMode.SYSTEME -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            RotationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            RotationMode.PAYSAGE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
    }
    var refreshTick by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf("") }
    var busyLabel by remember { mutableStateOf<String?>(null) }
    var busyJob by remember { mutableStateOf<Job?>(null) }
    var editing by remember { mutableStateOf<InstagramLibraryItem?>(null) }
    var pendingImports by remember { mutableStateOf<List<PendingImport>>(emptyList()) }

    fun refresh() { refreshTick++ }
    fun runBusy(label: String, block: suspend () -> String) {
        busyLabel = label
        busyJob = activity?.lifecycleScope?.launch {
            try {
                status = block()
                refresh()
            } catch (e: CancellationException) {
                status = "Opération annulée. Tes JSON originaux et ta bibliothèque sont intacts."
            } catch (e: Exception) {
                status = "Impossible : ${e.message ?: "erreur inconnue"}"
            } finally {
                busyLabel = null
                busyJob = null
            }
        }
    }

    val jsonPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            runBusy("Dépôt et analyse de ${uris.size} fichier(s) JSON…") {
                val pending = withContext(Dispatchers.IO) {
                    uris.map { uri ->
                        currentCoroutineContext().ensureActive()
                        val name = queryDisplayName(context, uri) ?: "instagram.json"
                        // 1) Copie originale immuable + registre, avant toute analyse.
                        val stored = context.contentResolver.openInputStream(uri)?.use { input ->
                            jsonStore.storeOriginal(input)
                        } ?: error("Fichier illisible : $name")
                        // 2) Analyse depuis la copie enregistrée.
                        val raw = File(context.filesDir, "json_originals/${stored.storedFileName}")
                            .readText(Charsets.UTF_8)
                        val importJobRef = currentCoroutineContext()[Job]
                        val preview = InstagramJsonParser.parse(raw) {
                            importJobRef?.isActive == false
                        }
                        val existing = db.jsonSources().firstOrNull { it.sha256 == stored.sha256 }
                        val record = JsonSourceRecord(
                            id = existing?.id ?: UUID.randomUUID().toString(),
                            displayName = name,
                            sizeBytes = stored.sizeBytes,
                            sha256 = stored.sha256,
                            importedAt = existing?.importedAt ?: Instant.now().toString(),
                            entryCount = preview.entries.size,
                            duplicateCount = preview.duplicateCount,
                            invalidCount = preview.invalidCount,
                            storedFileName = stored.storedFileName,
                            status = JsonSourceRecord.STATUS_OK
                        )
                        db.registerJsonSource(record)
                        PendingImport(record, preview, stored.alreadyPresent)
                    }
                }
                pendingImports = pending
                val total = pending.sumOf { it.preview.entries.size }
                "JSON déposé(s) et enregistré(s) dans Paramètres. $total vidéo(s) détectée(s), à confirmer."
            }
        }
    }

    val localVideoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            runBusy("Ajout de ${uris.size} vidéo(s) locale(s)…") {
                val added = withContext(Dispatchers.IO) {
                    val dir = File(context.filesDir, "local_videos").apply { mkdirs() }
                    val items = uris.map { uri ->
                        currentCoroutineContext().ensureActive()
                        val name = queryDisplayName(context, uri) ?: "video.mp4"
                        val extension = name.substringAfterLast('.', "mp4")
                            .lowercase(Locale.ROOT).takeIf { it.length in 2..5 } ?: "mp4"
                        val temp = File.createTempFile("video-", ".tmp", dir)
                        val digest = MessageDigest.getInstance("SHA-256")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            temp.outputStream().use { out ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    digest.update(buffer, 0, read)
                                    out.write(buffer, 0, read)
                                }
                            }
                        } ?: error("Vidéo illisible : $name")
                        val hash = digest.digest().joinToString("") { "%02x".format(it) }
                        val target = File(dir, "$hash.$extension")
                        if (target.exists()) temp.delete() else check(temp.renameTo(target))
                        InstagramLibraryItem(
                            shortcode = "local:" + hash.take(32),
                            permalink = "",
                            mediaType = "local",
                            title = name.substringBeforeLast('.'),
                            categories = listOf(InstagramLibraryDb.DEFAULT_CATEGORY),
                            sourceType = LibrarySourceType.LOCAL,
                            localUri = target.absolutePath
                        )
                    }
                    db.upsert(items)
                    items.size
                }
                "$added vidéo(s) locale(s) ajoutée(s) à la bibliothèque."
            }
        }
    }

    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) export(uri) { status = it } }

    if (pendingImports.isNotEmpty()) {
        ImportPreviewDialog(
            pending = pendingImports,
            categories = remember(refreshTick) { db.categories() },
            onCancel = {
                pendingImports = emptyList()
                status = "Import non confirmé. Les JSON restent déposés dans Paramètres, " +
                    "originaux intacts, et pourront être réanalysés plus tard."
            },
            onConfirm = { mappings, defaultCategory, replace ->
                val toImport = pendingImports
                pendingImports = emptyList()
                runBusy("Import dans la bibliothèque…") {
                    val inserted = withContext(Dispatchers.IO) {
                        var totalInserted = 0
                        toImport.forEachIndexed { index, pending ->
                            val items = pending.preview.entries.map { item ->
                                val mapped = item.categories.map { source ->
                                    when {
                                        source == InstagramLibraryDb.DEFAULT_CATEGORY -> defaultCategory
                                        else -> mappings[source] ?: source
                                    }
                                }.distinct()
                                item.copy(categories = mapped.ifEmpty { listOf(defaultCategory) })
                            }
                            totalInserted += db.upsert(items, replace = replace && index == 0)
                            db.linkEntriesToSource(items.map { it.shortcode }, pending.record.id)
                        }
                        totalInserted
                    }
                    "Bibliothèque mise à jour : $inserted nouvelle(s) vidéo(s). " +
                        "Les JSON originaux sont inchangés."
                }
            }
        )
    }

    editing?.let { item ->
        EditItemDialog(
            item = item,
            categories = remember(refreshTick) { db.categories() },
            onDismiss = { editing = null },
            onSave = { updated ->
                runBusy("Enregistrement…") {
                    withContext(Dispatchers.IO) { db.update(updated) }
                    "Modifications enregistrées dans la bibliothèque (JSON originaux intacts)."
                }
                editing = null
            },
            onDelete = {
                runBusy("Retrait de la bibliothèque…") {
                    withContext(Dispatchers.IO) { db.deleteEntry(item.shortcode) }
                    "Vidéo retirée de la bibliothèque. Les JSON originaux sont intacts."
                }
                editing = null
            }
        )
    }

    val toggleFavorite: (InstagramLibraryItem, (InstagramLibraryItem) -> Unit) -> Unit =
        { item, done ->
            activity?.lifecycleScope?.launch {
                withContext(Dispatchers.IO) { db.update(item.copy(favorite = !item.favorite)) }
                done(item.copy(favorite = !item.favorite))
                refresh()
            }
        }
    val markWatched: (InstagramLibraryItem) -> Unit = { item ->
        if (!item.watched) {
            activity?.lifecycleScope?.launch(Dispatchers.IO) {
                db.update(item.copy(watched = true))
            }
        }
    }

    BackHandler(enabled = feedOverlay == null && page != LibraryPage.BIBLIOTHEQUE) {
        pageName = LibraryPage.BIBLIOTHEQUE.name
    }

    Scaffold(
        bottomBar = {
            if (feedOverlay == null) {
                NavigationBar {
                    NavigationBarItem(
                        selected = page == LibraryPage.BIBLIOTHEQUE,
                        onClick = { pageName = LibraryPage.BIBLIOTHEQUE.name },
                        icon = { Icon(Icons.Default.GridView, contentDescription = null) },
                        label = { Text("Bibliothèque") }
                    )
                    NavigationBarItem(
                        selected = page == LibraryPage.ACCUEIL,
                        onClick = { pageName = LibraryPage.ACCUEIL.name },
                        icon = { Icon(Icons.Default.Home, contentDescription = null) },
                        label = { Text("Accueil") }
                    )
                    NavigationBarItem(
                        selected = page == LibraryPage.AJOUTS,
                        onClick = { pageName = LibraryPage.AJOUTS.name },
                        icon = { Icon(Icons.Default.AddCircle, contentDescription = null) },
                        label = { Text("Ajouts") }
                    )
                }
            }
        }
    ) { outerPadding ->
        Box(Modifier.fillMaxSize().padding(outerPadding)) {
            val overlay = feedOverlay
            if (overlay != null) {
                FeedScreen(
                    title = overlay.title,
                    initialItems = overlay.items,
                    startIndex = overlay.startIndex,
                    categories = emptyList(),
                    selectedCategory = HomeFeedFilter.ALL,
                    onCategoryChange = {},
                    showBack = true,
                    showDescription = preferences.showFeedDescription,
                    autoplayLocalVideos = preferences.autoplayLocalVideos,
                    onBack = { feedOverlay = null; refresh() },
                    onEdit = { editing = it },
                    openExternal = openExternal,
                    onMarkWatched = markWatched,
                    onToggleFavorite = toggleFavorite
                )
            } else when (page) {
                LibraryPage.BIBLIOTHEQUE -> LibraryHome(
                    db = db,
                    refreshTick = refreshTick,
                    status = status,
                    busyLabel = busyLabel,
                    preferences = preferences,
                    onCancelBusy = { busyJob?.cancel() },
                    onEdit = { editing = it },
                    onToggleFavorite = { item ->
                        runBusy("Mise à jour…") {
                            withContext(Dispatchers.IO) {
                                db.update(item.copy(favorite = !item.favorite))
                            }
                            if (!item.favorite) "Ajouté aux favoris." else "Retiré des favoris."
                        }
                    },
                    onFeed = { title, items, start ->
                        feedOverlay = FeedOverlay(title, items, start)
                    }
                )
                LibraryPage.ACCUEIL -> {
                    val categories = remember(refreshTick) {
                        db.categoriesWithCounts().map { it.first }
                    }
                    val homeItems = remember(refreshTick, homeCategory, preferences.feedOrder) {
                        val category = HomeFeedFilter.categoryOrNull(homeCategory)
                        if (preferences.feedOrder == FeedOrder.ALEATOIRE) {
                            db.random("", category, false, null, limit = 400)
                        } else {
                            db.search(
                                "", category, false, null,
                                HomeFeedFilter.sortFor(preferences.feedOrder), limit = 400
                            )
                        }
                    }
                    if (homeItems.isEmpty()) {
                        Column(
                            Modifier.fillMaxSize().padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("Accueil", style = MaterialTheme.typography.headlineMedium)
                            CategoryRow(categories, homeCategory) { homeCategory = it }
                            Text(
                                "Aucune vidéo à scroller pour le moment. " +
                                    "Dépose tes JSON dans la page Ajouts, puis reviens ici."
                            )
                            Button(onClick = { pageName = LibraryPage.AJOUTS.name }) {
                                Text("Aller aux Ajouts")
                            }
                        }
                    } else {
                        FeedScreen(
                            title = if (homeCategory == HomeFeedFilter.ALL) {
                                "Accueil"
                            } else {
                                "Accueil • $homeCategory"
                            },
                            initialItems = homeItems,
                            startIndex = 0,
                            categories = categories,
                            selectedCategory = homeCategory,
                            onCategoryChange = { homeCategory = it },
                            showBack = false,
                            showDescription = preferences.showFeedDescription,
                            autoplayLocalVideos = preferences.autoplayLocalVideos,
                            onBack = { pageName = LibraryPage.BIBLIOTHEQUE.name },
                            onEdit = { editing = it },
                            openExternal = openExternal,
                            onMarkWatched = markWatched,
                            onToggleFavorite = toggleFavorite
                        )
                    }
                }
                LibraryPage.AJOUTS -> SettingsScreen(
                    db = db,
                    jsonStore = jsonStore,
                    refreshTick = refreshTick,
                    status = status,
                    busyLabel = busyLabel,
                    preferences = preferences,
                    onPreferencesChange = ::updatePreferences,
                    onImportJson = {
                        jsonPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    onAddLocalVideo = { localVideoPicker.launch(arrayOf("video/*")) },
                    onExport = {
                        exportPicker.launch("LeafInstagramRecovery-bibliotheque.json")
                    },
                    onOpenLibrary = { pageName = LibraryPage.BIBLIOTHEQUE.name },
                    onOpenLegacyTools = {
                        context.startActivity(Intent(context, MainActivity::class.java))
                    },
                    onThemeChange = { choice ->
                        context.getSharedPreferences(
                            "leaf_recovery", android.content.Context.MODE_PRIVATE
                        ).edit().putString("theme_choice", choice).apply()
                        activity?.recreate()
                    },
                    runBusy = ::runBusy
                )
            }
        }
    }
}

private fun queryDisplayName(context: android.content.Context, uri: Uri): String? =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull()

// ---------------------------------------------------------------------- accueil bibliothèque

/**
 * Ouverture directe sur la Bibliothèque Reels : recherche toujours en haut,
 * grille visuelle dense de gauche à droite puis de haut en bas, colonnes
 * adaptatives portrait/paysage selon la rotation de l'écran.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun LibraryHome(
    db: InstagramLibraryDb,
    refreshTick: Int,
    status: String,
    busyLabel: String?,
    preferences: LibraryPreferences,
    onCancelBusy: () -> Unit,
    onEdit: (InstagramLibraryItem) -> Unit,
    onToggleFavorite: (InstagramLibraryItem) -> Unit,
    onFeed: (String, List<InstagramLibraryItem>, Int) -> Unit
) {
    var search by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf(InstagramLibraryDb.ALL_CATEGORIES) }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var watchedFilter by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var sort by rememberSaveable { mutableStateOf(InstagramLibraryDb.SORT_RECENT) }
    var sortMenu by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var bulkMenu by remember { mutableStateOf(false) }
    var displayLimit by rememberSaveable { mutableStateOf(400) }

    LaunchedEffect(search, selectedCategory, favoritesOnly, watchedFilter, sort) {
        displayLimit = 400
    }

    val category = selectedCategory.takeIf { it != InstagramLibraryDb.ALL_CATEGORIES }
    val categoriesWithCounts = remember(refreshTick) { db.categoriesWithCounts() }
    val total = remember(refreshTick) { db.count() }
    val visible = remember(
        refreshTick, search, selectedCategory, favoritesOnly, watchedFilter, sort, displayLimit
    ) {
        db.search(search, category, favoritesOnly, watchedFilter, sort, limit = displayLimit)
    }
    val visibleCount = remember(refreshTick, search, selectedCategory, favoritesOnly, watchedFilter) {
        db.searchCount(search, category, favoritesOnly, watchedFilter)
    }
    val suggestions = remember(refreshTick, search) {
        if (search.isBlank()) emptyList() else db.suggestions(search)
    }
    val gridState = rememberLazyGridState()
    val lastVisibleIndex by remember {
        derivedStateOf { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
    }
    LaunchedEffect(lastVisibleIndex, visible.size, visibleCount) {
        if (visible.isNotEmpty() && visibleCount > visible.size &&
            lastVisibleIndex >= visible.size - 40
        ) {
            displayLimit += 400
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bibliothèque Reels") }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // Barre de recherche avancée toujours en haut, portrait comme paysage.
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                singleLine = true,
                label = { Text("Rechercher : lettre, mot, catégorie, auteur, reel…") },
                leadingIcon = { Icon(Icons.Default.Search, null) }
            )
            if (suggestions.isNotEmpty()) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    suggestions.forEach { suggestion ->
                        SuggestionChip(
                            onClick = { search = suggestion.removePrefix("@").removePrefix("#") },
                            label = { Text(suggestion, maxLines = 1) }
                        )
                    }
                }
            }
            if (busyLabel != null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(busyLabel, Modifier.weight(1f))
                    TextButton(onClick = onCancelBusy) { Text("Annuler") }
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == InstagramLibraryDb.ALL_CATEGORIES,
                    onClick = { selectedCategory = InstagramLibraryDb.ALL_CATEGORIES },
                    label = { Text("Toutes ($total)") }
                )
                categoriesWithCounts.forEach { (name, count) ->
                    FilterChip(
                        selected = selectedCategory == name,
                        onClick = {
                            selectedCategory =
                                if (selectedCategory == name) InstagramLibraryDb.ALL_CATEGORIES else name
                        },
                        label = { Text("$name ($count)") }
                    )
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        if (visible.isNotEmpty()) {
                            onFeed(feedTitle(search, selectedCategory), visible, 0)
                        }
                    },
                    enabled = visible.isNotEmpty()
                ) {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(4.dp))
                    Text("Défiler")
                }
                OutlinedButton(
                    onClick = {
                        val random = db.random(search, category, favoritesOnly, watchedFilter, limit = 100)
                        if (random.isNotEmpty()) onFeed("Aléatoire", random, 0)
                    },
                    enabled = visible.isNotEmpty()
                ) {
                    Icon(Icons.Default.Shuffle, null)
                    Spacer(Modifier.width(4.dp))
                    Text("Aléatoire")
                }
                FilterChip(
                    selected = favoritesOnly,
                    onClick = { favoritesOnly = !favoritesOnly },
                    label = { Text("Favoris") }
                )
                FilterChip(
                    selected = watchedFilter == false,
                    onClick = { watchedFilter = if (watchedFilter == false) null else false },
                    label = { Text("À voir") }
                )
                FilterChip(
                    selected = watchedFilter == true,
                    onClick = { watchedFilter = if (watchedFilter == true) null else true },
                    label = { Text("Déjà vus") }
                )
                Box {
                    TextButton(onClick = { sortMenu = true }) { Text("Trier : $sort") }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        listOf(
                            InstagramLibraryDb.SORT_RECENT, InstagramLibraryDb.SORT_OLDEST,
                            InstagramLibraryDb.SORT_TITLE, InstagramLibraryDb.SORT_AUTHOR,
                            InstagramLibraryDb.SORT_FAVORITES
                        ).forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = { sort = option; sortMenu = false }
                            )
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "$visibleCount vidéo(s)" +
                        if (visibleCount > visible.size) " • ${visible.size} chargées" else "" +
                        " • toucher = regarder, appui long = classer",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (selected.isNotEmpty()) {
                    Text("${selected.size} sélectionnée(s)", style = MaterialTheme.typography.bodySmall)
                    Box {
                        TextButton(onClick = { bulkMenu = true }) { Text("Classer dans…") }
                        DropdownMenu(expanded = bulkMenu, onDismissRequest = { bulkMenu = false }) {
                            categoriesWithCounts.forEach { (name, _) ->
                                DropdownMenuItem(text = { Text(name) }, onClick = {
                                    visible.filter { it.shortcode in selected }.forEach { item ->
                                        db.update(item.copy(categories = (item.categories + name).distinct()))
                                    }
                                    selected = emptySet()
                                    bulkMenu = false
                                })
                            }
                        }
                    }
                    TextButton(onClick = { selected = emptySet() }) { Text("Annuler") }
                }
            }
            if (status.isNotBlank()) {
                Text(
                    status,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 10.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (visible.isEmpty()) {
                Text(
                    if (total == 0)
                        "Ta bibliothèque est vide. Dépose tes fichiers JSON Instagram " +
                            "dans la page Ajouts (par exemple un an complet), puis trie-les en playlists. " +
                            "Titre, auteur et description seront remplis automatiquement " +
                            "depuis le JSON ; seules tes notes sont personnelles. " +
                            "Les fichiers originaux resteront toujours intacts."
                    else "Aucun résultat dans ta bibliothèque pour cette recherche ou ces filtres.",
                    modifier = Modifier.padding(16.dp)
                )
            } else {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val columns = preferences.gridColumns(maxWidth.value.toInt())
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(3.dp)
                    ) {
                        gridItemsIndexed(visible, key = { _, item -> item.shortcode }) { index, item ->
                            VideoTile(
                                item = item,
                                showLabels = preferences.showTileLabels,
                                selected = item.shortcode in selected,
                                onClick = {
                                    onFeed(feedTitle(search, selectedCategory), visible, index)
                                },
                                onLongClick = { onEdit(item) },
                                onToggleSelected = {
                                    selected = if (item.shortcode in selected) {
                                        selected - item.shortcode
                                    } else {
                                        selected + item.shortcode
                                    }
                                },
                                onToggleFavorite = { onToggleFavorite(item) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Tuile visuelle portrait : miniature de la vidéo, ou repli distinct par
 * auteur/playlist si le JSON ne contient aucune miniature. Aucune WebView
 * dans les tuiles : la lecture démarre au toucher, en mode défilement.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoTile(
    item: InstagramLibraryItem,
    showLabels: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleSelected: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val context = LocalContext.current
    Box(
        Modifier
            .aspectRatio(0.72f)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.hsv(LibraryDisplay.fallbackHue(item), 0.45f, 0.55f))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        when {
            item.isLocal && item.localUri.isNotBlank() -> AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(File(item.localUri))
                    .decoderFactory(VideoFrameDecoder.Factory())
                    .videoFrameMillis(1000)
                    .crossfade(true)
                    .build(),
                contentDescription = item.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            item.thumbnail.isNotBlank() -> AsyncImage(
                model = item.thumbnail,
                contentDescription = item.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            else -> Column(
                Modifier.fillMaxSize().padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.height(36.dp).width(36.dp)
                )
                Text(
                    item.displayAuthor,
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                item.categories.firstOrNull()?.let { category ->
                    Text(
                        category,
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        // Voile bas : titre automatique + auteur, lisibles sur chaque tuile.
        if (showLabels) Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                    )
                )
                .padding(horizontal = 6.dp, vertical = 5.dp)
        ) {
            Text(
                item.displayTitle,
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                item.displayAuthor +
                    (item.categories.firstOrNull()?.let { " • $it" } ?: "") +
                    if (item.watched) " • Vu" else "",
                color = Color.White.copy(alpha = 0.9f),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            Modifier.align(Alignment.TopEnd),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggleFavorite, modifier = Modifier.height(34.dp).width(34.dp)) {
                Icon(
                    if (item.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favori",
                    tint = if (item.favorite) Color(0xFFFF5A76) else Color.White
                )
            }
            Checkbox(
                checked = selected,
                onCheckedChange = { onToggleSelected() },
                modifier = Modifier.height(34.dp).width(34.dp)
            )
        }
    }
}

private fun feedTitle(search: String, category: String): String = when {
    search.isNotBlank() -> "Recherche : $search"
    category != InstagramLibraryDb.ALL_CATEGORIES -> category
    else -> "Ma bibliothèque"
}

// ---------------------------------------------------------------------- défilement vertical

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryRow(
    categories: List<String>,
    selectedCategory: String,
    onCategoryChange: (String) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FilterChip(
            selected = selectedCategory == HomeFeedFilter.ALL,
            onClick = { onCategoryChange(HomeFeedFilter.ALL) },
            label = { Text("Tout") }
        )
        categories.forEach { category ->
            FilterChip(
                selected = selectedCategory == category,
                onClick = { onCategoryChange(category) },
                label = { Text(category) }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun FeedScreen(
    title: String,
    initialItems: List<InstagramLibraryItem>,
    startIndex: Int,
    categories: List<String>,
    selectedCategory: String,
    onCategoryChange: (String) -> Unit,
    showBack: Boolean,
    showDescription: Boolean,
    autoplayLocalVideos: Boolean,
    onBack: () -> Unit,
    onEdit: (InstagramLibraryItem) -> Unit,
    openExternal: (InstagramLibraryItem) -> Unit,
    onMarkWatched: (InstagramLibraryItem) -> Unit,
    onToggleFavorite: (InstagramLibraryItem, (InstagramLibraryItem) -> Unit) -> Unit
) {
    var items by remember(initialItems) { mutableStateOf(initialItems) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
    val activeIndex by remember {
        derivedStateOf {
            val first = listState.firstVisibleItemIndex
            val offset = listState.firstVisibleItemScrollOffset
            val viewport = listState.layoutInfo.viewportSize.height
            if (viewport > 0 && offset > viewport / 2) first + 1 else first
        }
    }
    BackHandler(enabled = showBack) { onBack() }
    LaunchedEffect(initialItems) {
        if (items.isNotEmpty()) listState.scrollToItem(startIndex.coerceIn(0, items.lastIndex))
    }
    LaunchedEffect(activeIndex) {
        items.getOrNull(activeIndex)?.let { item ->
            if (!item.watched) {
                onMarkWatched(item)
                items = items.map {
                    if (it.shortcode == item.shortcode) it.copy(watched = true) else it
                }
            }
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "$title — ${(activeIndex + 1).coerceAtMost(items.size)}/${items.size}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    if (showBack) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Default.ArrowBack, "Retour")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (categories.isNotEmpty()) {
                CategoryRow(categories, selectedCategory, onCategoryChange)
            }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val pageHeight = maxHeight
            LazyColumn(
                state = listState,
                flingBehavior = rememberSnapFlingBehavior(listState),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(items, key = { _, item -> item.shortcode }) { index, item ->
                    Column(Modifier.fillMaxWidth().height(pageHeight)) {
                        Box(Modifier.fillMaxWidth().weight(1f)) {
                            if (index == activeIndex) {
                                VideoPlayer(item, autoplayLocalVideos)
                            } else if (item.thumbnail.isNotBlank()) {
                                AsyncImage(
                                    model = item.thumbnail,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(item.displayTitle)
                                }
                            }
                        }
                        Column(
                            Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                item.displayTitle,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                listOf(
                                    if (item.isLocal) "Vidéo locale" else "Instagram",
                                    item.author.takeIf { it.isNotBlank() }?.let { "@$it" },
                                    item.categories.joinToString()
                                ).filterNotNull().filter { it.isNotBlank() }.joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (showDescription && item.displayDescription.isNotBlank()) {
                                Text(
                                    item.displayDescription,
                                    modifier = Modifier.heightIn(max = 110.dp)
                                        .verticalScroll(rememberScrollState()),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(onClick = {
                                    onToggleFavorite(item) { updated ->
                                        items = items.map {
                                            if (it.shortcode == updated.shortcode) updated else it
                                        }
                                    }
                                }) {
                                    Icon(
                                        if (item.favorite) Icons.Default.Favorite
                                        else Icons.Default.FavoriteBorder,
                                        contentDescription = "Favori",
                                        tint = if (item.favorite) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = { onEdit(item) }) { Text("Classer / décrire") }
                                if (!item.isLocal) {
                                    TextButton(onClick = { openExternal(item) }) {
                                        Text("Ouvrir dans Instagram")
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
}

@Composable
private fun VideoPlayer(item: InstagramLibraryItem) {
    if (item.isLocal) LocalVideoPlayer(item, autoplayLocalVideos) else InstagramEmbedPlayer(item)
}

@Composable
private fun LocalVideoPlayer(item: InstagramLibraryItem, autoplay: Boolean) {
    var error by remember(item.shortcode) { mutableStateOf(false) }
    var videoView by remember(item.shortcode) { mutableStateOf<VideoView?>(null) }
    DisposableEffect(item.shortcode) {
        onDispose { videoView?.stopPlayback() }
    }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            VideoView(context).apply {
                videoView = this
                setOnErrorListener { _, _, _ -> error = true; true }
                setOnCompletionListener { seekTo(0); if (autoplay) start() }
                setOnClickListener { if (isPlaying) pause() else start() }
                val path = item.localUri
                if (path.startsWith("content://") || path.startsWith("file://")) {
                    setVideoURI(Uri.parse(path))
                } else {
                    setVideoPath(path)
                }
                if (autoplay) start()
            }
        }
    )
    if (error) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Cette vidéo locale n'a pas pu être lue (fichier déplacé ou format non pris en charge).")
        }
    }
}

@Composable
private fun InstagramEmbedPlayer(item: InstagramLibraryItem) {
    var loading by remember(item.shortcode) { mutableStateOf(true) }
    var blocked by remember(item.shortcode) { mutableStateOf(false) }
    var loadError by remember(item.shortcode) { mutableStateOf(false) }
    var customView by remember(item.shortcode) { mutableStateOf<View?>(null) }
    var webViewRef by remember(item.shortcode) { mutableStateOf<WebView?>(null) }
    DisposableEffect(item.shortcode) {
        onDispose {
            webViewRef?.stopLoading()
            webViewRef?.webChromeClient = null
            webViewRef?.webViewClient = WebViewClient()
            webViewRef?.destroy()
            webViewRef = null
        }
    }
    var hideCustomView by remember(item.shortcode) { mutableStateOf<(() -> Unit)?>(null) }
    BackHandler(enabled = customView != null) { hideCustomView?.invoke() }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                val activity = context as? ComponentActivity
                WebView(context).apply {
                    webViewRef = this
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = true
                    settings.loadsImagesAutomatically = true
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = object : WebChromeClient() {
                        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                            customView = view
                            hideCustomView = {
                                (view.parent as? FrameLayout)?.removeView(view)
                                customView = null
                                callback.onCustomViewHidden()
                            }
                            activity?.window?.decorView?.let { decor ->
                                (decor as? FrameLayout)?.addView(
                                    view,
                                    FrameLayout.LayoutParams(
                                        FrameLayout.LayoutParams.MATCH_PARENT,
                                        FrameLayout.LayoutParams.MATCH_PARENT
                                    )
                                )
                            }
                        }

                        override fun onHideCustomView() {
                            hideCustomView?.invoke()
                            hideCustomView = null
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String?) {
                            loading = false
                        }

                        override fun onReceivedError(
                            view: WebView,
                            request: WebResourceRequest,
                            error: WebResourceError
                        ) {
                            if (request.isForMainFrame) {
                                loading = false
                                loadError = true
                            }
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: WebResourceRequest
                        ): Boolean {
                            val host = request.url.host.orEmpty().lowercase(Locale.ROOT)
                            val allowed = host == "instagram.com" ||
                                host.endsWith(".instagram.com") ||
                                host == "facebook.com" || host.endsWith(".facebook.com")
                            if (!allowed) blocked = true
                            return !allowed
                        }
                    }
                    val embedType = when (item.mediaType) {
                        "tv" -> "tv"
                        "p" -> "p"
                        else -> "reel"
                    }
                    // Lecteur officiel Instagram uniquement : aucun téléchargement,
                    // aucun réhébergement, aucune automatisation de compte.
                    loadUrl("https://www.instagram.com/$embedType/${item.shortcode}/embed/")
                }
            }
        )
        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
        if (loadError || blocked) {
            Text(
                if (loadError)
                    "La vidéo n'a pas pu se charger (connexion, publication privée ou supprimée). " +
                        "Tu peux réessayer ou l'ouvrir dans Instagram."
                else "Une redirection a été bloquée pour rester dans ton APK.",
                Modifier.align(Alignment.BottomCenter).padding(12.dp),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

// ---------------------------------------------------------------------- paramètres / JSON déposés

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(
    db: InstagramLibraryDb,
    jsonStore: JsonSourceStore,
    refreshTick: Int,
    status: String,
    busyLabel: String?,
    preferences: LibraryPreferences,
    onPreferencesChange: (LibraryPreferences) -> Unit,
    onImportJson: () -> Unit,
    onAddLocalVideo: () -> Unit,
    onExport: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenLegacyTools: () -> Unit,
    onThemeChange: (String) -> Unit,
    runBusy: (String, suspend () -> String) -> Unit
) {
    val sources = remember(refreshTick) { db.jsonSources() }
    val categoriesWithCounts = remember(refreshTick) { db.categoriesWithCounts() }
    var confirmDeleteCopy by remember { mutableStateOf<JsonSourceRecord?>(null) }
    var confirmRemoveEntries by remember { mutableStateOf<JsonSourceRecord?>(null) }
    var newCategory by remember { mutableStateOf("") }
    var confirmDeleteCategory by remember { mutableStateOf<String?>(null) }

    confirmDeleteCopy?.let { record ->
        AlertDialog(
            onDismissRequest = { confirmDeleteCopy = null },
            title = { Text("Supprimer la copie enregistrée ?") },
            text = {
                Text(
                    "La copie de « ${record.displayName} » conservée dans l'APK sera effacée " +
                        "et le fichier disparaîtra de cette liste.\n\n" +
                        "Ton fichier JSON externe d'origine ne sera pas touché. " +
                        "Les vidéos déjà importées dans la bibliothèque resteront."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteCopy = null
                    runBusy("Suppression de la copie enregistrée…") {
                        withContext(Dispatchers.IO) {
                            jsonStore.deleteStoredCopy(record)
                            db.unregisterJsonSource(record.id)
                        }
                        "Copie enregistrée supprimée de l'APK. Ton fichier externe est intact."
                    }
                }) { Text("Supprimer la copie") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteCopy = null }) { Text("Annuler") }
            }
        )
    }

    confirmRemoveEntries?.let { record ->
        AlertDialog(
            onDismissRequest = { confirmRemoveEntries = null },
            title = { Text("Retirer ses vidéos de la bibliothèque ?") },
            text = {
                Text(
                    "Les vidéos qui ne viennent que de « ${record.displayName} » seront retirées " +
                        "de la bibliothèque et de tes playlists.\n\n" +
                        "La copie originale du JSON reste enregistrée et intacte : " +
                        "tu pourras la réanalyser quand tu voudras."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemoveEntries = null
                    runBusy("Retrait des vidéos…") {
                        val removed = withContext(Dispatchers.IO) {
                            db.removeEntriesFromSource(record.id)
                        }
                        "$removed vidéo(s) retirée(s). Le JSON original est intact."
                    }
                }) { Text("Retirer les vidéos") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveEntries = null }) { Text("Annuler") }
            }
        )
    }

    confirmDeleteCategory?.let { name ->
        AlertDialog(
            onDismissRequest = { confirmDeleteCategory = null },
            title = { Text("Supprimer la playlist « $name » ?") },
            text = {
                Text(
                    "Ses vidéos seront reclassées dans « À classer » si elles n'ont pas " +
                        "d'autre playlist. Aucun fichier JSON ne sera modifié."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteCategory = null
                    runBusy("Suppression de la playlist…") {
                        withContext(Dispatchers.IO) { db.deleteCategory(name) }
                        "Playlist « $name » supprimée. JSON originaux intacts."
                    }
                }) { Text("Supprimer") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteCategory = null }) { Text("Annuler") }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Paramètres") },
                navigationIcon = {
                    if (showBack) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Default.ArrowBack, "Retour")
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            item {
                Spacer(Modifier.height(4.dp))
                Text("Ajouter et gérer", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Dépose ici tes JSON Instagram, par exemple un an complet. " +
                        "Une copie exacte est conservée dans l'APK et ne change jamais : " +
                        "modifier, renommer ou supprimer une playlist ne touche pas aux originaux. " +
                        "Ton fichier externe d'origine n'est jamais modifié non plus.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onImportJson, enabled = busyLabel == null) {
                        Text("Déposer des JSON")
                    }
                    OutlinedButton(onClick = onExport) { Text("Exporter la bibliothèque") }
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onAddLocalVideo, enabled = busyLabel == null) {
                        Text("Ajouter des vidéos locales")
                    }
                    OutlinedButton(onClick = onOpenLibrary) {
                        Text("Trier / classer en masse")
                    }
                }
                if (busyLabel != null) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(busyLabel)
                }
            }
            if (sources.isEmpty()) item {
                Text("Aucun JSON déposé pour le moment.")
            }
            items(sources, key = { it.id }) { record ->
                Card {
                    Column(
                        Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(record.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${formatBytes(record.sizeBytes)} • déposé le ${record.importedAt.take(10)} • " +
                                "${record.entryCount} vidéo(s) détectée(s)" +
                                if (record.duplicateCount > 0) " • ${record.duplicateCount} doublon(s)" else "" +
                                if (record.invalidCount > 0) " • ${record.invalidCount} invalide(s)" else "",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Empreinte SHA-256 : ${record.sha256.take(16)}… • " +
                                when (record.status) {
                                    JsonSourceRecord.STATUS_OK -> "original intact"
                                    JsonSourceRecord.STATUS_MISSING -> "copie introuvable"
                                    else -> "copie modifiée ou corrompue"
                                },
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            TextButton(onClick = {
                                runBusy("Vérification de l'original…") {
                                    val result = withContext(Dispatchers.IO) {
                                        val verified = jsonStore.verifyIntegrity(record)
                                        db.updateJsonSourceStatus(record.id, verified)
                                        verified
                                    }
                                    when (result) {
                                        JsonSourceRecord.STATUS_OK ->
                                            "« ${record.displayName} » est toujours identique à l'original déposé."
                                        JsonSourceRecord.STATUS_MISSING ->
                                            "La copie enregistrée de « ${record.displayName} » est introuvable."
                                        else ->
                                            "Attention : la copie de « ${record.displayName} » ne correspond plus à son empreinte."
                                    }
                                }
                            }) { Text("Vérifier l'original") }
                            TextButton(onClick = {
                                runBusy("Réanalyse du JSON original…") {
                                    val inserted = withContext(Dispatchers.IO) {
                                        val raw = jsonStore.readOriginal(record)
                                        val preview = InstagramJsonParser.parse(raw)
                                        val added = db.upsert(preview.entries)
                                        db.linkEntriesToSource(
                                            preview.entries.map { it.shortcode }, record.id
                                        )
                                        added
                                    }
                                    "Réanalyse terminée : $inserted nouvelle(s) vidéo(s), " +
                                        "classement existant conservé."
                                }
                            }) { Text("Réanalyser / réimporter") }
                            TextButton(onClick = { confirmRemoveEntries = record }) {
                                Text("Retirer ses vidéos")
                            }
                            TextButton(onClick = { confirmDeleteCopy = record }) {
                                Text("Supprimer la copie")
                            }
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                Text("Mes playlists / catégories", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Renommer ou supprimer une playlist ne modifie jamais tes JSON originaux.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            item {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newCategory,
                        onValueChange = { newCategory = it },
                        label = { Text("Nouvelle playlist") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val name = newCategory.trim()
                            if (name.isNotBlank()) {
                                newCategory = ""
                                runBusy("Création de la playlist…") {
                                    withContext(Dispatchers.IO) { db.createCategory(name) }
                                    "Playlist « $name » créée."
                                }
                            }
                        },
                        enabled = newCategory.isNotBlank()
                    ) { Text("Créer") }
                }
            }
            items(categoriesWithCounts, key = { it.first }) { (name, count) ->
                var renamed by remember(name) { mutableStateOf(name) }
                Card {
                    Row(
                        Modifier.fillMaxWidth().padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = renamed,
                            onValueChange = { renamed = it },
                            singleLine = true,
                            label = { Text("$count vidéo(s)") },
                            modifier = Modifier.weight(1f),
                            enabled = name != InstagramLibraryDb.DEFAULT_CATEGORY
                        )
                        if (name != InstagramLibraryDb.DEFAULT_CATEGORY) {
                            TextButton(
                                onClick = {
                                    val target = renamed.trim()
                                    if (target.isNotBlank() && target != name) {
                                        runBusy("Renommage de la playlist…") {
                                            withContext(Dispatchers.IO) {
                                                db.renameCategory(name, target)
                                            }
                                            "Playlist renommée en « $target ». JSON originaux intacts."
                                        }
                                    }
                                },
                                enabled = renamed.isNotBlank() && renamed.trim() != name
                            ) { Text("Renommer") }
                            TextButton(onClick = { confirmDeleteCategory = name }) {
                                Text("Supprimer")
                            }
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                Text("Interface", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Tous ces réglages sont enregistrés et appliqués tout de suite.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(6.dp))
                Text("Thème", style = MaterialTheme.typography.titleMedium)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Violet", "Océan", "Forêt", "Sombre", "Rose").forEach { choice ->
                        OutlinedButton(onClick = { onThemeChange(choice) }) { Text(choice) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Page à l'ouverture de l'APK", style = MaterialTheme.typography.titleMedium)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LibraryPage.entries.forEach { page ->
                        FilterChip(
                            selected = preferences.defaultPage == page,
                            onClick = {
                                onPreferencesChange(preferences.copy(defaultPage = page))
                            },
                            label = { Text(page.label) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Taille des tuiles de la grille", style = MaterialTheme.typography.titleMedium)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GridDensity.entries.forEach { density ->
                        FilterChip(
                            selected = preferences.gridDensity == density,
                            onClick = {
                                onPreferencesChange(preferences.copy(gridDensity = density))
                            },
                            label = { Text(density.label) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Ordre du flux Accueil", style = MaterialTheme.typography.titleMedium)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FeedOrder.entries.forEach { order ->
                        FilterChip(
                            selected = preferences.feedOrder == order,
                            onClick = {
                                onPreferencesChange(preferences.copy(feedOrder = order))
                            },
                            label = { Text(order.label) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Rotation de l'écran", style = MaterialTheme.typography.titleMedium)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RotationMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.rotationMode == mode,
                            onClick = {
                                onPreferencesChange(preferences.copy(rotationMode = mode))
                            },
                            label = { Text(mode.label) }
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Titre et auteur sur les tuiles",
                        Modifier.weight(1f)
                    )
                    Switch(
                        checked = preferences.showTileLabels,
                        onCheckedChange = {
                            onPreferencesChange(preferences.copy(showTileLabels = it))
                        }
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Description sous les vidéos en défilement",
                        Modifier.weight(1f)
                    )
                    Switch(
                        checked = preferences.showFeedDescription,
                        onCheckedChange = {
                            onPreferencesChange(preferences.copy(showFeedDescription = it))
                        }
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Lecture automatique des vidéos locales",
                        Modifier.weight(1f)
                    )
                    Switch(
                        checked = preferences.autoplayLocalVideos,
                        onCheckedChange = {
                            onPreferencesChange(preferences.copy(autoplayLocalVideos = it))
                        }
                    )
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
                Text("Outils", style = MaterialTheme.typography.titleLarge)
                Text(
                    "L'APK s'ouvre sur la page choisie dans Interface " +
                        "(Bibliothèque Reels par défaut). " +
                        "Ses outils (import ZIP d'export Instagram, galerie de fichiers, " +
                        "sauvegarde complète) restent accessibles ici, sans perte de données.",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedButton(onClick = onOpenLegacyTools) {
                    Text("Ouvrir les anciens outils (ZIP, fichiers)")
                }
            }
            item {
                if (status.isNotBlank()) {
                    Text(status, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.FRANCE, "%.1f Mo", bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> String.format(Locale.FRANCE, "%.1f Ko", bytes / 1024.0)
    else -> "$bytes octets"
}

// ---------------------------------------------------------------------- dialogues

@Composable
private fun ImportPreviewDialog(
    pending: List<PendingImport>,
    categories: List<String>,
    onCancel: () -> Unit,
    onConfirm: (Map<String, String>, String, Boolean) -> Unit
) {
    val detected = remember(pending) {
        pending.flatMap { it.preview.detectedCategories }
            .distinct().filter { it != InstagramLibraryDb.DEFAULT_CATEGORY }
    }
    var mappings by remember(pending) {
        mutableStateOf(detected.associateWith { source ->
            categories.firstOrNull { it.equals(source, ignoreCase = true) } ?: source
        })
    }
    var mappingMenu by remember { mutableStateOf<String?>(null) }
    var defaultCategory by remember { mutableStateOf(InstagramLibraryDb.DEFAULT_CATEGORY) }
    var replace by remember { mutableStateOf(false) }
    val totalEntries = pending.sumOf { it.preview.entries.size }
    val totalDuplicates = pending.sumOf { it.preview.duplicateCount }
    val totalInvalid = pending.sumOf { it.preview.invalidCount }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Aperçu de l'import") },
        text = {
            Column(
                Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pending.forEach { item ->
                    Text(
                        "• ${item.record.displayName} : ${item.preview.entries.size} vidéo(s)" +
                            if (item.alreadyDeposited) " (déjà déposé, original réutilisé)" else "",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Text(
                    "$totalEntries vidéo(s) au total • $totalDuplicates doublon(s) dans les fichiers • " +
                        "$totalInvalid entrée(s) invalide(s) ignorée(s)."
                )
                Text(
                    "Les JSON originaux sont déjà enregistrés intacts dans Paramètres. " +
                        "L'import ne remplit que la bibliothèque et tes playlists."
                )
                if (detected.isNotEmpty()) {
                    Text("Correspondance des catégories du JSON", style = MaterialTheme.typography.titleSmall)
                    detected.forEach { source ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("$source →", Modifier.weight(1f))
                            Box {
                                TextButton(onClick = { mappingMenu = source }) {
                                    Text(mappings[source] ?: source)
                                }
                                DropdownMenu(
                                    expanded = mappingMenu == source,
                                    onDismissRequest = { mappingMenu = null }
                                ) {
                                    categories.forEach { target ->
                                        DropdownMenuItem(text = { Text(target) }, onClick = {
                                            mappings = mappings + (source to target)
                                            mappingMenu = null
                                        })
                                    }
                                    DropdownMenuItem(text = { Text("Créer « $source »") }, onClick = {
                                        mappings = mappings + (source to source)
                                        mappingMenu = null
                                    })
                                }
                            }
                        }
                    }
                }
                Text("Playlist par défaut (vidéos sans catégorie)", style = MaterialTheme.typography.titleSmall)
                categories.forEach { cat ->
                    Row(
                        Modifier.fillMaxWidth().clickable { defaultCategory = cat },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(defaultCategory == cat, { defaultCategory = cat })
                        Text(cat)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(replace, { replace = it })
                    Text("Remplacer les vidéos de la bibliothèque (playlists et JSON conservés)")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(mappings, defaultCategory, replace) }) {
                Text("Importer")
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Plus tard") } }
    )
}

@Composable
private fun EditItemDialog(
    item: InstagramLibraryItem,
    categories: List<String>,
    onDismiss: () -> Unit,
    onSave: (InstagramLibraryItem) -> Unit,
    onDelete: () -> Unit
) {
    var title by remember(item.shortcode) { mutableStateOf(item.displayTitle) }
    var description by remember(item.shortcode) { mutableStateOf(item.displayDescription) }
    var author by remember(item.shortcode) { mutableStateOf(item.author) }
    var notes by remember(item.shortcode) { mutableStateOf(item.notes) }
    var tags by remember(item.shortcode) { mutableStateOf(item.tags.joinToString(", ")) }
    var cats by remember(item.shortcode) { mutableStateOf(item.categories.toSet()) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Retirer de la bibliothèque ?") },
            text = {
                Text(
                    "Cette vidéo quittera la bibliothèque et tes playlists. " +
                        "Tes fichiers JSON originaux resteront intacts et tu pourras la réimporter."
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Retirer") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Annuler") }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Classer et décrire") },
        text = {
            Column(
                Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    item.displayAuthor,
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(title, { title = it }, label = { Text("Titre (automatique)") },
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    description, { description = it },
                    label = { Text("Description automatique (ce qu'on apprend)") },
                    modifier = Modifier.fillMaxWidth(), minLines = 3
                )
                OutlinedTextField(author, { author = it }, label = { Text("Auteur (automatique)") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true)
                Text("Playlists / catégories", style = MaterialTheme.typography.titleSmall)
                categories.forEach { cat ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            cats = if (cat in cats) cats - cat else cats + cat
                        },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(cat in cats, { checked ->
                            cats = if (checked) cats + cat else cats - cat
                        })
                        Text(cat)
                    }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Note personnelle (à toi seul)") },
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    tags, { tags = it },
                    label = { Text("Tags séparés par des virgules") },
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = { confirmDelete = true }) {
                    Text("Retirer de la bibliothèque")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    item.copy(
                        title = title.trim(),
                        description = description.trim(),
                        author = author.trim().removePrefix("@"),
                        notes = notes,
                        tags = tags.split(",").map(String::trim).filter(String::isNotBlank),
                        categories = cats.toList()
                            .ifEmpty { listOf(InstagramLibraryDb.DEFAULT_CATEGORY) }
                    )
                )
            }) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}
