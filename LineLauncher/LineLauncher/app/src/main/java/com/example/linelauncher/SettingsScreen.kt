package com.example.linelauncher

import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val Presets = listOf(
    "White" to LauncherSettings.WHITE,
    "Green" to 0xFF4ADE80.toInt(),
    "Blue" to 0xFF60A5FA.toInt(),
    "Yellow" to 0xFFFACC15.toInt(),
    "Orange" to 0xFFFB923C.toInt(),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(viewModel: LauncherViewModel, onClose: () -> Unit) {
    val s = viewModel.settings
    var picking by rememberSaveable { mutableStateOf(false) }
    val custom = Presets.none { it.second == s.iconColor }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.82f))
            .pointerInput(Unit) {} // keep touches off the home screen underneath
            .safeDrawingPadding()
            .padding(horizontal = 8.dp), // same as the drawer, so the preview is true to size
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Settings", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Light)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Done") }
        }

        Preview(viewModel)

        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Heading("Apps per row: ${s.columns}")
            val columns = LauncherSettings.COLUMN_RANGE
            Slider(
                value = s.columns.toFloat(),
                onValueChange = { viewModel.update(viewModel.settings.copy(columns = it.roundToInt())) },
                valueRange = columns.first.toFloat()..columns.last.toFloat(),
                steps = columns.last - columns.first - 1,
            )

            Heading("Icon size: ${(s.iconScale * 100).roundToInt()}%")
            Slider(
                value = s.iconScale,
                onValueChange = { viewModel.update(viewModel.settings.copy(iconScale = it)) },
                valueRange = LauncherSettings.SCALE_RANGE,
            )

            Heading("App name font")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LauncherFont.entries.forEach { font ->
                    FilterChip(
                        selected = s.font == font,
                        onClick = { viewModel.update(s.copy(font = font)) },
                        label = { Text(font.title, fontFamily = font.family) },
                    )
                }
            }

            Heading("Line colour")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Presets.forEach { (name, argb) ->
                    Swatch(Color(argb), name, s.iconColor == argb) {
                        picking = false
                        viewModel.update(s.copy(iconColor = argb))
                    }
                }
                Swatch(if (custom) Color(s.iconColor) else Color.DarkGray, "Custom", custom || picking) {
                    picking = !picking
                }
            }
            if (picking) ColorPicker(s.iconColor) { viewModel.update(viewModel.settings.copy(iconColor = it)) }

            Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Show status bar", color = Color.White)
                Spacer(Modifier.weight(1f))
                Switch(s.showStatusBar, { viewModel.update(s.copy(showStatusBar = it)) })
            }

            DefaultLauncherButton()
            TextButton(onClick = { picking = false; viewModel.update(LauncherSettings()) }) {
                Text("Reset to defaults")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** A real grid row at the real size, using the first installed apps. */
@Composable
private fun Preview(viewModel: LauncherViewModel) {
    val s = viewModel.settings
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        val cell = maxWidth / s.columns
        Row(Modifier.height(iconSize(cell, s.iconScale) + 28.dp)) {
            viewModel.apps.take(s.columns).forEach { app ->
                Box(Modifier.width(cell)) { AppItem(app.label, viewModel.icons[app.key], cell, s) }
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, color = Color.White, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}

@Composable
private fun Swatch(color: Color, name: String, selected: Boolean, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(40.dp)
                .border(2.dp, if (selected) Color.White else Color.Transparent, CircleShape)
                .padding(5.dp)
                .background(color, CircleShape),
        )
        Text(name, color = Color.White, fontSize = 11.sp)
    }
}

/** Hue, saturation and brightness sliders plus a hex field. */
@Composable
private fun ColorPicker(argb: Int, onPick: (Int) -> Unit) {
    // HSV is held here so hue is not lost when saturation or brightness reach zero.
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(argb, it) } }
    var h by remember { mutableStateOf(hsv[0]) }
    var sat by remember { mutableStateOf(hsv[1]) }
    var value by remember { mutableStateOf(hsv[2]) }
    var hex by remember { mutableStateOf("%06X".format(argb and 0xFFFFFF)) }

    fun emit() {
        val c = Color.hsv(h.coerceIn(0f, 360f), sat, value).toArgb()
        hex = "%06X".format(c and 0xFFFFFF)
        onPick(c)
    }

    Column(Modifier.padding(top = 8.dp)) {
        Text("Hue", color = Color.White, fontSize = 12.sp)
        Slider(h, { h = it; emit() }, valueRange = 0f..360f)
        Text("Saturation", color = Color.White, fontSize = 12.sp)
        Slider(sat, { sat = it; emit() })
        Text("Brightness", color = Color.White, fontSize = 12.sp)
        Slider(value, { value = it; emit() }, valueRange = 0.2f..1f)
        OutlinedTextField(
            value = hex,
            onValueChange = { input ->
                hex = input.uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                if (hex.length == 6) {
                    val c = 0xFF000000.toInt() or hex.toInt(16)
                    val parsed = FloatArray(3).also { android.graphics.Color.colorToHSV(c, it) }
                    h = parsed[0]; sat = parsed[1]; value = parsed[2].coerceAtLeast(0.2f)
                    onPick(c)
                }
            },
            prefix = { Text("#") },
            label = { Text("Hex") },
            singleLine = true,
        )
    }
}

@Composable
private fun DefaultLauncherButton() {
    val context = LocalContext.current
    val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    OutlinedButton(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        onClick = {
            val roles = if (Build.VERSION.SDK_INT >= 29) context.getSystemService(RoleManager::class.java) else null
            if (Build.VERSION.SDK_INT >= 29 && roles != null &&
                roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)
            ) {
                request.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
            } else {
                runCatching { context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
            }
        },
    ) { Text("Set as default launcher") }
}
