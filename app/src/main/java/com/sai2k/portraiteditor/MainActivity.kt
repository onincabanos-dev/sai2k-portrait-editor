package com.sai2k.portraiteditor

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PortraitEditorApp() }
    }
}

@Composable
private fun PortraitEditorApp() {
    var cdfName by remember { mutableStateOf("No PORTRAIT.CDF selected") }
    var status by remember { mutableStateOf("Select your game PORTRAIT.CDF to begin.") }
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            cdfName = uri.lastPathSegment ?: "PORTRAIT.CDF selected"
            status = "File selected. CDF reader integration is the next development step."
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFF9AA7B8),
        background = Color(0xFF090B0F),
        surface = Color(0xFF171B22)
    )) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF090B0F)) {
            Column(
                modifier = Modifier.fillMaxSize().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Spacer(Modifier.height(12.dp))
                Text("SAI2K", style = MaterialTheme.typography.labelLarge, color = Color(0xFF9AA7B8))
                Text("PORTRAIT EDITOR", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                Text("NBA 2K20 MOBILE · BETA 1.0", color = Color(0xFF8B929D), style = MaterialTheme.typography.labelSmall)

                Column(
                    modifier = Modifier.fillMaxWidth()
                        .background(Color(0xFF171B22), RoundedCornerShape(18.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("PORTRAIT.CDF", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Text(cdfName, color = Color(0xFF9AA1AC))
                    Button(
                        onClick = { picker.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF303947))
                    ) { Text("OPEN PORTRAIT.CDF") }
                }

                Column(
                    modifier = Modifier.fillMaxWidth()
                        .background(Color(0xFF171B22), RoundedCornerShape(18.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("TOOLS", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    ToolRow("PORTRAIT DATABASE", "Available after CDF reader integration")
                    ToolRow("SEARCH PLAYER CODE", "Search indexed portrait records")
                    ToolRow("BROWSE PORTRAITS", "Preview available portraits")
                    ToolRow("REBUILD & EXPORT CDF", "Coming after verified record mapping")
                }

                Text(status, color = Color(0xFF9AA1AC), style = MaterialTheme.typography.bodySmall)
                Text(
                    "Build 1 is the native APK foundation. Original CDF data is not modified.",
                    color = Color(0xFF69717D),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun ToolRow(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, color = Color(0xFFE4E7EB), style = MaterialTheme.typography.labelLarge)
        Text(subtitle, color = Color(0xFF7F8792), style = MaterialTheme.typography.bodySmall)
    }
}
