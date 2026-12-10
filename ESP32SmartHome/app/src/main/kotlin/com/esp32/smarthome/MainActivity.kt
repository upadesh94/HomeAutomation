package com.esp32.smarthome

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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

private val WarmBg = Brush.verticalGradient(
    colors = listOf(Color(0xFF231914), Color(0xFF472E20), Color(0xFF1A120E))
)
private val GlassBg = Color(0x1FFFFFFF)
private val GlassBorder = Color(0x2EFFFFFF)
private val CreamCard = Color(0xFFFAF5F0)
private val WarmOrange = Color(0xFFEA7E48)
private val TextCream = Color(0xFFF8F1EB)
private val TextMuted = Color(0xFFBFA99B)
private val DarkText = Color(0xFF231914)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                SmartHomeApp()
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
fun SmartHomeApp() {
    val scope = rememberCoroutineScope()
    var espIp by remember { mutableStateOf("10.25.251.117") }
    var showIpDialog by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(EspStatus()) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var lcdLine1 by remember { mutableStateOf("") }
    var lcdLine2 by remember { mutableStateOf("") }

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 84.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (selectedTab) {
                0 -> HomeDashboard(
                    status = status,
                    espIp = espIp,
                    onOpenIp = { showIpDialog = true },
                    onToggleRelay = { ch ->
                        scope.launch {
                            espRequest("http://$espIp/api/relay?ch=$ch&state=toggle")?.let { status = it }
                        }
                    },
                    onToggleBuzzer = {
                        scope.launch {
                            espRequest("http://$espIp/api/buzzer?state=toggle")?.let { status = it }
                        }
                    },
                    onOpenClimate = { selectedTab = 2 }
                )
                1 -> RelaysTab(
                    status = status,
                    onToggleRelay = { ch ->
                        scope.launch {
                            espRequest("http://$espIp/api/relay?ch=$ch&state=toggle")?.let { status = it }
                        }
                    },
                    onAll = { state ->
                        scope.launch {
                            espRequest("http://$espIp/api/all?state=$state")?.let { status = it }
                        }
                    },
                    onBeep = {
                        scope.launch {
                            espRequest("http://$espIp/api/buzzer?state=beep")?.let { status = it }
                        }
                    }
                )
                2 -> ClimateTab(status = status)
                3 -> LcdSettingsTab(
                    espIp = espIp,
                    lcdLine1 = lcdLine1,
                    lcdLine2 = lcdLine2,
                    onLine1Change = { if (it.length <= 16) lcdLine1 = it },
                    onLine2Change = { if (it.length <= 16) lcdLine2 = it },
                    onSendLcd = {
                        scope.launch {
                            val l1 = URLEncoder.encode(lcdLine1, "UTF-8")
                            val l2 = URLEncoder.encode(lcdLine2, "UTF-8")
                            espRequest("http://$espIp/api/lcd?line1=$l1&line2=$l2")?.let { status = it }
                        }
                    },
                    onAutoLcd = {
                        scope.launch {
                            espRequest("http://$espIp/api/lcd?auto=1")?.let { status = it }
                        }
                    },
                    onOpenIp = { showIpDialog = true }
                )
            }
        }

        // Floating Glassmorphic Bottom Navigation Bar
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .fillMaxWidth()
                .height(62.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(Color(0x33FFFFFF))
                .border(1.dp, GlassBorder, RoundedCornerShape(32.dp))
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val tabs = listOf("Home", "Relays", "Climate", "LCD")
            tabs.forEachIndexed { idx, label ->
                val active = selectedTab == idx
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (active) CreamCard else Color.Transparent)
                        .clickable { selectedTab = idx }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) DarkText else TextCream
                    )
                }
            }
        }
    }
}

@Composable
fun HomeDashboard(
    status: EspStatus,
    espIp: String,
    onOpenIp: () -> Unit,
    onToggleRelay: (Int) -> Unit,
    onToggleBuzzer: () -> Unit,
    onOpenClimate: () -> Unit
) {
    // Greeting Header
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = "Welcome Home",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = TextCream
            )
            Text(
                text = "Wi-Fi: X100 • $espIp",
                fontSize = 13.sp,
                color = TextMuted,
                modifier = Modifier.clickable { onOpenIp() }
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(GlassBg)
                .border(1.dp, GlassBorder, RoundedCornerShape(20.dp))
                .clickable { onOpenIp() }
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (status.connected) Color(0xFF4ADE80) else Color(0xFFF87171))
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (status.connected) "Online" else "Offline",
                    fontSize = 12.sp,
                    color = TextCream,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    // Room / Status Pills
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(CreamCard)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text("Living Room", color = DarkText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(GlassBg)
                .border(1.dp, GlassBorder, RoundedCornerShape(20.dp))
                .clickable { onOpenClimate() }
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            val t = status.temp?.let { "${it.toInt()}°C" } ?: "--°C"
            val h = status.humidity?.let { "${it.toInt()}%" } ?: "--%"
            Text("$t • $h", color = TextCream, fontSize = 13.sp)
        }
    }

    // 2x2 Relay Cards
    val pins = listOf(32, 33, 25, 26)
    for (row in 0..1) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            for (col in 0..1) {
                val idx = row * 2 + col
                val isOn = status.relays.getOrElse(idx) { false }
                GlassRelayCard(
                    title = "Relay ${idx + 1}",
                    subtitle = "GPIO ${pins[idx]}",
                    isOn = isOn,
                    onToggle = { onToggleRelay(idx + 1) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // Bottom Row: Buzzer Card + Climate Mini Card
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlassRelayCard(
            title = "Buzzer",
            subtitle = "GPIO 27",
            isOn = status.buzzer,
            onToggle = onToggleBuzzer,
            modifier = Modifier.weight(1f)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(24.dp))
                .background(GlassBg)
                .border(1.dp, GlassBorder, RoundedCornerShape(24.dp))
                .clickable { onOpenClimate() }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Temperature", fontSize = 12.sp, color = TextMuted)
            Text(
                text = status.temp?.let { "${it.toInt()}°C" } ?: "--°C",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = TextCream
            )
            Text(
                text = "Humidity: ${status.humidity?.let { "${it.toInt()}%" } ?: "--%"}",
                fontSize = 12.sp,
                color = WarmOrange,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun GlassRelayCard(
    title: String,
    subtitle: String,
    isOn: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (isOn) CreamCard else GlassBg
    val titleColor = if (isOn) DarkText else TextCream
    val subColor = if (isOn) Color(0xFF786B63) else TextMuted

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(bg)
            .border(1.dp, if (isOn) CreamCard else GlassBorder, RoundedCornerShape(24.dp))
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
                color = if (isOn) WarmOrange else TextMuted
            )
            Switch(
                checked = isOn,
                onCheckedChange = { onToggle() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = WarmOrange,
                    uncheckedThumbColor = TextCream,
                    uncheckedTrackColor = Color(0x33FFFFFF)
                )
            )
        }
        Column {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = titleColor)
            Text(subtitle, fontSize = 12.sp, color = subColor)
        }
    }
}

