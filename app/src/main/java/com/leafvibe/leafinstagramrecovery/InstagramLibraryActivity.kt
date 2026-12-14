package com.leafvibe.leafinstagramrecovery

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

class InstagramLibraryActivity : ComponentActivity() {
    private lateinit var db: InstagramLibraryDb
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db=InstagramLibraryDb(this)
        val themeChoice=getSharedPreferences("leaf_recovery",MODE_PRIVATE).getString("theme_choice","Violet") ?: "Violet"
        val libraryColors=when(themeChoice) {
            "Océan" -> lightColorScheme(primary=androidx.compose.ui.graphics.Color(0xFF006A75),secondary=androidx.compose.ui.graphics.Color(0xFF4B6268),background=androidx.compose.ui.graphics.Color(0xFFF2FAFB),surface=androidx.compose.ui.graphics.Color(0xFFF2FAFB))
            "Forêt" -> lightColorScheme(primary=androidx.compose.ui.graphics.Color(0xFF386A45),secondary=androidx.compose.ui.graphics.Color(0xFF52634F),background=androidx.compose.ui.graphics.Color(0xFFF4F8F1),surface=androidx.compose.ui.graphics.Color(0xFFF4F8F1))
            "Sombre" -> darkColorScheme(primary=androidx.compose.ui.graphics.Color(0xFFD0BCFF))
            "Rose" -> lightColorScheme(primary=androidx.compose.ui.graphics.Color(0xFF985477),secondary=androidx.compose.ui.graphics.Color(0xFF765568),background=androidx.compose.ui.graphics.Color(0xFFFFF7FA),surface=androidx.compose.ui.graphics.Color(0xFFFFF7FA))
            else -> lightColorScheme(primary=androidx.compose.ui.graphics.Color(0xFF6750A4),secondary=androidx.compose.ui.graphics.Color(0xFF625B71),background=androidx.compose.ui.graphics.Color(0xFFFFF7FF),surface=androidx.compose.ui.graphics.Color(0xFFFFF7FF))
        }
        setContent {
            MaterialTheme(colorScheme=libraryColors) {
                var playing by remember { mutableStateOf<InstagramLibraryItem?>(null) }
                if (playing != null) {
                    val current = playing!!
                    InstagramPlayerScreen(current, onClose={ playing=null }, onOpenExternal={
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(current.permalink)))
                    })
                } else {
                    InstagramLibraryScreen(db, { playing=it }, ::exportLibrary)
                }
            }
        }
    }
    private fun exportLibrary(uri: Uri, done: (String)->Unit) {
        lifecycleScope.launch {
            runCatching {
                val json=withContext(Dispatchers.IO) { db.exportJson() }
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(json) }
                        ?: error("Impossible de créer le fichier.")
                }
                done("Bibliothèque exportée.")
            }.onFailure { done("Export impossible : ${it.message}") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InstagramLibraryScreen(db: InstagramLibraryDb, play: (InstagramLibraryItem)->Unit, export: (Uri,(String)->Unit)->Unit) {
    val context= LocalContext.current
    var entries by remember { mutableStateOf(db.all()) }
    var categories by remember { mutableStateOf(db.categories()) }
    var search by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("Toutes") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var watchedFilter by remember { mutableStateOf("Tous") }
    var sort by remember { mutableStateOf("Récents") }
    var sortMenu by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<InstagramImportPreview?>(null) }
    var importReplace by remember { mutableStateOf(false) }
    var defaultCategory by remember { mutableStateOf("À classer") }
    var categoryMappings by remember { mutableStateOf<Map<String,String>>(emptyMap()) }
    var mappingMenu by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var importJob by remember { mutableStateOf<Job?>(null) }
    var editing by remember { mutableStateOf<InstagramLibraryItem?>(null) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var bulkMenu by remember { mutableStateOf(false) }
    var categoryName by remember { mutableStateOf("") }
    var manageCategories by remember { mutableStateOf(false) }
    val importPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) {
            busy=true
            importJob=(context as? ComponentActivity)?.lifecycleScope?.launch {
                try {
                    val raw=withContext(Dispatchers.IO) {
                        val taskContext=currentCoroutineContext()
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val out=ByteArrayOutputStream(); val buffer=ByteArray(64*1024); var total=0
                            while(true) { taskContext.ensureActive(); val n=input.read(buffer); if(n<0) break; total+=n; require(total<=64*1024*1024) { "Fichier supérieur à 64 Mo." }; out.write(buffer,0,n) }
                            out.toString(Charsets.UTF_8.name())
                        } ?: error("Fichier illisible.")
                    }
                    val parsed=withContext(Dispatchers.Default) { InstagramJsonParser.parse(raw,defaultCategory) { !isActive } }
                    val already=entries.map { it.shortcode.lowercase() }.toSet()
                    categoryMappings=parsed.detectedCategories.associateWith { source -> categories.firstOrNull { it.equals(source,true) } ?: source }
                    preview=parsed.copy(duplicateCount=parsed.duplicateCount + parsed.entries.count { it.shortcode.lowercase() in already })
                } catch(e:CancellationException) { status="Import annulé." }
                  catch(e:Exception) { status="Import impossible : ${e.message ?: "JSON invalide"}" }
                finally { busy=false; importJob=null }
            }
        }
    }
    val exportPicker=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if(uri!=null) export(uri) { status=it }
    }
    fun refresh() { entries=db.all(); categories=db.categories() }
    val normalizedQuery=InstagramJsonParser.normalizeForSearch(search)
    val visible=entries.filter { item ->
        (selectedCategory=="Toutes" || selectedCategory in item.categories) &&
        (!favoritesOnly || item.favorite) &&
        (watchedFilter=="Tous" || (watchedFilter=="Vus" && item.watched) || (watchedFilter=="À voir" && !item.watched)) &&
        (normalizedQuery.isBlank() || InstagramJsonParser.normalizeForSearch(listOf(item.title,item.caption,item.author,item.notes,item.categories.joinToString(" "),item.tags.joinToString(" ")).joinToString(" ")).contains(normalizedQuery))
    }.let { list -> when(sort) {
        "Anciens" -> list.reversed()
        "Titre" -> list.sortedBy { it.title.lowercase() }
        "Auteur" -> list.sortedBy { it.author.lowercase() }
        "Favoris" -> list.sortedByDescending { it.favorite }
        else -> list
    } }

    if(preview!=null) AlertDialog(
        onDismissRequest={preview=null},
        title={Text("Aperçu de l’import")},
        text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("${preview!!.entries.size} publication(s) détectée(s)")
                Text("${preview!!.duplicateCount} doublon(s) dans le fichier • ${preview!!.invalidCount} lien(s) Instagram invalide(s)")
                Text("Correspondance des catégories du JSON")
                preview!!.detectedCategories.forEach { source ->
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        Text("$source →",Modifier.weight(1f))
                        Box {
                            TextButton(onClick={mappingMenu=source}) { Text(categoryMappings[source] ?: source) }
                            DropdownMenu(expanded=mappingMenu==source,onDismissRequest={mappingMenu=null}) {
                                categories.forEach { target -> DropdownMenuItem(text={Text(target)},onClick={categoryMappings=categoryMappings+(source to target);mappingMenu=null}) }
                                DropdownMenuItem(text={Text("Créer « $source »")},onClick={categoryMappings=categoryMappings+(source to source);mappingMenu=null})
                            }
                        }
                    }
                }
                Row { Checkbox(importReplace,{importReplace=it}); Text("Remplacer la bibliothèque existante") }
                Text("Catégorie par défaut")
                categories.forEach { cat -> Row(Modifier.clickable { defaultCategory=cat }) { RadioButton(defaultCategory==cat,{defaultCategory=cat}); Text(cat) } }
            }
        },
        confirmButton={ TextButton(onClick={
            val data=preview!!.entries.map { item ->
                val cats=item.categories.map { source -> categoryMappings[source] ?: source }
                    .ifEmpty { listOf(defaultCategory) }
                item.copy(categories=cats)
            }
            db.upsert(data,importReplace); refresh(); status="${data.size} entrée(s) analysée(s), bibliothèque mise à jour."; preview=null
        }) { Text("Importer") } },
        dismissButton={TextButton(onClick={preview=null}) { Text("Annuler") }}
    )

    if(editing!=null) {
        var note by remember(editing!!.shortcode) { mutableStateOf(editing!!.notes) }
        var tags by remember(editing!!.shortcode) { mutableStateOf(editing!!.tags.joinToString(", ")) }
        var cats by remember(editing!!.shortcode) { mutableStateOf(editing!!.categories.toSet()) }
        AlertDialog(onDismissRequest={editing=null},title={Text("Classer la publication")},
            text={Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Text(editing!!.title.ifBlank { "Publication Instagram" })
                categories.forEach { cat -> Row(Modifier.clickable { cats=if(cat in cats) cats-cat else cats+cat }) {
                    Checkbox(cat in cats,{cats=if(it) cats+cat else cats-cat}); Text(cat)
                } }
                OutlinedTextField(note,{note=it},label={Text("Note personnelle")})
                OutlinedTextField(tags,{tags=it},label={Text("Tags séparés par des virgules")})
            }},
            confirmButton={TextButton(onClick={
                db.update(editing!!.copy(notes=note,tags=tags.split(",").map(String::trim).filter(String::isNotBlank),categories=cats.toList().ifEmpty { listOf("À classer") }))
                refresh(); editing=null
            }) { Text("Enregistrer") }},
            dismissButton={TextButton(onClick={editing=null}) { Text("Annuler") }}
        )
    }

    if(manageCategories) AlertDialog(onDismissRequest={manageCategories=false},title={Text("Catégories")},
        text={Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(categoryName,{categoryName=it},label={Text("Nouvelle catégorie")})
            Button(onClick={if(categoryName.isNotBlank()) { db.createCategory(categoryName); categoryName=""; refresh() }}) { Text("Créer") }
            categories.filter { it!="À classer" }.forEach { cat ->
                var renamed by remember(cat) { mutableStateOf(cat) }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(renamed,{renamed=it},Modifier.weight(1f),singleLine=true)
                    TextButton(onClick={ if(renamed.isNotBlank() && renamed!=cat) { db.renameCategory(cat,renamed.trim()); refresh() } }) { Text("Renommer") }
                    TextButton(onClick={db.deleteCategory(cat);refresh()}) { Text("Supprimer") }
                }
            }
        }},
        confirmButton={TextButton(onClick={manageCategories=false}) { Text("Fermer") }}
    )

    Scaffold(topBar={TopAppBar(title={Text("Bibliothèque Instagram")},navigationIcon={
        IconButton(onClick={ (context as? ComponentActivity)?.finish() }) { Icon(Icons.Default.ArrowBack,null) }
    },actions={
        TextButton(onClick={importPicker.launch(arrayOf("application/json","text/plain","*/*"))},enabled=!busy) { Text("Importer JSON") }
    })}) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(12.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
            if(busy) item {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Analyse du fichier en arrière-plan…")
                OutlinedButton(onClick={importJob?.cancel()},modifier=Modifier.fillMaxWidth()) { Text("Annuler l'import") }
            }
            item { OutlinedTextField(search,{search=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("Rechercher titre, légende, auteur, tags…")},leadingIcon={Icon(Icons.Default.Search,null)}) }
            item { Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                FilterChip(selected=favoritesOnly,onClick={favoritesOnly=!favoritesOnly},label={Text("Favoris")})
                FilterChip(selected=watchedFilter=="Vus",onClick={watchedFilter=if(watchedFilter=="Vus") "Tous" else "Vus"},label={Text("Déjà vus")})
                FilterChip(selected=watchedFilter=="À voir",onClick={watchedFilter=if(watchedFilter=="À voir") "Tous" else "À voir"},label={Text("À voir")})
            } }
            item { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                FilterChip(selected=selectedCategory=="Toutes",onClick={selectedCategory="Toutes"},label={Text("Toutes (${entries.size})")})
                categories.forEach { cat -> FilterChip(selected=selectedCategory==cat,onClick={selectedCategory=if(selectedCategory==cat) "Toutes" else cat},label={Text("$cat (${entries.count { cat in it.categories }})")}) }
            } }
            item { Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text("${visible.size} publication(s)")
                Row {
                    Box {
                        TextButton(onClick={sortMenu=true}) { Text("Trier : $sort") }
                        DropdownMenu(expanded=sortMenu,onDismissRequest={sortMenu=false}) {
                            listOf("Récents","Anciens","Titre","Auteur","Favoris").forEach { option ->
                                DropdownMenuItem(text={Text(option)},onClick={sort=option;sortMenu=false})
                            }
                        }
                    }
                    TextButton(onClick={manageCategories=true}) { Text("Catégories") }
                    TextButton(onClick={exportPicker.launch("LeafInstagramRecovery-bibliotheque.json")},enabled=entries.isNotEmpty()) { Text("Exporter JSON") }
                }
            } }
            if(selected.isNotEmpty()) item {
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("${selected.size} sélectionnée(s)")
                    Box { TextButton(onClick={bulkMenu=true}) { Text("Classer") }
                        DropdownMenu(expanded=bulkMenu,onDismissRequest={bulkMenu=false}) {
                            categories.forEach { cat -> DropdownMenuItem(text={Text(cat)},onClick={
                                entries.filter { it.shortcode in selected }.forEach { item -> db.update(item.copy(categories=(item.categories+cat).distinct())) }
                                selected=emptySet();bulkMenu=false;refresh()
                            }) }
                        }
                    }
                    TextButton(onClick={selected=emptySet()}) { Text("Annuler") }
                }
            }
            if(visible.isEmpty()) item { Text(if(entries.isEmpty()) "Ta bibliothèque est vide. Importe un JSON Instagram ou ajoute des publications depuis tes fichiers de sauvegarde." else "Aucun résultat pour cette recherche ou ces filtres.") }
            items(visible,key={it.shortcode}) { item ->
                Card {
                    Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                        if(item.thumbnail.isNotBlank()) AsyncImage(model=item.thumbnail,contentDescription=null,modifier=Modifier.fillMaxWidth().height(170.dp))
                        Row(horizontalArrangement=Arrangement.SpaceBetween,modifier=Modifier.fillMaxWidth()) {
                            Text(item.title.ifBlank { "Publication Instagram" },Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                            Checkbox(item.shortcode in selected,{selected=if(it) selected+item.shortcode else selected-item.shortcode})
                        }
                        Text(listOf(item.author.takeIf(String::isNotBlank)?.let { "@$it" },item.categories.joinToString(),item.createdAt).filterNotNull().filter(String::isNotBlank).joinToString(" • "),style=MaterialTheme.typography.bodySmall)
                        if(item.caption.isNotBlank()) Text(item.caption,maxLines=3,style=MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Button(onClick={play(item)}) { Text("Regarder") }
                            OutlinedButton(onClick={editing=item}) { Text("Modifier") }
                            IconButton(onClick={db.update(item.copy(favorite=!item.favorite));refresh()}) { Icon(Icons.Default.Favorite,contentDescription="Favori",tint=if(item.favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
                            TextButton(onClick={db.update(item.copy(watched=!item.watched));refresh()}) { Text(if(item.watched) "Déjà vu" else "Marquer vu") }
                        }
                    }
                }
            }
            item { if(status.isNotBlank()) Text(status,style=MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun InstagramPlayerScreen(item: InstagramLibraryItem, onClose: ()->Unit, onOpenExternal: ()->Unit) {
    var blocked by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    BackHandler { webView?.let { if(it.canGoBack()) it.goBack() else onClose() } ?: onClose() }
    val embedType=if(item.mediaType=="tv") "tv" else if(item.mediaType=="p") "p" else "reel"
    Scaffold(topBar={TopAppBar(title={Text("Lecture Instagram")},navigationIcon={IconButton(onClick=onClose){Icon(Icons.Default.ArrowBack,null)}})}) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            AndroidView(Modifier.weight(1f).fillMaxWidth(),factory={ context ->
                WebView(context).apply {
                    webView=this
                    settings.javaScriptEnabled=true
                    settings.domStorageEnabled=true
                    settings.mediaPlaybackRequiresUserGesture=false
                    settings.loadsImagesAutomatically=true
                    settings.cacheMode=WebSettings.LOAD_DEFAULT
                    settings.allowFileAccess=false
                    settings.allowContentAccess=false
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this,true)
                    webChromeClient=WebChromeClient()
                    webViewClient=object:WebViewClient() {
                        override fun onPageFinished(view:WebView,url:String?) { loading=false }
                        override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest):Boolean {
                            val host=request.url.host.orEmpty().lowercase()
                            val allowed=host=="instagram.com" || host.endsWith(".instagram.com") || host=="facebook.com" || host.endsWith(".facebook.com")
                            if(!allowed) blocked=true
                            return !allowed
                        }
                    }
                    loadUrl("https://www.instagram.com/$embedType/${item.shortcode}/embed/")
                }
            },update={})
            if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(blocked) Text("Une redirection a été bloquée. Tu peux ouvrir cette publication dans Instagram.",Modifier.padding(12.dp))
            Row(Modifier.fillMaxWidth().padding(10.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                Text(item.title.ifBlank { "Publication Instagram" },Modifier.weight(1f))
                TextButton(onClick=onOpenExternal) { Text("Ouvrir dans Instagram") }
            }
        }
    }
}
