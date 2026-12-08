package com.manhwa.pdf

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.manhwa.pdf.data.JobController
import com.manhwa.pdf.data.JobRequest
import com.manhwa.pdf.service.DownloadService
import com.manhwa.pdf.ui.AppTheme
import com.manhwa.pdf.ui.MainScreen

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleShareIntent(intent)

        setContent {
            AppTheme {
                MainScreen(
                    vm = vm,
                    onPaste = { pasteFromClipboard() },
                    onStart = { startDownload() },
                    onCancel = { cancelDownload() },
                    onOpen = { openPdf(it) },
                    onShare = { sharePdf(it) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    /** A link shared to this app from the browser fills the URL box. */
    private fun handleShareIntent(i: Intent?) {
        if (i == null) return
        if (i.action == Intent.ACTION_SEND) {
            val text = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
            val found = Regex("https?://\\S+").find(text)
            vm.url = found?.value ?: text.trim()
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun pasteFromClipboard() {
        val cm = getSystemService(ClipboardManager::class.java)
        val clip = cm?.primaryClip
        val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this).toString() else ""
        if (text.isNotBlank()) vm.url = text.trim() else toast("Clipboard is empty.")
    }

    private fun startDownload() {
        if (JobController.state.value.running) return

        val url = vm.url.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            toast("Please enter a valid http(s) URL.")
            return
        }

        val s = vm.startCh.trim()
        val e = vm.endCh.trim()
        val startCh = if (s.isEmpty()) null else s.toDoubleOrNull()
        val endCh = if (e.isEmpty()) null else e.toDoubleOrNull()
        if ((s.isNotEmpty() && startCh == null) || (e.isNotEmpty() && endCh == null)) {
            toast("Chapter numbers must be numbers.")
            return
        }
        val width = (vm.width.trim().toIntOrNull() ?: 800).coerceIn(300, 2000)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        ContextCompat.startForegroundService(
            this,
            DownloadService.startIntent(this, JobRequest(url, startCh, endCh, width))
        )
    }

    private fun cancelDownload() {
        val i = Intent(this, DownloadService::class.java).setAction(DownloadService.ACTION_CANCEL)
        startService(i)
    }

    private fun openPdf(uriString: String) {
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse(uriString), "application/pdf")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(i)
        } catch (e: ActivityNotFoundException) {
            toast("No PDF viewer found. Open it from Downloads/ManhwaPDFs.")
        }
    }

    private fun sharePdf(uriString: String) {
        val i = Intent(Intent.ACTION_SEND)
            .setType("application/pdf")
            .putExtra(Intent.EXTRA_STREAM, Uri.parse(uriString))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(i, "Share PDF"))
    }
}
