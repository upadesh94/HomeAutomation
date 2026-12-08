#include <DHT.h>
#include <LiquidCrystal_I2C.h>
#include <WebServer.h>
#include <WiFi.h>
#include <Wire.h>

constexpr uint8_t DHT_PIN = 4;
constexpr uint8_t DHT_TYPE = DHT11;
constexpr uint8_t LCD_COLUMNS = 16;
constexpr uint8_t LCD_ROWS = 2;
constexpr uint32_t DHT_READ_INTERVAL_MS = 2000;

const char* AP_SSID = "ESP32-DHT11";
const char* AP_PASSWORD = "dht11monitor";

DHT dht(DHT_PIN, DHT_TYPE);
LiquidCrystal_I2C* lcd = nullptr;
WebServer server(80);

float temperatureC = NAN;
float humidity = NAN;
uint32_t lastReadMs = 0;
bool sensorReadOk = false;
bool lcdReady = false;
bool customDisplay = false;
bool serverStarted = false;
char customLine1[LCD_COLUMNS + 1] = "Hello";
char customLine2[LCD_COLUMNS + 1] = "ESP32 Monitor";

const char INDEX_HTML[] PROGMEM = R"HTML(
<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>ESP32 DHT11 Monitor</title>
  <style>
    body { font: 16px system-ui, sans-serif; max-width: 38rem; margin: 2rem auto; padding: 0 1rem; color: #172033; }
    h1 { margin-bottom: .3rem; }
    .hint, #status { color: #526078; }
    section { border: 1px solid #d8deea; border-radius: .8rem; margin: 1rem 0; padding: 1rem; }
    .readings { display: grid; grid-template-columns: 1fr 1fr; gap: .8rem; }
    .reading { background: #f3f6fb; border-radius: .6rem; padding: .8rem; }
    .value { display: block; font-size: 1.8rem; font-weight: 650; }
    label { display: block; margin: .8rem 0 .3rem; }
    input { box-sizing: border-box; width: 100%; padding: .65rem; font: inherit; }
    button { border: 0; border-radius: .5rem; padding: .7rem 1rem; margin: .8rem .35rem 0 0; font: inherit; cursor: pointer; color: white; background: #2457a7; }
    button.secondary { background: #596579; }
  </style>
</head>
<body>
  <h1>ESP32 DHT11 Monitor</h1>
  <p class="hint">Live sensor readings update every 2 seconds.</p>
  <section>
    <h2>Sensor output</h2>
    <div class="readings">
      <div class="reading">Temperature<span id="temperature" class="value">--</span></div>
      <div class="reading">Humidity<span id="humidity" class="value">--</span></div>
    </div>
    <p id="status" role="status">Waiting for sensor reading...</p>
    <button id="check" type="button">Check DHT11 output</button>
  </section>
  <section>
    <h2>LCD display</h2>
    <p class="hint">Set the display name and second line (up to 16 printable characters each).</p>
    <form id="display-form">
      <label for="line1">Display name</label>
      <input id="line1" name="line1" maxlength="16" value="Hello" required>
      <label for="line2">Line 2</label>
      <input id="line2" name="line2" maxlength="16" value="ESP32 Monitor" required>
      <button type="submit">Update LCD</button>
      <button id="sensor-display" class="secondary" type="button">Show sensor data on LCD</button>
    </form>
    <p id="display-status" role="status"></p>
  </section>
  <script>
    const temperature = document.getElementById("temperature");
    const humidity = document.getElementById("humidity");
    const status = document.getElementById("status");
    const displayStatus = document.getElementById("display-status");

    async function checkSensor() {
      try {
        const response = await fetch("/api/sensor", { cache: "no-store" });
        const result = await response.json();
        if (!response.ok || !result.ok) throw new Error(result.error || `HTTP ${response.status}`);
        temperature.textContent = `${result.temperatureC.toFixed(1)} °C`;
        humidity.textContent = `${result.humidity.toFixed(1)} %`;
        status.textContent = "DHT11 is reading successfully.";
      } catch (error) {
        temperature.textContent = "--";
        humidity.textContent = "--";
        status.textContent = `Sensor error: ${error.message}`;
      }
    }

    document.getElementById("check").addEventListener("click", checkSensor);
    document.getElementById("display-form").addEventListener("submit", async (event) => {
      event.preventDefault();
      const body = new URLSearchParams(new FormData(event.currentTarget));
      try {
        const response = await fetch("/api/display", { method: "POST", body });
        const result = await response.json();
        if (!response.ok) throw new Error(result.error || `HTTP ${response.status}`);
        displayStatus.textContent = "LCD display updated.";
      } catch (error) {
        displayStatus.textContent = `Could not update LCD: ${error.message}`;
      }
    });

    document.getElementById("sensor-display").addEventListener("click", async () => {
      try {
        const response = await fetch("/api/display/default", { method: "POST" });
        if (!response.ok) throw new Error(`HTTP ${response.status}`);
        displayStatus.textContent = "LCD is showing sensor data again.";
      } catch (error) {
        displayStatus.textContent = `Could not update LCD: ${error.message}`;
      }
    });

    checkSensor();
    setInterval(checkSensor, 2000);
  </script>
</body>
</html>
)HTML";

bool initializeLcd() {
  constexpr uint8_t addressRanges[][2] = {{0x20, 0x27}, {0x38, 0x3F}};
  Wire.begin();

  for (const auto& range : addressRanges) {
    for (uint8_t address = range[0]; address <= range[1]; ++address) {
      Wire.beginTransmission(address);
      if (Wire.endTransmission() != 0) {
        continue;
      }

      lcd = new LiquidCrystal_I2C(address, LCD_COLUMNS, LCD_ROWS);
      lcd->init();
      lcd->backlight();
      lcdReady = true;
      Serial.printf("LCD detected at I2C address 0x%02X\n", address);
      return true;
    }
  }

  Serial.println("LCD not found at common I2C backpack addresses; check wiring and contrast");
  return false;
}

void showStatus(const char* line1, const char* line2) {
  if (!lcdReady) {
    return;
  }

  lcd->clear();
  lcd->setCursor(0, 0);
  lcd->print(line1);
  lcd->setCursor(0, 1);
  lcd->print(line2);
}

void showSensorOnLcd() {
  if (!lcdReady || customDisplay) {
    return;
  }

  if (!sensorReadOk) {
    showStatus("DHT11 Error", "Check sensor");
    return;
  }

  char temperatureLine[LCD_COLUMNS + 1];
  char humidityLine[LCD_COLUMNS + 1];
  snprintf(temperatureLine, sizeof(temperatureLine), "Temp: %.1f C", temperatureC);
  snprintf(humidityLine, sizeof(humidityLine), "Humidity: %.1f%%", humidity);
  showStatus(temperatureLine, humidityLine);
}

void readDht11() {
  lastReadMs = millis();
  const float newHumidity = dht.readHumidity();
  const float newTemperatureC = dht.readTemperature();

  if (isnan(newHumidity) || isnan(newTemperatureC)) {
    sensorReadOk = false;
    showSensorOnLcd();
    Serial.println("Failed to read from DHT11");
    return;
  }

  humidity = newHumidity;
  temperatureC = newTemperatureC;
  sensorReadOk = true;
  showSensorOnLcd();

  Serial.printf("Temperature: %.1f C, Humidity: %.1f%%\n",
                temperatureC, humidity);
}

void sendSensorState() {
  if (!sensorReadOk) {
    server.send(503, "application/json", "{\"ok\":false,\"error\":\"DHT11 read failed; check sensor wiring\"}");
    return;
  }

  String response = "{\"ok\":true,\"temperatureC\":";
  response += String(temperatureC, 1);
  response += ",\"humidity\":";
  response += String(humidity, 1);
  response += "}";
  server.send(200, "application/json", response);
}

bool isPrintableLine(const String& line) {
  if (line.length() > LCD_COLUMNS) {
    return false;
  }

  for (size_t i = 0; i < line.length(); ++i) {
    if (line[i] < 32 || line[i] > 126) {
      return false;
    }
  }
  return true;
}

void handleDisplayUpdate() {
  if (!lcdReady) {
    server.send(503, "application/json", "{\"error\":\"LCD not detected; check I2C wiring and contrast\"}");
    return;
  }

  if (!server.hasArg("line1") || !server.hasArg("line2")) {
    server.send(400, "application/json", "{\"error\":\"both LCD lines are required\"}");
    return;
  }

  const String line1 = server.arg("line1");
  const String line2 = server.arg("line2");
  if (!isPrintableLine(line1) || !isPrintableLine(line2)) {
    server.send(400, "application/json", "{\"error\":\"each line must contain at most 16 printable characters\"}");
    return;
  }

  line1.toCharArray(customLine1, sizeof(customLine1));
  line2.toCharArray(customLine2, sizeof(customLine2));
  customDisplay = true;
  showStatus(customLine1, customLine2);
  server.send(200, "application/json", "{\"ok\":true}");
}

void setupWebServer() {
  server.on("/", HTTP_GET, []() {
    Serial.println("HTTP GET /");
    server.sendHeader("Cache-Control", "no-store");
    server.send(200, "text/html; charset=utf-8", FPSTR(INDEX_HTML));
  });
  server.on("/health", HTTP_GET, []() {
    Serial.println("HTTP GET /health");
    server.send(200, "text/plain", "ESP32 web server is working");
  });
  server.on("/api/sensor", HTTP_GET, sendSensorState);
  server.on("/api/display", HTTP_POST, handleDisplayUpdate);
  server.on("/api/display/default", HTTP_POST, []() {
    if (!lcdReady) {
      server.send(503, "application/json", "{\"error\":\"LCD not detected; check I2C wiring and contrast\"}");
      return;
    }
    customDisplay = false;
    showSensorOnLcd();
    server.send(200, "application/json", "{\"ok\":true}");
  });
  server.onNotFound([]() {
    server.send(404, "application/json", "{\"error\":\"not found\"}");
  });
  server.begin();
  serverStarted = true;
  Serial.println("HTTP server started on port 80");
}

void setup() {
  Serial.begin(115200);
  Serial.println("ESP32 DHT11 LCD Web Monitor");

  if (initializeLcd()) {
    showStatus("DHT11 Monitor", "Starting...");
  }

  dht.begin();
  delay(2000);
  readDht11();

  WiFi.mode(WIFI_AP);
  Serial.println("Starting Wi-Fi access point...");
  if (!WiFi.softAP(AP_SSID, AP_PASSWORD)) {
    Serial.println("Failed to start Wi-Fi access point");
    showStatus("Wi-Fi AP Error", "Restart device");
    return;
  }

  setupWebServer();
  Serial.print("Connect to Wi-Fi: ");
  Serial.println(AP_SSID);
  Serial.print("Password: ");
  Serial.println(AP_PASSWORD);
  Serial.print("Open http://");
  Serial.println(WiFi.softAPIP());
  Serial.print("Health check: http://");
  Serial.print(WiFi.softAPIP());
  Serial.println("/health");
}

void loop() {
  if (serverStarted) {
    server.handleClient();
  }

  const uint32_t now = millis();
  if (now - lastReadMs >= DHT_READ_INTERVAL_MS) {
    readDht11();
  }
}
