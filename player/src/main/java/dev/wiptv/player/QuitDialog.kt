package dev.wiptv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import dev.wiptv.design.Glass
import dev.wiptv.design.WiptvButton
import dev.wiptv.design.WiptvShapes
import dev.wiptv.design.WiptvType
import dev.wiptv.design.glass
import kotlinx.coroutines.delay

/**
 * Back on Home asks first: "Quit WIPTV Player?" with Stay (focused, so a stray press doesn't
 * quit) and Quit. Back again closes it and stays.
 */
@Composable
fun QuitDialog(onQuit: () -> Unit, onStay: () -> Unit) {
    val stay = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(40) {
            if (runCatching { stay.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(50)
        }
    }
    Dialog(onDismissRequest = onStay, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .width(420.dp)
                    .glass(WiptvShapes.panel, Glass.Drawer)
                    .padding(horizontal = 28.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = "Quit WIPTV Player?", style = WiptvType.section)
                Text(text = "You can open it again from your apps.", style = WiptvType.metadata)
                Row(modifier = Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WiptvButton(text = "Stay", onClick = onStay, primary = true, modifier = Modifier.focusRequester(stay))
                    WiptvButton(text = "Quit", onClick = onQuit)
                }
            }
        }
    }
}
