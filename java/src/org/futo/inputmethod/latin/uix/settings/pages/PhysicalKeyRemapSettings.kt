package org.futo.inputmethod.latin.uix.settings.pages

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.stringPreferencesKey
import org.futo.inputmethod.event.PhysicalKeyRemap
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.uix.SettingsKey
import org.futo.inputmethod.latin.uix.settings.SettingItem
import org.futo.inputmethod.latin.uix.settings.UserSetting
import org.futo.inputmethod.latin.uix.settings.useDataStore

/** Rules as "source>target" Android key codes, see [PhysicalKeyRemap]. */
val PhysicalKeyRemapsSetting = SettingsKey(
    stringPreferencesKey("physical_key_remaps"),
    ""
)

val PhysicalKeyRemapSetting = UserSetting(
    name = R.string.physical_key_remap_title,
    subtitle = R.string.physical_key_remap_subtitle,
    component = { PhysicalKeyRemapSettingItem() }
)

private enum class RemapStep { Closed, Manage, ChooseSource, ChooseTarget }

@Composable
private fun PhysicalKeyRemapSettingItem() {
    val store = useDataStore(PhysicalKeyRemapsSetting)
    val rules = PhysicalKeyRemap.parse(store.value)

    var step by remember { mutableStateOf(RemapStep.Closed) }
    var pendingSource by remember { mutableStateOf<Int?>(null) }

    fun save(newRules: Map<Int, Int>) {
        store.setValue(PhysicalKeyRemap.serialize(newRules))
    }

    val summary = if (rules.isEmpty()) {
        stringResource(R.string.physical_key_remap_none)
    } else {
        rules.entries.joinToString(", ") {
            "${PhysicalKeyRemap.keyName(it.key)} → ${PhysicalKeyRemap.keyName(it.value)}"
        }
    }

    SettingItem(
        title = stringResource(R.string.physical_key_remap_title),
        subtitle = summary,
        onClick = { step = RemapStep.Manage }
    ) { }

    when (step) {
        RemapStep.Closed -> {}

        RemapStep.Manage -> AlertDialog(
            onDismissRequest = { step = RemapStep.Closed },
            title = { Text(stringResource(R.string.physical_key_remap_title)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.physical_key_remap_subtitle),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (rules.isEmpty()) {
                        Text(
                            stringResource(R.string.physical_key_remap_none),
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                    rules.forEach { (src, dst) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "${PhysicalKeyRemap.keyName(src)} → ${PhysicalKeyRemap.keyName(dst)}",
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(top = 12.dp)
                            )
                            IconButton(onClick = { save(rules - src) }) {
                                Icon(
                                    Icons.Default.Clear,
                                    contentDescription = stringResource(R.string.physical_key_remap_remove)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { step = RemapStep.ChooseSource }) {
                    Text(stringResource(R.string.physical_key_remap_add))
                }
            },
            dismissButton = {
                TextButton(onClick = { step = RemapStep.Closed }) {
                    Text(stringResource(R.string.physical_key_remap_done))
                }
            }
        )

        RemapStep.ChooseSource -> KeyPickerDialog(
            title = stringResource(R.string.physical_key_remap_choose_source),
            keyCodes = PhysicalKeyRemap.allKeyCodes,
            allowDetect = true,
            onDismiss = { step = RemapStep.Manage },
            onPick = {
                pendingSource = it
                step = RemapStep.ChooseTarget
            }
        )

        RemapStep.ChooseTarget -> {
            val src = pendingSource
            if (src == null) {
                step = RemapStep.Manage
            } else {
                KeyPickerDialog(
                    title = stringResource(
                        R.string.physical_key_remap_choose_target,
                        PhysicalKeyRemap.keyName(src)
                    ),
                    keyCodes = PhysicalKeyRemap.allKeyCodes.filter { it != src },
                    allowDetect = false,
                    onDismiss = { step = RemapStep.Manage },
                    onPick = { dst ->
                        save(rules + (src to dst))
                        pendingSource = null
                        step = RemapStep.Manage
                    }
                )
            }
        }
    }
}

/**
 * Searchable list of keys. With [allowDetect], a button lets the user press the physical key instead of finding it in the list.
 */
@Composable
private fun KeyPickerDialog(
    title: String,
    keyCodes: List<Int>,
    allowDetect: Boolean,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var detecting by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    val filtered = if (query.isBlank()) keyCodes else {
        keyCodes.filter { PhysicalKeyRemap.keyName(it).contains(query.trim(), ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            if (detecting) {
                LaunchedEffect(Unit) { focusRequester.requestFocus() }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp)
                        .focusRequester(focusRequester)
                        .focusable()
                        .onPreviewKeyEvent {
                            if (it.type == KeyEventType.KeyDown) {
                                val code = it.nativeKeyEvent.keyCode
                                if (code in keyCodes) {
                                    detecting = false
                                    onPick(code)
                                }
                                true
                            } else {
                                false
                            }
                        }
                ) {
                    Text(stringResource(R.string.physical_key_remap_press_key))
                }
            } else {
                Column {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.physical_key_remap_search)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(filtered) { code ->
                            Text(
                                PhysicalKeyRemap.keyName(code),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPick(code) }
                                    .padding(vertical = 12.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (allowDetect) {
                TextButton(onClick = { detecting = !detecting }) {
                    Text(
                        stringResource(
                            if (detecting) R.string.physical_key_remap_pick_from_list
                            else R.string.physical_key_remap_detect
                        )
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.physical_key_remap_cancel))
            }
        }
    )
}
