#include <WiFi.h>
#include <WebServer.h>
#include <Wire.h>
#include <LiquidCrystal_I2C.h>
#include <DHT.h>

// WiFi credentials
const char* WIFI_SSID = "X100";
const char* WIFI_PASS = "123457890";

// 4-Channel Relay GPIO pins
const int RELAY_PINS[4] = {32, 33, 25, 26};
const bool RELAY_ACTIVE_LOW = true;
bool relayStates[4] = {false, false, false, false};

// Buzzer GPIO pin
const int BUZZER_PIN = 27;
bool buzzerState = false;

// DHT11 Sensor
#define DHTPIN 4
#define DHTTYPE DHT11
DHT dht(DHTPIN, DHTTYPE);
float currentTemp = NAN;
float currentHum = NAN;
unsigned long lastDhtRead = 0;

// 16x2 I2C LCD (SDA=21, SCL=22, address 0x27)
LiquidCrystal_I2C lcd(0x27, 16, 2);
bool lcdCustomMode = false;
String lcdLine1 = "ESP32 Ready";
String lcdLine2 = "Connecting...";

WebServer server(80);

void applyRelay(int index, bool on) {
  if (index < 0 || index >= 4) return;
  relayStates[index] = on;
  int level = RELAY_ACTIVE_LOW ? (on ? LOW : HIGH) : (on ? HIGH : LOW);
  digitalWrite(RELAY_PINS[index], level);
}

void applyBuzzer(bool on) {
  buzzerState = on;
  digitalWrite(BUZZER_PIN, on ? HIGH : LOW);
}

void printPaddedLine(int row, const String& text) {
  String s = text;
  if (s.length() > 16) s = s.substring(0, 16);
  while (s.length() < 16) s += " ";
  lcd.setCursor(0, row);
  lcd.print(s);
}

void updateLcdDisplay() {
  printPaddedLine(0, lcdLine1);
  printPaddedLine(1, lcdLine2);
}

void updateLcdAuto() {
  if (lcdCustomMode) return;
  if (isnan(currentTemp) || isnan(currentHum)) {
    lcdLine1 = "DHT11: Reading..";
  } else {
    lcdLine1 = "T:" + String(currentTemp, 1) + "C H:" + String(currentHum, 0) + "%";
  }
  String rStr = "R:";
  for (int i = 0; i < 4; i++) {
    rStr += relayStates[i] ? "1" : "0";
  }
  rStr += buzzerState ? " B:1" : " B:0";
  lcdLine2 = rStr;
  updateLcdDisplay();
}

void sendCorsHeaders() {
  server.sendHeader("Access-Control-Allow-Origin", "*");
  server.sendHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
  server.sendHeader("Access-Control-Allow-Headers", "Content-Type");
}

void handleOptions() {
  sendCorsHeaders();
  server.send(204);
}

String escapeJson(const String& s) {
  String out = "";
  for (unsigned int i = 0; i < s.length(); i++) {
    char c = s.charAt(i);
    if (c == '\"') out += "\\\"";
    else if (c == '\\') out += "\\\\";
    else out += c;
  }
  return out;
}

String buildStatusJson() {
  String json = "{";
  json += "\"ip\":\"" + WiFi.localIP().toString() + "\",";
  json += "\"relays\":[";
  for (int i = 0; i < 4; i++) {
    json += relayStates[i] ? "true" : "false";
    if (i < 3) json += ",";
  }
  json += "],";
  json += "\"buzzer\":" + String(buzzerState ? "true" : "false") + ",";
  json += "\"temp\":" + (isnan(currentTemp) ? String("null") : String(currentTemp, 1)) + ",";
  json += "\"humidity\":" + (isnan(currentHum) ? String("null") : String(currentHum, 1)) + ",";
  json += "\"lcdCustom\":" + String(lcdCustomMode ? "true" : "false") + ",";
  json += "\"lcdLine1\":\"" + escapeJson(lcdLine1) + "\",";
  json += "\"lcdLine2\":\"" + escapeJson(lcdLine2) + "\"";
  json += "}";
  return json;
}

void handleStatus() {
  sendCorsHeaders();
  server.send(200, "application/json", buildStatusJson());
}

void handleRelay() {
  sendCorsHeaders();
  if (!server.hasArg("ch") || !server.hasArg("state")) {
    server.send(400, "application/json", "{\"error\":\"Missing ch or state parameter\"}");
    return;
  }

  int ch = server.arg("ch").toInt();
  if (ch < 1 || ch > 4) {
    server.send(400, "application/json", "{\"error\":\"ch must be 1..4\"}");
    return;
  }

  int idx = ch - 1;
  String state = server.arg("state");
  state.toLowerCase();

  if (state == "on" || state == "1" || state == "true") {
    applyRelay(idx, true);
  } else if (state == "off" || state == "0" || state == "false") {
    applyRelay(idx, false);
  } else if (state == "toggle") {
    applyRelay(idx, !relayStates[idx]);
  } else {
    server.send(400, "application/json", "{\"error\":\"state must be on, off, or toggle\"}");
    return;
  }

  updateLcdAuto();
  server.send(200, "application/json", buildStatusJson());
}

