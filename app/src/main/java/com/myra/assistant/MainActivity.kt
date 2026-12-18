package com.myra.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private enum class Provider { GEMINI, GROQ }
private data class ChatLine(val user: Boolean, val text: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { MyraScreen() } }
    }
}

@Composable
private fun MyraScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("myra_settings", 0) }
    var provider by remember { mutableStateOf(if (prefs.getString("provider", "GEMINI") == "GROQ") Provider.GROQ else Provider.GEMINI) }
    var apiKey by remember { mutableStateOf(prefs.getString("api_key_${provider.name}", "") ?: "") }
    var draft by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var showKeyDialog by remember { mutableStateOf(apiKey.isBlank()) }
    var error by remember { mutableStateOf<String?>(null) }
    val messages = remember { mutableStateListOf(ChatLine(false, "হ্যালো! আমি MYRA। Gemini অথবা Groq API Key যোগ করে কথা শুরু করো।")) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(Unit) {
        val engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) tts?.language = Locale("bn", "BD")
        }
        tts = engine
        onDispose { engine.stop(); engine.shutdown(); tts = null }
    }

    val speechRecognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    }
    DisposableEffect(speechRecognizer) {
        onDispose { speechRecognizer?.destroy() }
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val recognizer = speechRecognizer
            if (recognizer != null) {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                }
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) { listening = true }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { listening = false }
                    override fun onError(errorCode: Int) { listening = false; error = "ভয়েস ইনপুট পাওয়া যায়নি (কোড $errorCode)। আবার চেষ্টা করো।" }
                    override fun onResults(results: Bundle?) {
                        listening = false
                        draft = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                recognizer.startListening(intent)
            } else error = "এই ডিভাইসে Speech Recognition পাওয়া যাচ্ছে না।"
        } else error = "ভয়েস ব্যবহারের জন্য Microphone permission প্রয়োজন।"
    }

    fun sendMessage() {
        val prompt = draft.trim()
        if (prompt.isEmpty() || busy) return
        if (apiKey.isBlank()) { showKeyDialog = true; return }
        messages.add(ChatLine(true, prompt))
        draft = ""
        busy = true
        error = null
        scope.launch {
            try {
                val answer = withContext(Dispatchers.IO) { askProvider(provider, apiKey, prompt) }
                messages.add(ChatLine(false, answer))
                tts?.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "myra-answer")
            } catch (e: Exception) {
                error = e.message ?: "উত্তর পাওয়া যায়নি। API Key ও ইন্টারনেট সংযোগ পরীক্ষা করো।"
            } finally { busy = false }
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("MYRA", style = MaterialTheme.typography.headlineLarge)
        Text("Voice AI Assistant • Gemini + Groq", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = provider == Provider.GEMINI, onClick = {
                provider = Provider.GEMINI
                apiKey = prefs.getString("api_key_GEMINI", "") ?: ""
                prefs.edit().putString("provider", "GEMINI").apply()
            }, label = { Text("Gemini") })
            FilterChip(selected = provider == Provider.GROQ, onClick = {
                provider = Provider.GROQ
                apiKey = prefs.getString("api_key_GROQ", "") ?: ""
                prefs.edit().putString("provider", "GROQ").apply()
            }, label = { Text("Groq") })
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { showKeyDialog = true }) { Text("API Key") }
        }
        HorizontalDivider()
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(messages) { line ->
                Surface(color = if (line.user) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
                    Text(line.text, Modifier.fillMaxWidth().padding(12.dp))
                }
            }
            if (busy) item { CircularProgressIndicator() }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        OutlinedTextField(value = draft, onValueChange = { draft = it }, modifier = Modifier.fillMaxWidth(), label = { Text("তোমার কথা লিখো…") })
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    val recognizer = speechRecognizer
                    if (recognizer != null) {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
                        }
                        recognizer.setRecognitionListener(object : RecognitionListener {
                            override fun onReadyForSpeech(params: Bundle?) { listening = true }
                            override fun onBeginningOfSpeech() {}
                            override fun onRmsChanged(rmsdB: Float) {}
                            override fun onBufferReceived(buffer: ByteArray?) {}
                            override fun onEndOfSpeech() { listening = false }
                            override fun onError(errorCode: Int) { listening = false; error = "Speech recognition error: $errorCode" }
                            override fun onResults(results: Bundle?) { listening = false; draft = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty() }
                            override fun onPartialResults(partialResults: Bundle?) {}
                            override fun onEvent(eventType: Int, params: Bundle?) {}
                        })
                        recognizer.startListening(intent)
                    }
                } else micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }, modifier = Modifier.weight(1f), enabled = !busy) { Text(if (listening) "শুনছি…" else "🎙 কথা বলো") }
            Button(onClick = { sendMessage() }, modifier = Modifier.weight(1f), enabled = !busy) { Text(if (busy) "অপেক্ষা…" else "পাঠাও") }
        }
        Text("কোনো MYRA-নির্ধারিত ১০ মিনিটের সেশন কাউন্টডাউন নেই। Provider-এর নিজস্ব quota/rate limit প্রযোজ্য।", style = MaterialTheme.typography.labelSmall)
    }

    if (showKeyDialog) {
        var keyInput by remember(provider) { mutableStateOf(apiKey) }
        AlertDialog(
            onDismissRequest = { showKeyDialog = false },
            title = { Text("${provider.name} API Key") },
            text = {
                Column {
                    Text(if (provider == Provider.GEMINI) "Google AI Studio থেকে Gemini API Key দাও।" else "Groq Console থেকে Groq API Key দাও।")
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = keyInput, onValueChange = { keyInput = it }, label = { Text("API Key") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    apiKey = keyInput.trim()
                    prefs.edit().putString("api_key_${provider.name}", apiKey).putString("provider", provider.name).apply()
                    showKeyDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showKeyDialog = false }) { Text("পরে") } }
        )
    }
}

private fun askProvider(provider: Provider, key: String, prompt: String): String {
    val endpoint: String
    val payload: JSONObject
    if (provider == Provider.GEMINI) {
        endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=" + java.net.URLEncoder.encode(key, "UTF-8")
        payload = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
    } else {
        endpoint = "https://api.groq.com/openai/v1/chat/completions"
        payload = JSONObject()
            .put("model", "llama-3.3-70b-versatile")
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
    }
    val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 20000
        readTimeout = 60000
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
        if (provider == Provider.GROQ) setRequestProperty("Authorization", "Bearer $key")
    }
    try {
        connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
        val body = stream.bufferedReader().use { it.readText() }
        if (connection.responseCode !in 200..299) throw IllegalStateException("API error ${connection.responseCode}: ${body.take(400)}")
        val json = JSONObject(body)
        return if (provider == Provider.GEMINI) {
            json.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
        } else {
            json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
        }
    } finally { connection.disconnect() }
}
