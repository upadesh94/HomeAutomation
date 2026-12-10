# ESP32 Full Home Automation System

[![Platform](https://img.shields.io/badge/Platform-ESP32%20DevKit%20V1-blue.svg)](#hardware-bill-of-materials--pinout)
[![Android](https://img.shields.io/badge/Android-Jetpack%20Compose-3DDC84.svg)](#android-application-esp32smarthome)
[![Web UI](https://img.shields.io/badge/Web-HTML5%20%2F%20REST%20API-orange.svg)](#rest-api-reference)

A complete **Full-House IoT Smart Home Automation** hardware & software system powered by the **ESP32 DevKit V1**. It automates up to 4 household appliances, monitors live indoor temperature and humidity, displays real-time telemetry on a 16x2 I2C LCD, provides audible buzzer alerts, and supports control via a **custom native Android application**, a **standalone web dashboard**, and third-party smart ecosystems like **Google Home** and **Amazon Alexa**.

---

## Table of Contents

- [Key Capabilities](#key-capabilities)
- [System Architecture](#system-architecture)
- [Hardware Bill of Materials & Pinout](#hardware-bill-of-materials--pinout)
- [How It Works](#how-it-works)
- [REST API Reference](#rest-api-reference)
- [Android Application (`ESP32SmartHome`)](#android-application-esp32smarthome)
- [Web Dashboard (`relay_control.html`)](#web-dashboard-relay_controlhtml)
- [Google Home & Amazon Alexa Integration](#google-home--amazon-alexa-integration)
- [Hardware & App Gallery](#hardware--app-gallery)
- [Setup & Flashing Guide](#setup--flashing-guide)
- [Troubleshooting](#troubleshooting)

---

## Key Capabilities

- **4-Channel Appliance Automation**: Switch 4 independent AC/DC loads (lights, ceiling fans, AC/heater sockets, water pumps) with Active-LOW optocoupled relay control.
- **Real-Time Climate Sensing**: Reads ambient **Temperature (°C)** and **Relative Humidity (%)** every 2 seconds via the **DHT11** digital sensor.
- **Local 16x2 I2C LCD Readout**: Shows live sensor readings, relay bitmask (`R:1010`), buzzer state, and Wi-Fi IP—or switches to custom 2-line messages sent remotely from the app or web UI.
- **Audible Buzzer Feedback**: Supports continuous ON/OFF alarm state as well as a non-blocking 200 ms **Beep** trigger.
- **Custom Native Android App**: Built in **Kotlin + Jetpack Compose** with a warm glassmorphic UI, custom app icon, live 3-second polling, and 4 dedicated tabs (**Home**, **Relays**, **Climate**, **LCD**).
- **Zero-Dependency Web UI**: Single-file `relay_control.html` works in any mobile or desktop browser on the local Wi-Fi network.
- **Smart Ecosystem Ready**: Standard HTTP JSON/REST endpoints allow seamless bridging to **Google Home**, **Amazon Alexa**, and **Home Assistant**.

---

## System Architecture

```mermaid
flowchart LR
    subgraph Hardware["ESP32 DevKit V1 Hardware"]
        ESP["ESP32 (Wi-Fi + HTTP Server :80)"]
        REL["4-Channel Relay\n(GPIO 32, 33, 25, 26)"]
        DHT["DHT11 Sensor\n(GPIO 4)"]
        LCD["16x2 I2C LCD\n(SDA 21, SCL 22)"]
        BUZ["Active Buzzer\n(GPIO 27)"]
        ESP --> REL
        DHT --> ESP
        ESP --> LCD
        ESP --> BUZ
    end

    subgraph Clients["Control Interfaces (Local Wi-Fi)"]
        APP["Android App\n(ESP32SmartHome)"]
        WEB["Web Dashboard\n(relay_control.html)"]
        HA["Home Assistant / Bridge"]
    end

    subgraph Voice["Voice Assistants"]
        GH["Google Home"]
        AX["Amazon Alexa"]
    end

    APP <-->|"HTTP REST / JSON"| ESP
    WEB <-->|"HTTP REST / JSON"| ESP
    HA <-->|"HTTP REST / JSON"| ESP
    GH <--> HA
    AX <--> HA
```

---

## Hardware Bill of Materials & Pinout

### Components
1. **ESP32 DevKit V1** (30-pin or 38-pin)
2. **4-Channel 5V Relay Module** (optocoupled, Active-LOW)
3. **DHT11 Temperature & Humidity Sensor**
4. **16x2 Character LCD with PCF8574 I2C Backpack** (Address `0x27`)
5. **5V / 3.3V Active Buzzer**
6. **Breadboard & Jumper Wires** + **5V USB Power Supply**

### Wiring Table

| Module / Pin | ESP32 GPIO | Power / Notes |
|---|---|---|
| **Relay IN1** | `GPIO 32` | Active-LOW (`LOW` = Relay ON) |
| **Relay IN2** | `GPIO 33` | Active-LOW |
| **Relay IN3** | `GPIO 25` | Active-LOW |
| **Relay IN4** | `GPIO 26` | Active-LOW |
| **Relay VCC / GND** | `VIN (5V)` / `GND` | Common GND with ESP32 |
| **DHT11 DATA** | `GPIO 4` | VCC → `3.3V`, GND → `GND` |
| **Buzzer (+)** | `GPIO 27` | `(-)` → `GND` |
| **LCD SDA** | `GPIO 21` | Default ESP32 I2C SDA |
| **LCD SCL** | `GPIO 22` | Default ESP32 I2C SCL, VCC → `VIN (5V)`, GND → `GND` |

> **Safety Note:** When wiring AC mains loads to the relay COM/NO terminals, disconnect AC power completely before touching any screw terminals and use proper insulated enclosures.

---

## How It Works

1. **Boot & Initialization**: On power-up, the ESP32 initializes all 4 relay pins to **OFF** (preventing accidental power-on surges), sets the buzzer OFF, starts the DHT11 sensor, and initializes the 16x2 I2C LCD (`0x27`).
2. **Wi-Fi & HTTP Server**: The ESP32 connects to the configured Wi-Fi (`X100`), prints its assigned local IP address to both Serial (`115200` baud) and the LCD, and starts a `WebServer` on port `80` with CORS enabled.
3. **Sensor & Display Loop**: Every 2 seconds, `loop()` reads temperature and humidity from the DHT11. When the LCD is in **Auto Mode**, it formats `T:xx.xC H:xx%` on Line 1 and `R:0000 B:0` on Line 2 without flickering.
4. **Remote Control**: Clients (Android app, Web UI, or smart home bridges) send `GET` requests to toggle relays, trigger the buzzer, or display custom text on the LCD. Every command returns the full updated JSON state immediately.

---

## REST API Reference

| Endpoint | Method | Parameters | Description |
|---|---|---|---|
| `/api/status` | `GET` | — | Returns full device state JSON |
| `/api/relay` | `GET` | `ch=1..4`, `state=on\|off\|toggle` | Controls a single relay channel |
| `/api/all` | `GET` | `state=on\|off` | Switches all 4 relays simultaneously |
| `/api/buzzer` | `GET` | `state=on\|off\|toggle\|beep` | Controls buzzer or triggers 200 ms beep |
| `/api/lcd` | `GET` | `line1=...&line2=...` or `auto=1` | Displays custom text or restores auto mode |

### Example Response (`/api/status`)
```json
{
  "ip": "10.25.251.117",
  "relays": [true, false, false, true],
  "buzzer": false,
  "temp": 26.4,
  "humidity": 58.0,
  "lcdCustom": false,
  "lcdLine1": "T:26.4C H:58%",
  "lcdLine2": "R:1001 B:0"
}
```

### Example `curl` Commands
```bash
curl "http://10.25.251.117/api/relay?ch=1&state=on"
curl "http://10.25.251.117/api/buzzer?state=beep"
curl "http://10.25.251.117/api/lcd?line1=Welcome+Home&line2=Lights+Ready"
```

---

## Android Application (`ESP32SmartHome`)

The native Android application in `ESP32SmartHome/` is written in **Kotlin** using **Jetpack Compose** and Material 3:
- **Home Tab**: Connection status badge, quick room/climate pills, 2x2 relay cards, buzzer card, and live temperature mini-card.
- **Relays Tab**: Dedicated control view with **All ON**, **All OFF**, **Beep**, and full-width relay switches.
- **Climate Tab**: Circular temperature gauge + live DHT11 humidity readout.
- **LCD Tab**: Send custom 16-character Line 1 & Line 2 messages to the physical 16x2 LCD, switch back to **Auto Mode**, or update the ESP32 IP address.

---

## Web Dashboard (`relay_control.html`)

Open `relay_control.html` directly in any browser (or serve it via `python3 -m http.server 8080`) to get a responsive dark-mode control panel for all 4 relays, DHT11 readings, buzzer, and LCD text.

---

## Google Home & Amazon Alexa Integration

Because the ESP32 exposes a clean local REST API, you can connect it to **Google Home** and **Amazon Alexa** using any of these standard approaches:

1. **Home Assistant (Recommended for Local Control)**:
   Add REST switches & sensors in `configuration.yaml` and expose them via Home Assistant Cloud (Nabu Casa) or the manual Google Assistant / Alexa Smart Home skills:
   ```yaml
   switch:
     - platform: command_line
       switches:
         living_room_relay_1:
           command_on: "curl -s 'http://10.25.251.117/api/relay?ch=1&state=on'"
           command_off: "curl -s 'http://10.25.251.117/api/relay?ch=1&state=off'"
   ```
2. **SinricPro / ESP RainMaker**:
   Include the `SinricPro` or `RMaker` library in `esp32_4ch_relay.ino` and map each virtual switch to `applyRelay(0..3, state)` for direct cloud voice commands (*"Hey Google, turn on Relay 1"* / *"Alexa, turn off Relay 2"*).
3. **fauxmoESP (Alexa Local Emulation)**:
   Emulates Philips Hue devices on the local LAN so Amazon Echo devices discover the 4 relays automatically without any cloud setup.

---

## Hardware & App Gallery

### Hardware Setup
| Hardware Setup 1 | Hardware Setup 2 |
|---|---|
| ![Hardware Setup 1](screenshots/Hardware1.jpg) | ![Hardware Setup 2](screenshots/Hardware2.jpg) |

### Android Application (`ESP32SmartHome`)
| Home Dashboard | Relays & Buzzer |
|---|---|
| ![Home Screen](screenshots/Home_Screen.jpg) | ![Relay Screen](screenshots/Realy_Screen.jpg) |

| Climate (DHT11) | 16x2 LCD Controller |
|---|---|
| ![Climate Screen](screenshots/Climeate_Screen.jpg) | ![Display Screen](screenshots/Display_Screen.jpg) |

---

## Setup & Flashing Guide

### 1. Flash the ESP32 Firmware
1. Open `esp32_4ch_relay/esp32_4ch_relay.ino` in **Arduino IDE** (or use `arduino-cli`).
2. Install required libraries via Library Manager:
   - `DHT sensor library` (by Adafruit)
   - `Adafruit Unified Sensor`
   - `LiquidCrystal I2C` (by Frank de Brabander)
3. Update `WIFI_SSID` and `WIFI_PASS` if needed, select **DOIT ESP32 DEVKIT V1**, and upload.
4. Note the ESP32 IP printed in the Serial Monitor (`115200` baud) or on the LCD.

### 2. Build the Android APK
```bash
cd ESP32SmartHome
./gradlew assembleDebug
```
Install `ESP32SmartHome/app/build/outputs/apk/debug/app-debug.apk` on your Android phone (connected to the same Wi-Fi network).

---

## Troubleshooting

- **LCD shows blocks or `??`**: Adjust the blue contrast potentiometer on the back of the I2C backpack, or verify the I2C address (`0x27` vs `0x3F`).
- **Relays work in reverse (ON when OFF)**: Set `const bool RELAY_ACTIVE_LOW = false;` in `esp32_4ch_relay.ino`.
- **Android app shows Offline**: Ensure your phone is on the same Wi-Fi network (`X100`) and tap the IP header in the app to verify the ESP32 IP address.