void handleAll() {
  sendCorsHeaders();
  if (!server.hasArg("state")) {
    server.send(400, "application/json", "{\"error\":\"Missing state parameter\"}");
    return;
  }

  String state = server.arg("state");
  state.toLowerCase();
  bool on = (state == "on" || state == "1" || state == "true");

  for (int i = 0; i < 4; i++) {
    applyRelay(i, on);
  }

  updateLcdAuto();
  server.send(200, "application/json", buildStatusJson());
}

void handleBuzzer() {
  sendCorsHeaders();
  if (!server.hasArg("state")) {
    server.send(400, "application/json", "{\"error\":\"Missing state parameter\"}");
    return;
  }

  String state = server.arg("state");
  state.toLowerCase();

  if (state == "on" || state == "1" || state == "true") {
    applyBuzzer(true);
  } else if (state == "off" || state == "0" || state == "false") {
    applyBuzzer(false);
  } else if (state == "toggle") {
    applyBuzzer(!buzzerState);
  } else if (state == "beep") {
    applyBuzzer(true);
    delay(200);
    applyBuzzer(false);
  } else {
    server.send(400, "application/json", "{\"error\":\"Invalid buzzer state\"}");
    return;
  }

  updateLcdAuto();
  server.send(200, "application/json", buildStatusJson());
}

void handleLcd() {
  sendCorsHeaders();
  if (server.hasArg("auto") && server.arg("auto") == "1") {
    lcdCustomMode = false;
    updateLcdAuto();
    server.send(200, "application/json", buildStatusJson());
    return;
  }

  lcdCustomMode = true;
  if (server.hasArg("line1")) lcdLine1 = server.arg("line1");
  if (server.hasArg("line2")) lcdLine2 = server.arg("line2");
  updateLcdDisplay();
  server.send(200, "application/json", buildStatusJson());
}

void handleRoot() {
  sendCorsHeaders();
  String html = "<!DOCTYPE html><html><head><meta charset='UTF-8'>"
                "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                "<title>ESP32 Smart Controller</title></head>"
                "<body style='font-family:sans-serif;text-align:center;padding:24px;'>"
                "<h2>ESP32 Smart Controller</h2>"
                "<p>IP: " + WiFi.localIP().toString() + "</p>"
                "<p>Use <code>relay_control.html</code> to control Relays, LCD, DHT11, and Buzzer.</p>"
                "</body></html>";
  server.send(200, "text/html", html);
}

void setup() {
  Serial.begin(115200);

  // Initialize Relays
  for (int i = 0; i < 4; i++) {
    pinMode(RELAY_PINS[i], OUTPUT);
    applyRelay(i, false);
  }

  // Initialize Buzzer
  pinMode(BUZZER_PIN, OUTPUT);
  applyBuzzer(false);

  // Initialize DHT11
  dht.begin();

  // Initialize 16x2 I2C LCD
  Wire.begin(21, 22);
  lcd.init();
  lcd.backlight();
  updateLcdDisplay();

  // Connect to WiFi
  WiFi.mode(WIFI_STA);
  WiFi.begin(WIFI_SSID, WIFI_PASS);
  Serial.print("Connecting to WiFi ");
  Serial.print(WIFI_SSID);

  while (WiFi.status() != WL_CONNECTED) {
    delay(500);
    Serial.print(".");
  }

  Serial.println("\nWiFi connected!");
  Serial.print("ESP32 IP Address: ");
  Serial.println(WiFi.localIP());

  lcdLine1 = "WiFi Connected";
  lcdLine2 = WiFi.localIP().toString();
  updateLcdDisplay();

  // Web server routes
  server.on("/", HTTP_GET, handleRoot);
  server.on("/api/status", HTTP_GET, handleStatus);
  server.on("/api/relay", HTTP_GET, handleRelay);
  server.on("/api/all", HTTP_GET, handleAll);
  server.on("/api/buzzer", HTTP_GET, handleBuzzer);
  server.on("/api/lcd", HTTP_GET, handleLcd);

  server.on("/api/status", HTTP_OPTIONS, handleOptions);
  server.on("/api/relay", HTTP_OPTIONS, handleOptions);
  server.on("/api/all", HTTP_OPTIONS, handleOptions);
  server.on("/api/buzzer", HTTP_OPTIONS, handleOptions);
  server.on("/api/lcd", HTTP_OPTIONS, handleOptions);

  server.begin();
  Serial.println("HTTP server started on port 80");
}

void loop() {
  server.handleClient();

  if (millis() - lastDhtRead >= 2000) {
    lastDhtRead = millis();
    float t = dht.readTemperature();
    float h = dht.readHumidity();
    if (!isnan(t) && !isnan(h)) {
      currentTemp = t;
      currentHum = h;
      updateLcdAuto();
    }
  }
}
