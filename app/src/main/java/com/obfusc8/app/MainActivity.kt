package com.obfusc8.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Obfusc8Screen() }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun Obfusc8Screen() {
    var input by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var hideEmails by remember { mutableStateOf(true) }
    var hidePhones by remember { mutableStateOf(true) }
    MaterialTheme {
        Scaffold(topBar = { TopAppBar(title = { Text("Obfusc8") }) }) { padding ->
            Column(Modifier.padding(padding).padding(20.dp).fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Private redaction workspace", style = MaterialTheme.typography.headlineSmall)
                Text("Redact sensitive text locally before sharing. Original text stays unchanged.")
                OutlinedTextField(value = input, onValueChange = { input = it }, label = { Text("Paste text to redact") }, modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row { Checkbox(hideEmails, { hideEmails = it }); Text("Emails") }
                    Row { Checkbox(hidePhones, { hidePhones = it }); Text("Phone numbers") }
                }
                Button(onClick = { output = TextRedactor.redact(input, hideEmails, hidePhones) }, modifier = Modifier.fillMaxWidth()) { Text("Redact text") }
                if (output.isNotEmpty()) {
                    Text("Redacted preview", style = MaterialTheme.typography.titleMedium)
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
                        Text(output, Modifier.fillMaxWidth().padding(14.dp))
                    }
                    OutlinedButton(onClick = { output = "" }) { Text("Clear preview") }
                }
                Text("Images, audio, video, biometric/PIN lock and encrypted vault are planned modules; they are not implemented in this starter.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
