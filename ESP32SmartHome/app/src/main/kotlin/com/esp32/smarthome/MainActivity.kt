package com.esp32.smarthome

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class EspStatus(
    val connected: Boolean = false,
    val ip: String = "10.25.251.117",
    val relays: List<Boolean> = listOf(false, false, false, false),
    val buzzer: Boolean = false,
    val temp: Float? = null,
    val humidity: Float? = null
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                SmartHomeScreen()
            }
        }
    }
}

suspend fun espRequest(urlString: String): EspStatus? = withContext(Dispatchers.IO) {
    try {
        val url = URL(urlString)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 2500
            readTimeout = 2500
        }
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        val json = JSONObject(body)
        val arr = json.getJSONArray("relays")
        val relays = List(4) { i -> arr.optBoolean(i, false) }
        val temp = if (json.isNull("temp")) null else json.getDouble("temp").toFloat()
        val hum = if (json.isNull("humidity")) null else json.getDouble("humidity").toFloat()
        EspStatus(
            connected = true,
            ip = json.optString("ip", "10.25.251.117"),
            relays = relays,
            buzzer = json.optBoolean("buzzer", false),
            temp = temp,
            humidity = hum
        )
    } catch (_: Exception) {
        null
    }
}

@Composable
fun SmartHomeScreen() {
    val scope = rememberCoroutineScope()
    var espIp by remember { mutableStateOf("10.25.251.117") }
    var showIpDialog by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(EspStatus()) }
    var lcdLine1 by remember { mutableStateOf("") }
    var lcdLine2 by remember { mutableStateOf("") }

    val bgGradient = Brush.verticalGradient(
        colors = listOf(Color(0xFFF3F6FB), Color(0xFFE6ECF5))
    )

    // Poll ESP32 every 3 seconds
    LaunchedEffect(espIp) {
        while (true) {
            val res = espRequest("http://$espIp/api/status")
            status = res ?: status.copy(connected = false)
            delay(3000)
        }
    }

    if (showIpDialog) {
        var tempIp by remember { mutableStateOf(espIp) }
        AlertDialog(
            onDismissRequest = { showIpDialog = false },
            title = { Text("ESP32 IP Address") },
            text = {
                OutlinedTextField(
                    value = tempIp,
                    onValueChange = { tempIp = it },
                    singleLine = true,
                    label = { Text("IP Address") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    espIp = tempIp.trim()
                    showIpDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showIpDialog = false }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgGradient)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "My Home",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1E293B)
                )
                Text(
                    text = "WiFi: X100 • $espIp",
                    fontSize = 13.sp,
                    color = Color(0xFF64748B),
                    modifier = Modifier.clickable { showIpDialog = true }
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .shadow(6.dp, RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White)
                    .clickable { showIpDialog = true }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (status.connected) Color(0xFF22C55E) else Color(0xFFEF4444))
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (status.connected) "Online" else "Offline",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF334155)
                )
            }
        }

        // Climate / DHT11 Dial Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(12.dp, RoundedCornerShape(28.dp), ambientColor = Color(0x22000000))
                .clip(RoundedCornerShape(28.dp))
                .background(Color.White)
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Circular Temperature Ring
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(130.dp)
                ) {
                    val tempVal = status.temp ?: 0f
                    val sweep = ((tempVal.coerceIn(0f, 50f)) / 50f) * 260f
                    Canvas(modifier = Modifier.size(120.dp)) {
                        drawArc(
                            color = Color(0xFFE2E8F0),
                            startAngle = 140f,
                            sweepAngle = 260f,
                            useCenter = false,
                            style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                        )
                        drawArc(
                            brush = Brush.sweepGradient(
                                listOf(Color(0xFF2DD4BF), Color(0xFF3B82F6), Color(0xFF8B5CF6))
                            ),
                            startAngle = 140f,
                            sweepAngle = sweep,
                            useCenter = false,
                            style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = status.temp?.let { "${it.toInt()}°" } ?: "--°",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0F172A)
                        )
                        Text(
                            text = "Temp",
                            fontSize = 12.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(start = 12.dp)
                ) {
                    Text(
                        text = "CLIMATE (DHT11)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF94A3B8)
                    )
                    Column {
                        Text(
                            text = status.humidity?.let { "${it.toInt()}%" } ?: "--%",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF3B82F6)
                        )
                        Text("Humidity", fontSize = 12.sp, color = Color(0xFF64748B))
                    }
                    val activeCount = status.relays.count { it }
                    Text(
                        text = "$activeCount of 4 Relays ON",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF22C55E)
                    )
                }
            }
        }

        // Quick Controls Pill (All ON / All OFF / Buzzer)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    scope.launch {
                        espRequest("http://$espIp/api/all?state=on")?.let { status = it }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E)),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Text("All ON", fontWeight = FontWeight.SemiBold)
            }
            Button(
                onClick = {
                    scope.launch {
                        espRequest("http://$espIp/api/all?state=off")?.let { status = it }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Text("All OFF", fontWeight = FontWeight.SemiBold)
            }
            Button(
                onClick = {
                    scope.launch {
                        espRequest("http://$espIp/api/buzzer?state=beep")?.let { status = it }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Text("Beep", fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A))
            }
        }

        // 4-Channel Relay Grid
        Text(
            text = "Devices",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF1E293B)
        )

        val pins = listOf(32, 33, 25, 26)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (row in 0..1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    for (col in 0..1) {
                        val idx = row * 2 + col
                        val isOn = status.relays.getOrElse(idx) { false }
                        RelayCard(
                            title = "Relay ${idx + 1}",
                            subtitle = "GPIO ${pins[idx]}",
                            isOn = isOn,
                            onToggle = {
                                scope.launch {
                                    espRequest("http://$espIp/api/relay?ch=${idx + 1}&state=toggle")
                                        ?.let { status = it }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Buzzer Toggle Card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(8.dp, RoundedCornerShape(22.dp), ambientColor = Color(0x18000000))
                .clip(RoundedCornerShape(22.dp))
                .background(if (status.buzzer) Color(0xFF7C3AED) else Color.White)
                .clickable {
                    scope.launch {
                        espRequest("http://$espIp/api/buzzer?state=toggle")?.let { status = it }
                    }
                }
                .padding(18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Buzzer",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (status.buzzer) Color.White else Color(0xFF1E293B)
                )
                Text(
                    text = "GPIO 27",
                    fontSize = 12.sp,
                    color = if (status.buzzer) Color(0xFFE9D5FF) else Color(0xFF64748B)
                )
            }
            Switch(
                checked = status.buzzer,
                onCheckedChange = {
                    scope.launch {
                        espRequest("http://$espIp/api/buzzer?state=toggle")?.let { status = it }
                    }
                }
            )
        }

        // 16x2 LCD Controller Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(8.dp, RoundedCornerShape(24.dp), ambientColor = Color(0x18000000))
                .clip(RoundedCornerShape(24.dp))
                .background(Color.White)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "16x2 I2C LCD",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1E293B)
            )
            OutlinedTextField(
                value = lcdLine1,
                onValueChange = { if (it.length <= 16) lcdLine1 = it },
                label = { Text("Line 1 (max 16 chars)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = lcdLine2,
                onValueChange = { if (it.length <= 16) lcdLine2 = it },
                label = { Text("Line 2 (max 16 chars)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        scope.launch {
                            val l1 = URLEncoder.encode(lcdLine1, "UTF-8")
                            val l2 = URLEncoder.encode(lcdLine2, "UTF-8")
                            espRequest("http://$espIp/api/lcd?line1=$l1&line2=$l2")
                                ?.let { status = it }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Send to LCD")
                }
                Button(
                    onClick = {
                        scope.launch {
                            espRequest("http://$espIp/api/lcd?auto=1")?.let { status = it }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Auto Mode")
                }
            }
        }
    }
}

@Composable
fun RelayCard(
    title: String,
    subtitle: String,
    isOn: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardBrush = if (isOn) {
        Brush.linearGradient(listOf(Color(0xFF7C3AED), Color(0xFF6366F1)))
    } else {
        Brush.linearGradient(listOf(Color.White, Color.White))
    }

    Column(
        modifier = modifier
            .shadow(10.dp, RoundedCornerShape(24.dp), ambientColor = Color(0x18000000))
            .clip(RoundedCornerShape(24.dp))
            .background(cardBrush)
            .clickable { onToggle() }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isOn) "ON" else "OFF",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (isOn) Color.White else Color(0xFF94A3B8)
            )
            Switch(
                checked = isOn,
                onCheckedChange = { onToggle() }
            )
        }
        Column {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = if (isOn) Color.White else Color(0xFF1E293B)
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = if (isOn) Color(0xFFE0E7FF) else Color(0xFF64748B)
            )
        }
    }
}
