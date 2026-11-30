package com.universaltranslator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import com.universaltranslator.preferences.UserPreferences
import com.universaltranslator.di.AppContainer
import com.universaltranslator.ui.theme.UniversalTranslatorTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.cancelChildren
import androidx.compose.runtime.MutableState

@OptIn(ExperimentalMaterial3Api::class)
class SettingsActivity : ComponentActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var userPreferences: UserPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val appContainer = (application as UniversalTranslatorApplication).getAppContainer()
        userPreferences = appContainer.userPreferences

        setContent {
            UniversalTranslatorTheme {
                SettingsScreen(
                    onBackPressed = { finish() }
                )
            }
        }
    }

    override fun onDestroy() {
        scope.coroutineContext.cancelChildren()
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBackPressed: () -> Unit) {
    val context = LocalContext.current
    val appContainer = (context.applicationContext as UniversalTranslatorApplication).getAppContainer()
    val userPreferences = appContainer.userPreferences
    val coroutineScope = rememberCoroutineScope()

    var backendUrl by remember { mutableStateOf("") }
    var authToken by remember { mutableStateOf("") }
    var targetLanguage by remember { mutableStateOf("en") }

    // Load current values
    androidx.compose.runtime.LaunchedEffect(Unit) {
        backendUrl = userPreferences.backendUrl.first() ?: "ws://10.0.2.2:8000"
        authToken = userPreferences.authToken.first() ?: ""
        targetLanguage = userPreferences.targetLanguage.first() ?: "en"
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Color.White) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top App Bar
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White),
                navigationIcon = {
                    IconButton(onClick = onBackPressed) {
                        Icon(imageVector = Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )

            // Settings Content
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                // Backend Configuration
                Card(modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Backend Configuration", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                        Divider(modifier = Modifier.padding(vertical = 12.dp), color = Color.LightGray)

                        // Backend URL
                        Text("WebSocket Backend URL", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.DarkGray)
                        TextField(
                            value = backendUrl,
                            onValueChange = { backendUrl = it },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            label = { Text("wss://your-backend.railway.app", color = Color.Gray) },
                            singleLine = true
                        )

                        // Auth Token
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))
                        Text("Auth Token (JWT)", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.DarkGray)
                        TextField(
                            value = authToken,
                            onValueChange = { authToken = it },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            label = { Text("Enter JWT token", color = Color.Gray) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation()
                        )

                        // Target Language
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))
                        Text("Target Language", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.DarkGray)
                        TextField(
                            value = targetLanguage,
                            onValueChange = { targetLanguage = it },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            label = { Text("en, es, fr, de, ja, zh, etc.", color = Color.Gray) },
                            singleLine = true
                        )

                        // Save Button
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(24.dp))
                        androidx.compose.material3.Button(
                            onClick = {
                                coroutineScope.launch {
                                    userPreferences.setBackendUrl(backendUrl)
                                    userPreferences.setAuthToken(authToken)
                                    userPreferences.setTargetLanguage(targetLanguage)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = Color.Black
                            )
                        ) {
                            Text("Save Settings", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White)
                        }
                    }
                }

                // Info Card
                Card(modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("About", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                        Divider(modifier = Modifier.padding(vertical = 12.dp), color = Color.LightGray)
                        Text("UniversalTranslator v1.0.0", fontSize = 14.sp, color = Color.DarkGray)
                        Text("Real-time speech translation with floating subtitles", fontSize = 14.sp, color = Color.Gray, modifier = Modifier.padding(top = 4.dp))
                        Text("Backend: FastAPI + WebSocket", fontSize = 14.sp, color = Color.Gray, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}