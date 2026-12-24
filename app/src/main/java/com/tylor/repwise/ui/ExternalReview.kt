package com.tylor.repwise.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tylor.repwise.core.Units
import com.tylor.repwise.health.ExternalRecord
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

internal fun Long.onDay(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()

/** Lists what other apps logged, with likely duplicates flagged, to count or ignore. */
@Composable
internal fun ExternalReview(vm: AppViewModel, close: () -> Unit) {
    val items by vm.external.collectAsStateWithLifecycle()
    val error by vm.externalError.collectAsStateWithLifecycle()
    val units = vm.profile.collectAsStateWithLifecycle().value.unitSystem()
    LaunchedEffect(Unit) { vm.refreshExternal() }
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    val flagged = items.filter { it.duplicateOf != null }

    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("From other apps", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(close) { Icon(Icons.Rounded.Close, "Close") }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                    item {
                        Text("Last 30 days",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
                    if (flagged.isNotEmpty()) item {
                        OutlinedButton({ vm.ignore(flagged.map { it.record }) }, Modifier.fillMaxWidth()) {
                            Text("Ignore all ${flagged.size} possible duplicates")
                        }
                    }
                    if (items.isEmpty() && error == null) item { Text("Nothing new to review.") }
                    items(items, key = { it.record.id }) { (record, duplicateOf) ->
                        val (title, detail) = when (record) {
                            is ExternalRecord.Food -> record.name to "${record.kcal.roundToInt()} cal"
                            is ExternalRecord.Session -> record.title to "${(record.end - record.at) / 60_000} min" +
                                (record.kcal?.let { " · ${it.roundToInt()} cal" } ?: "")
                            is ExternalRecord.Weight -> "Weigh-in" to
                                "${fmt(Units.weightToDisplay(record.kg, units))} ${Units.weightLabel(units)}"
                        }
                        Panel {
                            Text(title, style = MaterialTheme.typography.titleMedium)
                            Text("$detail · ${record.app} · ${record.at.onDay().displayDay()}, " +
                                Instant.ofEpochMilli(record.at).atZone(ZoneId.systemDefault()).format(time),
                                style = MaterialTheme.typography.bodySmall)
                            duplicateOf?.let { Text("Possible duplicate of $it", color = MaterialTheme.colorScheme.error) }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton({ vm.count(record) }) { Text(if (duplicateOf == null) "Count" else "Count anyway") }
                                TextButton({ vm.ignore(listOf(record)) }) { Text("Ignore") }
                            }
                        }
                    }
                    item { TextButton({ vm.restoreIgnored() }) { Text("Show ignored entries again") } }
                }
            }
        }
    }
}
