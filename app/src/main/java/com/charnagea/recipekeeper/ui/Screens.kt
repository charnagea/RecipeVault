package com.charnagea.recipekeeper.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.charnagea.recipekeeper.core.Line
import com.charnagea.recipekeeper.data.LineCodec
import com.charnagea.recipekeeper.data.RecipeEntity
import com.charnagea.recipekeeper.importer.RecipeImporter
import coil.compose.AsyncImage
import java.io.File

@Composable
fun RecipeApp(vm: RecipeViewModel) {
    val screen = vm.screen
    BackHandler(enabled = screen !is Screen.Home) { vm.back() }
    when (screen) {
        is Screen.Home -> HomeScreen(vm)
        is Screen.Add -> AddScreen(vm, screen)
        is Screen.Detail -> DetailScreen(vm, screen.id)
    }
}

/** Local copy if we have one, otherwise the web address (or null when the recipe has no photo). */
private fun photoOf(r: RecipeEntity): Any? = when {
    r.imagePath.isNotBlank() && File(r.imagePath).exists() -> File(r.imagePath)
    r.imageUrl.isNotBlank() -> r.imageUrl
    else -> null
}

private fun hostOf(url: String): String =
    runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull() ?: url

// ------------------------------------------------------------------ home

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(vm: RecipeViewModel) {
    val recipes by vm.recipes.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(recipes, query) {
        if (query.isBlank()) recipes
        else recipes.filter { it.title.contains(query, true) || it.originalTitle.contains(query, true) }
    }
    Scaffold(
        topBar = { TopAppBar(title = { Text("Recipe Vault") }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { vm.open(Screen.Add()) },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Add from link") },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (recipes.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "No recipes yet.\n\nTap “Add from link” and paste a recipe URL, or use Share → Recipe Vault from your browser.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    placeholder = { Text("Search recipes") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                )
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(shown, key = { it.id }) { r ->
                        ElevatedCard(onClick = { vm.open(Screen.Detail(r.id)) }, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                val photo = photoOf(r)
                                if (photo != null) {
                                    AsyncImage(
                                        model = photo,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(r.title, style = MaterialTheme.typography.titleMedium)
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        hostOf(r.sourceUrl),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ add

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddScreen(vm: RecipeViewModel, screen: Screen.Add) {
    val state by vm.importState.collectAsStateWithLifecycle()
    var url by rememberSaveable(screen.url) { mutableStateOf(screen.url) }
    val clipboard = LocalClipboardManager.current
    val working = state is ImportState.Working

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Add recipe") },
                navigationIcon = {
                    IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).padding(16.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Paste a link to a recipe page. Only the ingredients and steps are kept, Romanian is translated to English, and grams/ml become cups.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("Recipe link") },
                singleLine = true,
                enabled = !working,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (url.isNotBlank()) vm.import(url) }),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { clipboard.getText()?.text?.let { url = it.trim() } },
                    enabled = !working,
                ) { Text("Paste") }
                Button(onClick = { vm.import(url) }, enabled = !working && url.isNotBlank()) { Text("Get recipe") }
            }
            when (val s = state) {
                is ImportState.Working -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(s.message, style = MaterialTheme.typography.bodyMedium)
                }
                is ImportState.Failed -> Text(s.message, color = MaterialTheme.colorScheme.error)
                ImportState.Idle -> Unit
            }
        }
    }
}

// ------------------------------------------------------------------ detail

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailScreen(vm: RecipeViewModel, id: Long) {
    val flow = remember(id) { vm.recipe(id) }
    val recipe by flow.collectAsStateWithLifecycle(initialValue = null)
    val importState by vm.importState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }

    // Cooking: keep the screen awake while a recipe is open.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val r = recipe
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(r?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    if (r != null) {
                        IconButton(
                            onClick = { vm.refresh(id) },
                            enabled = importState !is ImportState.Working,
                        ) { Icon(Icons.Filled.Refresh, "Re-import from the link") }
                        IconButton(onClick = { shareRecipe(context, r) }) { Icon(Icons.Filled.Share, "Share") }
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete") }
                    }
                },
            )
        },
    ) { pad ->
        if (r == null) {
            Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            Column(Modifier.padding(pad).fillMaxSize()) {
                when (val s = importState) {
                    is ImportState.Working -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(s.message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    }
                    is ImportState.Failed -> Text(
                        s.message + "  (tap to hide)",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().clickable { vm.dismissError() }.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                    ImportState.Idle -> Unit
                }
                RecipeBody(r, Modifier.weight(1f))
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this recipe?") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.delete(id) }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecipeBody(r: RecipeEntity, modifier: Modifier) {
    val context = LocalContext.current
    val ingredients = remember(r.ingredients) { LineCodec.decode(r.ingredients) }
    val steps = remember(r.steps) { LineCodec.decode(r.steps) }
    val stepNumbers = remember(steps) {
        var n = 0
        steps.map { if (it.isHeader) 0 else ++n }
    }
    var showOriginal by rememberSaveable(r.id) { mutableStateOf(false) }
    val have = remember(r.id) { mutableStateMapOf<Int, Boolean>() }
    val done = remember(r.id) { mutableStateMapOf<Int, Boolean>() }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    fun shown(l: Line) = if (showOriginal) l.original.ifBlank { l.text } else l.text

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
        item {
            photoOf(r)?.let { photo ->
                AsyncImage(
                    model = photo,
                    contentDescription = r.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(16.dp)),
                )
            }
            Text(
                if (showOriginal) r.originalTitle.ifBlank { r.title } else r.title,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                hostOf(r.sourceUrl),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .clickable {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.sourceUrl))) }
                    },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val note = if (r.language != "en") "Translated from ${RecipeImporter.languageName(r.language)} · US cups"
                else "Amounts in US cups"
                Text(note, style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.weight(1f))
                FilterChip(selected = showOriginal, onClick = { showOriginal = !showOriginal }, label = { Text("Original") })
            }
            SectionTitle("Ingredients")
        }
        itemsIndexed(ingredients) { i, line ->
            if (line.isHeader) {
                SubHeader(shown(line))
            } else {
                val checked = have[i] == true
                Row(
                    Modifier.fillMaxWidth().clickable { have[i] = !checked },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = checked, onCheckedChange = { have[i] = it })
                    Text(
                        shown(line),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (checked) muted else MaterialTheme.colorScheme.onSurface,
                        textDecoration = if (checked) TextDecoration.LineThrough else null,
                    )
                }
            }
        }
        item {
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()
            SectionTitle("Steps")
        }
        itemsIndexed(steps) { i, line ->
            if (line.isHeader) {
                SubHeader(shown(line))
            } else {
                val finished = done[i] == true
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { done[i] = !finished }
                        .padding(vertical = 10.dp),
                ) {
                    Text(
                        "${stepNumbers[i]}",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (finished) muted else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(32.dp),
                    )
                    Text(
                        shown(line),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (finished) muted else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun SubHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
    )
}

private fun shareRecipe(context: Context, r: RecipeEntity) {
    val text = buildString {
        appendLine(r.title)
        appendLine()
        appendLine("INGREDIENTS")
        LineCodec.decode(r.ingredients).forEach { if (it.isHeader) appendLine("\n${it.text}:") else appendLine("• ${it.text}") }
        appendLine()
        appendLine("STEPS")
        var n = 0
        LineCodec.decode(r.steps).forEach { if (it.isHeader) appendLine("\n${it.text}:") else appendLine("${++n}. ${it.text}") }
        appendLine()
        append(r.sourceUrl)
    }
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, r.title)
        .putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null))
}
