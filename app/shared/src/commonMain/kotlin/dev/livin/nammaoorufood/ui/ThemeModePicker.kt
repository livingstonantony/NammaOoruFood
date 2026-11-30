package dev.livin.nammaoorufood.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.livin.nammaoorufood.settings.ThemeMode

data class ThemeSettingsState(
    val mode: ThemeMode,
    val dynamicColorAvailable: Boolean,
    val onModeSelected: (ThemeMode) -> Unit,
)

val LocalThemeSettings = compositionLocalOf<ThemeSettingsState> {
    error("Theme settings were not provided")
}

@Composable
fun ThemeModePicker(
    modifier: Modifier = Modifier,
    showTitle: Boolean = true,
) {
    val settings = LocalThemeSettings.current
    var expanded by remember { mutableStateOf(false) }
    val options = remember(settings.dynamicColorAvailable) {
        ThemeMode.entries.filter { it != ThemeMode.DYNAMIC || settings.dynamicColorAvailable }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (showTitle) {
            Text("Appearance", style = MaterialTheme.typography.titleSmall)
        }
        Box {
            OutlinedButton(onClick = { expanded = true }) {
                Text(if (showTitle) settings.mode.label else "Appearance")
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            expanded = false
                            settings.onModeSelected(option)
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun ProvideThemeSettings(
    settings: ThemeSettingsState,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalThemeSettings provides settings, content = content)
}
