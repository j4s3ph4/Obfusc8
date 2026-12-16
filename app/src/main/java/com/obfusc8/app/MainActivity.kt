package com.obfusc8.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val Obfusc8Colors = darkColorScheme(
    primary = Color(0xFFB8A7FF),
    onPrimary = Color(0xFF171321),
    secondary = Color(0xFF91D9CB),
    background = Color(0xFF090A0F),
    surface = Color(0xFF141620),
    surfaceVariant = Color(0xFF202331),
    onSurface = Color(0xFFE9EAF2),
    onSurfaceVariant = Color(0xFFB5B8C8)
)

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

    MaterialTheme(colorScheme = Obfusc8Colors) {
        Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
            Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "OBFUSC8  /  PRIVACY WORKSPACE",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Your data.\nYour control.",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Local-first tools for removing sensitive details before you share.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("●", color = MaterialTheme.colorScheme.secondary)
                            Text("ON-DEVICE PREVIEW", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            "Text redaction",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Find common email addresses and phone-number patterns. Matching is heuristic; inspect the result.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = input,
                            onValueChange = {
                                input = it
                                output = ""
                            },
                            label = { Text("Source text") },
                            placeholder = { Text("Paste text containing sensitive details…") },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp),
                            minLines = 5
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(modifier = Modifier.weight(1f)) {
                                Checkbox(checked = hideEmails, onCheckedChange = { hideEmails = it })
                                Text("Emails", modifier = Modifier.padding(top = 12.dp))
                            }
                            Row(modifier = Modifier.weight(1f)) {
                                Checkbox(checked = hidePhones, onCheckedChange = { hidePhones = it })
                                Text("Phone numbers", modifier = Modifier.padding(top = 12.dp))
                            }
                        }
                        Button(
                            onClick = {
                                output = TextRedactor.redact(input, hideEmails, hidePhones)
                            },
                            enabled = input.isNotBlank() && (hideEmails || hidePhones),
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text("Generate redacted preview", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (output.isNotEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                "REDACTED PREVIEW",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(output, style = MaterialTheme.typography.bodyLarge)
                            OutlinedButton(onClick = { output = "" }) {
                                Text("Clear preview")
                            }
                        }
                    }
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("IN DEVELOPMENT", color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Text("Image raster redaction", fontWeight = FontWeight.SemiBold)
                        Text(
                            "The Rust core now includes bounded RGBA pixelation primitives. Image file import, metadata removal and verified export are not yet connected.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Created by f4lkN Studios  •  Privacy by design",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "A preview is not proof of secure redaction. Never distribute the original when sensitive content must be removed.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
