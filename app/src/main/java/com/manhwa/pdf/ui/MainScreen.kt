package com.manhwa.pdf.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manhwa.pdf.MainViewModel
import com.manhwa.pdf.data.JobController

private val Accent = Color(0xFF6C8CFF)
private val Bg = Color(0xFF0F1117)
private val Card = Color(0xFF181B24)
private val Ok = Color(0xFF3DD68C)
private val Err = Color(0xFFFF6B6B)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            background = Bg,
            surface = Card,
            onBackground = Color(0xFFEEF1F7),
            onSurface = Color(0xFFEEF1F7),
        ),
        content = content,
    )
}

@Composable
fun MainScreen(
    vm: MainViewModel,
    onPaste: () -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onOpen: (String) -> Unit,
    onShare: (String) -> Unit,
) {
    val state by JobController.state.collectAsState()
    val logScroll = rememberScrollState()

    LaunchedEffect(state.logs.size) {
        logScroll.animateScrollTo(logScroll.maxValue)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(16.dp)
        ) {
            Text(
                "Manhwa to PDF",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Paste a MangaRead series link (or a single chapter link). Chapter 1 goes first.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = vm.url,
                onValueChange = { vm.url = it },
                label = { Text("Manhwa URL") },
                singleLine = true,
                enabled = !state.running,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onPaste, enabled = !state.running) {
                Text("Paste from clipboard")
            }
            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = vm.startCh,
                    onValueChange = { vm.startCh = it },
                    label = { Text("Start ch.") },
                    placeholder = { Text("1") },
                    singleLine = true,
                    enabled = !state.running,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = vm.endCh,
                    onValueChange = { vm.endCh = it },
                    label = { Text("End ch.") },
                    placeholder = { Text("All") },
                    singleLine = true,
                    enabled = !state.running,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = vm.width,
                    onValueChange = { vm.width = it },
                    label = { Text("Width px") },
                    singleLine = true,
                    enabled = !state.running,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(12.dp))

            Button(
                onClick = { if (state.running) onCancel() else onStart() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(if (state.running) "Cancel" else "Download & Build PDF")
            }
            Spacer(Modifier.height(12.dp))

            LinearProgressIndicator(
                progress = { state.progress / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))

            val statusText = if (state.error != null) "Error: ${state.error}" else state.status
            val statusColor = when {
                state.error != null -> Err
                !state.running && state.pdfUri != null -> Ok
                else -> MaterialTheme.colorScheme.onBackground
            }
            Text(statusText, color = statusColor, style = MaterialTheme.typography.bodyMedium)

            val uri = state.pdfUri
            if (!state.running && uri != null) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onOpen(uri) }) { Text("Open PDF") }
                    OutlinedButton(onClick = { onShare(uri) }) { Text("Share PDF") }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Saved in Downloads/ManhwaPDFs",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(10.dp)
            ) {
                Text(
                    text = state.logs.joinToString("\n"),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(logScroll),
                )
            }
        }
    }
}
