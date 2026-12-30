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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val AppBackground = Color(0xFF070B13)
private val NavyPanel = Color(0xFF101A2A)
private val NavyPanelRaised = Color(0xFF15243A)
private val BlueAccent = Color(0xFF438BFF)
private val MainText = Color(0xFFF4F7FC)
private val MutedText = Color(0xFF8998AC)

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

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = BlueAccent,
            onPrimary = Color.White,
            background = AppBackground,
            surface = NavyPanel
        )
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = AppBackground) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            "SAI2K",
                            color = BlueAccent,
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            "PORTRAIT EDITOR",
                            color = MainText,
                            style = MaterialTheme.typography.headlineSmall
                        )
                    }
                    Surface(
                        color = NavyPanelRaised,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            "BETA 1.0",
                            color = Color(0xFFB8D4FF),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                Text(
                    "NBA 2K20 MOBILE  •  PORTRAIT WORKSPACE",
                    color = MutedText,
                    style = MaterialTheme.typography.labelSmall
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(NavyPanel, RoundedCornerShape(22.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("01  /  SOURCE FILE", color = BlueAccent, style = MaterialTheme.typography.labelMedium)
                    Text("PORTRAIT.CDF", color = MainText, style = MaterialTheme.typography.titleLarge)
                    Text(cdfName, color = MutedText, style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = { picker.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BlueAccent)
                    ) {
                        Text("OPEN PORTRAIT.CDF", color = Color.White)
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(NavyPanel, RoundedCornerShape(22.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("02  /  EDITOR TOOLS", color = BlueAccent, style = MaterialTheme.typography.labelMedium)
                    Text("Portrait workspace", color = MainText, style = MaterialTheme.typography.titleLarge)
                    ToolRow("PORTRAIT DATABASE", "View indexed portrait records")
                    ToolRow("SEARCH PLAYER CODE", "Find a player by code")
                    ToolRow("BROWSE PORTRAITS", "Preview portraits from the CDF")
                    ToolRow("REBUILD & EXPORT", "Create an updated CDF file")
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = NavyPanelRaised,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("CURRENT STATUS", color = BlueAccent, style = MaterialTheme.typography.labelSmall)
                        Text(status, color = MainText, style = MaterialTheme.typography.bodySmall)
                    }
                }

                Text(
                    "Build 1 is the native APK foundation. Original CDF data is not modified.",
                    color = MutedText,
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun ToolRow(title: String, subtitle: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NavyPanelRaised, RoundedCornerShape(14.dp))
            .padding(13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(title, color = MainText, style = MaterialTheme.typography.labelLarge)
            Text(subtitle, color = MutedText, style = MaterialTheme.typography.bodySmall)
        }
        Text("›", color = BlueAccent, style = MaterialTheme.typography.headlineSmall)
    }
}
