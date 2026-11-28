package com.quranhub.app.ui.search

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quranhub.app.AppState
import com.quranhub.app.R
import com.quranhub.app.data.MushafStore
import com.quranhub.app.data.QuickJump
import com.quranhub.app.data.QuranSearch
import com.quranhub.app.data.RecentSearches
import com.quranhub.app.data.SearchHit
import com.quranhub.app.data.SearchResult
import com.quranhub.app.ui.localized
import com.quranhub.app.ui.isArabicUi
import com.quranhub.app.ui.displayName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val LIMIT = 200

/**
 * Quran search over the current riwayah (normalised, so harakat and letter
 * variants don't matter), quick jumps (2:255, page, juz, surah), recent
 * searches. A result opens the reader at the ayah with a brief highlight.
 */
@Composable
fun SearchScreen(state: AppState, store: MushafStore?, revision: Int, initialQuery: String = "", onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var recents by remember { mutableStateOf(loadRecents(context)) }
    var result by remember { mutableStateOf<SearchResult?>(null) }
    var jumps by remember { mutableStateOf(emptyList<QuickJump>()) }
    /** The query the current result belongs to; nothing is shown for a query still being searched. */
    var searchedQuery by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query, store, revision) {
        delay(180) // debounce typing
        if (store == null) { result = null; jumps = emptyList(); searchedQuery = query; return@LaunchedEffect }
        val (r, j) = withContext(Dispatchers.IO) {
            val fts = QuranSearch.ftsQuery(query)
            (if (fts != null) store.search(fts, LIMIT) else SearchResult(0, emptyList())) to QuickJump.parse(query, store)
        }
        result = r
        jumps = j
        searchedQuery = query
    }

    fun remember(text: String) {
        recents = RecentSearches.add(text, recents)
        saveRecents(context, recents)
    }

    fun open(page: Int, ayah: com.quranhub.app.data.AyahRef?) {
        remember(query)
        state.openPage(page, ayah)
        onClose()
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                TextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.search_quran)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, stringResource(R.string.clear)) }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { remember(query) }),
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.weight(1f).padding(end = 12.dp).focusRequester(focus),
                )
            }
            LazyColumn(Modifier.fillMaxSize()) {
                if (query.isBlank()) {
                    if (recents.isEmpty()) item {
                        Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Outlined.Search, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(stringResource(R.string.search_hint_long), textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        item {
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.recent), style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                                TextButton(onClick = { recents = emptyList(); saveRecents(context, recents) }) { Text(stringResource(R.string.clear)) }
                            }
                        }
                        items(recents, key = { "r$it" }) { recent ->
                            Row(Modifier.fillMaxWidth().clickable { query = recent }.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(recent, modifier = Modifier.padding(start = 16.dp))
                            }
                        }
                    }
                    return@LazyColumn
                }
                if (jumps.isNotEmpty()) {
                    item { Header(stringResource(R.string.go_to)) }
                    items(jumps, key = { it.id }) { jump -> JumpRow(jump, store) { jump.page?.let { open(it, (jump as? QuickJump.Ayah)?.ayah) } } }
                }
                val r = result
                if (searchedQuery != query) {
                    // Still searching: keep the screen quiet instead of flashing "not available".
                } else if (r == null) {
                    if (QuranSearch.ftsQuery(query) != null) item {
                        Text(stringResource(R.string.search_needs_update), color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp))
                    }
                } else {
                    if (r.count > 0) item { Header(pluralStringResource(R.plurals.results, r.count, r.count.localized())) }
                    if (r.hits.isEmpty() && jumps.isEmpty()) item {
                        Text(stringResource(R.string.no_results, query), color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(40.dp))
                    }
                    items(r.hits, key = { "h${it.ayah.surah}:${it.ayah.ayah}" }) { hit -> ResultRow(hit, query, store) { open(hit.page, hit.ayah) } }
                    if (r.count > r.hits.size) item {
                        Text(stringResource(R.string.showing_first, r.hits.size.localized()), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp))
}

@Composable
private fun JumpRow(jump: QuickJump, store: MushafStore?, onClick: () -> Unit) {
    val (icon: ImageVector, title: String) = when (jump) {
        is QuickJump.Ayah -> Icons.Outlined.FormatQuote to
            "${store?.surahs?.firstOrNull { it.number == jump.ayah.surah }?.displayName().orEmpty()} ${jump.ayah.surah.localized()}:${jump.ayah.ayah.localized()}"
        is QuickJump.Page -> Icons.Outlined.Description to stringResource(R.string.page_n, jump.page)
        is QuickJump.Juz -> Icons.Outlined.Layers to stringResource(R.string.juz_n, jump.juz)
        is QuickJump.Surah -> Icons.AutoMirrored.Outlined.MenuBook to "${jump.surah.number.localized()}. ${jump.surah.displayName()}"
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(title)
            jump.page?.let { Text(stringResource(R.string.page_n, it), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (jump is QuickJump.Surah && !isArabicUi()) Text(jump.surah.nameArabic, style = MaterialTheme.typography.titleLarge)
    }
    HorizontalDivider(Modifier.padding(start = 56.dp))
}

@Composable
private fun ResultRow(hit: SearchHit, query: String, store: MushafStore?, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val matched = remember(hit, query) { QuranSearch.matchedWords(hit.text, query, hit.alt) }
    val text = remember(hit, matched, accent) {
        buildAnnotatedString {
            hit.text.split(' ').forEachIndexed { i, word ->
                if (i > 0) append(' ')
                if (i in matched) withStyle(SpanStyle(color = accent, background = accent.copy(alpha = 0.14f), fontWeight = FontWeight.SemiBold)) { append(word) }
                else append(word)
            }
        }
    }
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(store?.surahs?.firstOrNull { it.number == hit.ayah.surah }?.displayName().orEmpty(),
                style = MaterialTheme.typography.titleSmall)
            Text(" ${hit.ayah.surah.localized()}:${hit.ayah.ayah.localized()}", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.page_n, hit.page), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Text(text, fontSize = 20.sp, lineHeight = 34.sp, maxLines = 4, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        }
    }
    HorizontalDivider(Modifier.padding(start = 16.dp))
}

private fun loadRecents(context: Context): List<String> =
    context.getSharedPreferences("search", Context.MODE_PRIVATE).getString("recent", null)
        ?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

private fun saveRecents(context: Context, items: List<String>) =
    context.getSharedPreferences("search", Context.MODE_PRIVATE).edit().putString("recent", items.joinToString("\n")).apply()
