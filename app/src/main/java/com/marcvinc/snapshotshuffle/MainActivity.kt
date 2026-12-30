package com.marcvinc.snapshotshuffle

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.marcvinc.snapshotshuffle.network.HostServer
import com.marcvinc.snapshotshuffle.ui.theme.SnapshotShuffleTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch



class MainActivity : ComponentActivity() {

    private lateinit var hostServer: HostServer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hostServer = HostServer(cacheDir = cacheDir,port = 5000)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    ServerTestScreen(hostServer = hostServer)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::hostServer.isInitialized) {
            hostServer.stop()
        }
    }
}

@Composable
fun ServerTestScreen(hostServer: HostServer) {
    val isRunning by hostServer.isRunning.collectAsState()
    val scope = rememberCoroutineScope()
    var ipAddress by remember { mutableStateOf(HostServer.getLocalIpAddress() ?: "Nem található") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (isRunning) "Szerver FUT" else "Szerver LEÁLLÍTVA",
            style = MaterialTheme.typography.headlineMedium,
            color = if (isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        )

        Spacer(modifier = Modifier.height(16.dp))

        if (isRunning) {
            Text(text = "Nyisd meg a böngészőben:")
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "http://$ipAddress:5000/ping",
                style = MaterialTheme.typography.titleMedium
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick = {
                scope.launch(Dispatchers.IO) {
                    if (isRunning) {
                        hostServer.stop()
                    } else {
                        ipAddress = HostServer.getLocalIpAddress() ?: "Nem található"
                        hostServer.start()
                    }
                }
            }
        ) {
            Text(text = if (isRunning) "Szerver leállítása" else "Host indítása")
        }
    }
}