package app.snapmind.ui

import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import app.snapmind.ai.HttpAiTransport
import app.snapmind.ai.AiStore
import app.snapmind.ai.AiProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import android.net.Uri
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.snapmind.ai.AiWorker
import app.snapmind.processing.Work

/** Optional AI reading with the user's own key. Off until the user turns it on and agrees to what is sent. */
@Composable
fun AiScreen(nav: NavHostController) {
    val app = appContext()
    val config by live(app.ai.current) { app.ai.config }
    var url by rememberSaveable { mutableStateOf(app.ai.current.baseUrl) }
    var model by rememberSaveable { mutableStateOf(app.ai.current.model) }
    // Deliberately not saveable: the key is never written into saved screen state.
    var key by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var consent by remember { mutableStateOf(false) }
    var tested by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun save(): Boolean = try {
        app.ai.save(url, model, key)
        key = ""; url = app.ai.current.baseUrl; error = null
        true
    } catch (e: IllegalArgumentException) {
        error = e.message
        false
    }

    ListPage("AI reading", back = { nav.popBackStack() }) {
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("SnapMind already sorts titles and words without AI. An AI service can also work out the anime, movie, show or word in posts where that is not enough. Pick a service, get its free key, paste it here.")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiProvider.entries.forEach { p -> FilterChip(url == p.url, { url = p.url; model = p.model; tested = "" }, { Text(p.label) }) }
                }
                val provider = AiProvider.entries.firstOrNull { it.url == url }
                if (provider != null) TextButton(onClick = { startSafely(context, Intent(Intent.ACTION_VIEW, Uri.parse(provider.keyPage))) }) { Text("Get a key") }
                Text(
                    if (config.enabled) "On. Recognised text is sent to ${config.host}." else "Off. Nothing is sent anywhere.",
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                )
                if (config.lastError.isNotEmpty()) Text(config.lastError, color = MaterialTheme.colorScheme.error)
                OutlinedTextField(key, { key = it }, label = { Text(if (config.hasKey) "API key (saved)" else "API key") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(model, { model = it }, label = { Text("Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(url, { url = it }, label = { Text("Service address") }, singleLine = true, isError = error != null,
                    supportingText = { Text(error ?: "Any OpenAI-compatible service works. Its limits, prices and data terms apply.") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (config.enabled) {
                        Button(onClick = { app.ai.setEnabled(false); AiWorker.cancel(app) }) { Text("Turn off") }
                        TextButton(onClick = { if (save() && app.ai.current.enabled) { AiWorker.enqueue(app); toast(app, "Saved") } }) { Text("Save") }
                    } else {
                        Button(enabled = config.hasKey || key.isNotBlank(), onClick = { if (save() && app.ai.current.hasKey) consent = true }) { Text("Turn on") }
                    }
                }
                TextButton(enabled = config.hasKey || key.isNotBlank(), onClick = {
                    if (save()) {
                        tested = "Testing…"
                        scope.launch { tested = testAi(app.ai) }
                    }
                }) { Text("Test the key") }
                if (tested.isNotEmpty()) Text(tested)
                if (config.enabled) TextButton(onClick = { app.ai.forgetDone(); AiWorker.enqueue(app); toast(app, "Reading again") }) { Text("Read all screenshots again") }
                if (config.hasKey) TextButton(onClick = { app.ai.removeKey(); AiWorker.cancel(app) }) { Text("Remove key") }
            }
        }
    }
    if (consent) Confirm(
        "Send screenshot text to ${app.ai.current.host}?",
        "The text recognised in your screenshots, old and new, will be sent to this service with your key. Images are not sent. Screenshots recognised as chats, payments or documents are skipped, but that check can miss some, and text may contain names or other personal details.",
        "Send text", { consent = false },
    ) { app.ai.setEnabled(true); Work.readText(app); AiWorker.enqueue(app) }
}

/** Sends a made-up sentence, never anything from the phone, to see that the key and model work. */
private suspend fun testAi(store: AiStore): String = withContext(Dispatchers.IO) {
    val key = store.apiKey() ?: return@withContext "Enter the key again"
    try {
        HttpAiTransport.ask(store.current, key, "Which movie is this? Reply: Interstellar (2014)")
        "The key works."
    } catch (e: java.io.IOException) {
        e.message ?: "Could not reach the service"
    }
}