@Composable
fun RelaysTab(
    status: EspStatus,
    onToggleRelay: (Int) -> Unit,
    onAll: (String) -> Unit,
    onBeep: () -> Unit
) {
    Text("Relays & Buzzer", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextCream)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Button(
            onClick = { onAll("on") },
            colors = ButtonDefaults.buttonColors(containerColor = WarmOrange),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.weight(1f).height(48.dp)
        ) { Text("All ON", fontWeight = FontWeight.Bold) }

        Button(
            onClick = { onAll("off") },
            colors = ButtonDefaults.buttonColors(containerColor = GlassBg),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.weight(1f).height(48.dp)
        ) { Text("All OFF", color = TextCream, fontWeight = FontWeight.Bold) }

        Button(
            onClick = onBeep,
            colors = ButtonDefaults.buttonColors(containerColor = CreamCard),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.weight(1f).height(48.dp)
        ) { Text("Beep", color = DarkText, fontWeight = FontWeight.Bold) }
    }

    val pins = listOf(32, 33, 25, 26)
    for (i in 0..3) {
        GlassRelayCard(
            title = "Relay ${i + 1}",
            subtitle = "GPIO ${pins[i]}",
            isOn = status.relays.getOrElse(i) { false },
            onToggle = { onToggleRelay(i + 1) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun ClimateTab(status: EspStatus) {
    Text("Home Temperature", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextCream)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(GlassBg)
            .border(1.dp, GlassBorder, RoundedCornerShape(28.dp))
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(190.dp)) {
                val tempVal = status.temp ?: 0f
                val sweep = ((tempVal.coerceIn(0f, 50f)) / 50f) * 260f
                Canvas(modifier = Modifier.size(180.dp)) {
                    drawArc(
                        color = Color(0x33FFFFFF),
                        startAngle = 140f,
                        sweepAngle = 260f,
                        useCenter = false,
                        style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        brush = Brush.sweepGradient(listOf(CreamCard, WarmOrange)),
                        startAngle = 140f,
                        sweepAngle = sweep,
                        useCenter = false,
                        style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(126.dp)
                        .clip(CircleShape)
                        .background(CreamCard),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("DHT11", fontSize = 11.sp, color = Color(0xFF786B63))
                        Text(
                            text = status.temp?.let { "${it.toInt()}°C" } ?: "--°C",
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = DarkText
                        )
                    }
                }
            }
            Text(
                text = "Humidity: ${status.humidity?.let { "${it.toInt()}%" } ?: "--%"}",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = WarmOrange
            )
        }
    }
}

@Composable
fun LcdSettingsTab(
    espIp: String,
    lcdLine1: String,
    lcdLine2: String,
    onLine1Change: (String) -> Unit,
    onLine2Change: (String) -> Unit,
    onSendLcd: () -> Unit,
    onAutoLcd: () -> Unit,
    onOpenIp: () -> Unit
) {
    Text("16x2 I2C LCD & Settings", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextCream)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(CreamCard)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Send Custom Text", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = DarkText)
        OutlinedTextField(
            value = lcdLine1,
            onValueChange = onLine1Change,
            label = { Text("Line 1 (max 16 chars)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = lcdLine2,
            onValueChange = onLine2Change,
            label = { Text("Line 2 (max 16 chars)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onSendLcd,
                colors = ButtonDefaults.buttonColors(containerColor = WarmOrange),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) { Text("Send to LCD") }
            Button(
                onClick = onAutoLcd,
                colors = ButtonDefaults.buttonColors(containerColor = DarkText),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) { Text("Auto Mode", color = TextCream) }
        }
    }

    Button(
        onClick = onOpenIp,
        colors = ButtonDefaults.buttonColors(containerColor = GlassBg),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().height(50.dp)
    ) {
        Text("ESP32 IP: $espIp (Tap to Change)", color = TextCream)
    }
}
