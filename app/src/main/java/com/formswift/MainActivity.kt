package com.formswift

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.documentscanner.*
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    var profiles by mutableStateOf(store.load()); private set
    var active by mutableStateOf(store.active); private set
    val draft = mutableStateMapOf<String, String>()
    val scores = mutableStateMapOf<String, Int>()
    var status by mutableStateOf("")

    fun select(name: String) {
        active = name; store.active = name
        draft.clear(); scores.clear()
        draft.putAll(profiles[name].orEmpty())
    }
    init { select(active) }

    fun save() {
        if (active.isBlank()) return
        profiles = profiles + (active to draft.filterValues { it.isNotBlank() })
        store.save(profiles); status = "Saved"
    }
    fun delete() {
        profiles = profiles - active
        store.save(profiles); select("")
    }
    fun read(uris: List<Uri>) = viewModelScope.launch {
        status = "Reading document…"
        val ocr = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        try {
            val text = uris.map { ocr.process(InputImage.fromFilePath(getApplication(), it)).await().text }.joinToString("\n")
            val found = Fields.parse(text)
            found.forEach { (k, v) -> draft[k] = v.text; scores[k] = v.confidence }
            status = if (found.isEmpty()) "No fields found. Retake in better light or type them in." else "Check each value, then save."
        } catch (e: Exception) {
            status = "Could not read the document. Try scanning again."
        } finally {
            ocr.close()
            uris.filter { it.scheme == "file" }.forEach { it.path?.let { p -> java.io.File(p).delete() } }
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            val blue = Color(0xFF1557C0)
            MaterialTheme(if (isSystemInDarkTheme()) darkColorScheme(primary = Color(0xFFA9C7FF)) else lightColorScheme(primary = blue)) {
                Surface(Modifier.fillMaxSize()) { Home() }
            }
        }
    }

    @Composable
    private fun Home(vm: MainViewModel = viewModel()) {
        var name by remember { mutableStateOf("") }
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
            GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.pages?.let { pages -> vm.read(pages.map { it.imageUri }) }
        }
        fun scan() {
            val options = GmsDocumentScannerOptions.Builder().setGalleryImportAllowed(true).setPageLimit(5)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL).build()
            GmsDocumentScanning.getClient(options).getStartScanIntent(this)
                .addOnSuccessListener { launcher.launch(IntentSenderRequest.Builder(it).build()) }
                .addOnFailureListener { vm.status = "Scanner unavailable. Check Google Play services." }
        }
        LazyColumn(Modifier.safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("FormSwift", style = MaterialTheme.typography.headlineMedium) }
            item { Text("Your details stay encrypted on this phone. Scan images are not kept after reading.") }
            item {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("New profile name") })
                Button({ vm.select(name.trim()); vm.save(); name = "" }, enabled = name.isNotBlank() && name.trim() !in vm.profiles) { Text("Create profile") }
            }
            items(vm.profiles.keys.toList()) { p ->
                FilterChip(p == vm.active, { vm.select(p) }, { Text(p) })
            }
            if (vm.active.isNotEmpty()) {
                item {
                    Button({ scan() }, Modifier.fillMaxWidth()) { Text("Scan or import document") }
                    Text(vm.status)
                }
                items((Fields.synonyms.keys + vm.draft.keys).toList()) { k ->
                    OutlinedTextField(vm.draft[k].orEmpty(), { vm.draft[k] = it; vm.scores.remove(k) }, Modifier.fillMaxWidth(),
                        label = { Text(k) },
                        supportingText = vm.scores[k]?.let { s -> { Text("Scan confidence $s%" + if (s < 70) ", please check" else "") } })
                }
                item {
                    Button({ vm.save() }, Modifier.fillMaxWidth()) { Text("Save profile") }
                    OutlinedButton({ startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, Modifier.fillMaxWidth()) { Text("Turn on autofill") }
                    var confirm by remember(vm.active) { mutableStateOf(false) }
                    TextButton({ if (confirm) vm.delete() else confirm = true }) { Text(if (confirm) "Tap again to delete permanently" else "Delete profile") }
                }
            }
        }
    }
}
