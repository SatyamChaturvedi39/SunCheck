# SunCheck hardware setup and test guide

Use this guide for the **ESP32-S3 DevKitC-1 mini-panel bench** and **SunCheck Edge 5.0**. Start with the ESP32 alone and add one part at a time. This lets you tell the difference between a Bluetooth problem, a sensor wiring problem and a genuine drop in panel output. The checks below are for you to perform on your kit. The numerical examples are calculated examples.

## 1. Lay out the kit

| Part | Check before wiring |
|---|---|
| ESP32-S3 DevKitC-1 and USB data cable | Locate pins marked 3V3, GND, IO4, IO8 and IO9, and the BOOT and RESET/EN buttons. The numbers in this guide are GPIO numbers. |
| BH1750 GY-302 light sensor | Use a 3.3 V-compatible breakout with fitted headers. Identify VCC, GND, SDA, SCL and ADDR. Use the low/default address, 0x23. Expose the sensor face to the light. |
| INA219 current/voltage module | Look for **R100** on the shunt resistor, corresponding to 0.1 Ω. Use the default address, 0x40. Identify both the small VCC/GND/SDA/SCL header and the separate VIN+/VIN− measurement terminals. |
| 6 V, 80 mA mini panel and 100 Ω, 2 W resistor | Identify the positive and negative leads using the panel markings. The resistor can face either way. |
| Three-pin active buzzer module | Check the module supports 3.3 V, has an onboard driver, and identify supply, ground and signal. Read its trigger polarity. The sketch defaults to active-low. |
| Breadboard and jumpers | Use male ends in the board holes and female ends on exposed header pins. Check for a break halfway along the supply rails. Use a single rail segment initially. |
| Android phone and a piece of opaque card | Install the [current APK](../dist/SunCheck-Edge-debug.apk). Use the card to shade the panel without casting a shadow on the light sensor. |

**Before each wiring change:** unplug ESP32 USB and cover or disconnect the mini panel. The panel can supply current even with USB unplugged. Use this circuit only with the small isolated panel. Keep panel positive away from the ESP32 supply rails and GPIO pins. An optional multimeter can help with continuity and voltage checks, but the normal tests use the phone.

## 2. Flash the ESP32 and prove the Bluetooth link first

1. Leave the sensors, buzzer and panel disconnected. Plug the board into the computer with the USB data cable. If the board has two USB connectors, start with the USB-to-UART connector, usually marked **UART**.
2. In Arduino IDE install **esp32 by Espressif Systems, version 2.0.17**, using Boards Manager. In Library Manager install **Chirale_TensorFLowLite, version 2.0.0**. Wire and BLE are provided by the ESP32 board package.
3. Open [SunCheckLight.ino](../SunCheckLight/SunCheckLight.ino) from its project folder. Keep [suncheck_light_model.h](../SunCheckLight/suncheck_light_model.h), [light_state.h](../SunCheckLight/light_state.h) and [panel_monitor.h](../SunCheckLight/panel_monitor.h) alongside it. Select **ESP32S3 Dev Module** and the port that appears when you plug in the board.
4. For a buzzer marked **active-high**, change the sketch default `#define SUNCHECK_BUZZER_ON LOW` to `HIGH` before uploading. If you regenerate files with the notebook, make the same edit in [the firmware template](../ml/firmware/SunCheckLight.ino.in). The onboard RGB pin defaults to GPIO38 for DevKitC-1 v1.1; use GPIO48 for the original revision.
5. Click **Verify**, then **Upload**. After upload completes, release BOOT and tap RESET once. If upload stalls at “Connecting”, hold BOOT, tap and release RESET, then release BOOT when the upload begins. A power LED alone only confirms power; a successful upload also checks the cable’s data connection.
6. On the phone, turn on Bluetooth. Open **SunCheck → Bench → Find my board** and allow **Nearby devices**. On Android 7–11 allow location permission and enable the system Location switch for BLE discovery. Connect from inside SunCheck; the firmware advertises as **SunCheck Bench**.
7. **Pass:** the app says **Connected · live board readings** and the status reads **Sensor unavailable**. With no sensors attached, this is the expected first result. Use **Bench** for these tests; the app’s **Light meter** tab reads the phone sensor. After each wiring change below, power up and reconnect if needed.

## 3. Wire and test each component

### A. Breadboard, jumpers and BH1750

1. With power off, connect ESP32 **3V3** to the positive breadboard rail and **GND** to its ground rail. Use those same two rails for the module supplies. If using split rails, keep all connections on the powered segment or bridge like-labelled segments. On a typical breadboard the five holes on each side of the centre gap form separate groups. Place each header pin in a different group.
2. Connect **BH1750 VCC → 3V3**, **GND → GND**, **SDA → GPIO8**, **SCL → GPIO9**. Keep ADDR in the module’s low/default configuration.
3. Reconnect USB and open Bench. Cover the BH1750 for a few seconds, then expose it to brighter, steady light. **Pass:** the **Light** value in lx falls and rises. Overall status can still say **Sensor unavailable** because the INA219 is absent. If lux stays unavailable, check the rail segment, fitted headers, SDA/SCL and address. If unavailable only in intense sun, move both panel and sensor to gentler light and retry.

### B. INA219 and the panel’s electrical circuit

1. Power down and cover the panel. Leave the light sensor connected. Wire **INA219 VCC → 3V3**, **GND → GND**, **SDA → GPIO8**, **SCL → GPIO9**. Both modules share the two signal lines because their I²C addresses differ.
2. Build the following single current path. Give the two resistor legs separate breadboard groups. Secure the wires in the measurement terminals. Connect the panel negative/load return to ESP32 ground so the voltage reading has a reference.

~~~text
Panel (+) ── INA219 VIN+ ── [onboard R100 shunt] ── INA219 VIN− ── [100 Ω load] ── Panel (−)
                                                                                       │
                                                                                    ESP32 GND
~~~

3. Power the board and reconnect. Uncover the panel in steady light. **Pass:** Bench shows numeric **Voltage**, **Current** and **Measured panel power**. Shade the panel alone, wait several samples, then uncover it. In usable light the measured power should fall and recover while the separate BH1750 stays roughly steady.
4. Cross-check the resistor and wiring with a single reading. For a 100 Ω load, **expected current in mA ≈ displayed mV ÷ 100**. **Power in mW = mV × mA ÷ 1,000**. For example, 4,000 mV corresponds to about 40 mA and 160 mW. Your panel may produce very different values. A large mismatch in steady light warrants checking the resistor value, a row accidentally bypassing the resistor, and the INA219 shunt marking. If using a multimeter, use DC voltage across the resistor for an independent check.

### C. Small buzzer and onboard indicator

1. Power down. Connect the buzzer module’s supply to **3V3** and ground to **GND**. For an independent sound test, leave its signal wire detached from GPIO4.
2. For an **active-low** module, put the signal jumper at **3V3** and power up. It should be quiet. Briefly move the **signal input only** to GND and return it to 3V3. You should hear a tone while it is low. For an **active-high** module, use GND for quiet and briefly apply 3V3 to the signal. If polarity or pin labels are unclear, check the exact module markings before this test.
3. Disconnect USB, remove the signal-to-rail jumper, and connect the signal input **only to GPIO4**. Power up. **Pass:** the module is quiet during normal monitoring. The controlled shading test below checks that the firmware can produce the 150 ms alert pulse.
4. With the sensors working, expose the BH1750 to steady bright light. The board’s **addressable RGB LED** should turn green once the light classifier settles. It turns red on an active inspection alert. If telemetry works and the RGB LED never lights, check the board revision and RGB pin setting. The separate power LED has a different purpose.

## 4. Calibrate and test the complete system

Lay the panel and BH1750 side by side facing the same direction. Keep the resistor connected and use a steady light source strong enough to generate at least 5 mW and a bright classification. Keep your hand’s shadow off the BH1750 when testing panel-only shading.

| Test | Action | Pass condition |
|---|---|---|
| Establish the reference | With the running board and panel uncovered, hold **BOOT** for two seconds and release. Leave the setup still for eight board samples. | **Measuring the uncovered panel** advances to **Tracking output**. Each calibration sample must be bright, at least 5 mW, with lux within 10% of the first sample. The displayed reference estimate becomes available. |
| Uncovered control | Leave the setup unchanged for 15 seconds. | Measured output stays near the reference under steady conditions; the buzzer stays quiet. Record the actual numbers. |
| Panel-only shade | Cover enough of the panel to reduce measured power to 70% of expected or below, while leaving the BH1750 exposed. Hold for at least five seconds. | After three consecutive qualifying board samples, **Inspect panel**, a red RGB LED and one short beep. Keeping the shade in place should leave the alert active without repeated beeps. |
| Recovery and rearm | Remove the shade and wait until output reaches at least 90% of expected for three consecutive samples. Shade only the panel again. | The first incident clears to **Tracking output**. The second sustained drop produces a new single beep. |
| Both dimmed | Recover first. Cover both panel and BH1750, leaving them covered for several samples. | Light and power fall together. Once light is classified low, the app shows **Low light**. If light is still bright but outside ±20% of calibration lux, it shows **Check reference conditions**. Comparison is suspended in either state. |
| Sensor fault and restart | Stop recording, unplug USB, cover the panel and disconnect the BH1750 SDA jumper at the module. Restart and reconnect. Restore wiring with power off and restart again. | With the jumper removed the app reports unavailable light and suppresses inspection. After restoration, lux returns. In bright light the restarted board requests a fresh reference. |

Board sampling is once per second. Allow for the phone’s polling interval when timing a state change. A calibration survives a phone disconnect while board power stays on; restarting the ESP32 clears it. A sustained shortfall is a reason to inspect the setup. The measurements alone cannot identify its cause.

## 5. Record, replay and keep evidence

1. On **Bench**, select **Uncovered → Start recording**. Keep the screen open. Capture at least 15 seconds of stable output.
2. Select **Panel shaded**, apply the card to the panel alone, and hold long enough to trigger an alert. Select **Uncovered** as you remove the card and let the system recover. Then select **Panel and sensor dimmed** and cover both. These labels record the action you chose.
3. Tap **Stop recording → Export session CSV**. Save to Downloads with a recognizable name. Tap **Disconnect**, select that recording under **Saved sessions**, then choose **Replay saved session → Next saved reading**.
4. **Pass:** the exported rows contain capture time, sequence, condition, lux, mV, mA, measured mW, reference mW and state. Check an uncovered reading and a shaded one against the replay. Missing measurements use empty fields; measured zero is a valid number. Backgrounding the app or losing the connection ends capture and keeps already saved rows.
5. Record the date, ESP32 revision, shunt marking, load value, light source, arrangement and CSV filename. For each trial note **uncovered mW / shaded mW / reference mW / time to alert / beep count / time to recovery**. Different days and lighting conditions are useful for later panel-specific training.

## Quick fault isolation

| Symptom | First check |
|---|---|
| No USB port or upload fails | Try a known data cable and the UART port; unplug/replug to identify the correct COM port. Close any Serial Monitor holding it. |
| **Find my board** times out | Check successful upload, press RESET, enable Bluetooth, grant the scan permission and disconnect another phone that is using the board. Retry from Bench. |
| Both sensors unavailable, board connected | Check common 3V3/GND and shared SDA/SCL. Repeat the BH1750-only test to isolate the wiring. |
| Lux works; voltage or current unavailable | Check INA219 power, default 0x40 address, VIN+/VIN− direction and common return. |
| Positive voltage, near-zero current | Check resistor continuity and placement, terminal connections, light level and the 100 Ω current cross-check. Use a meter in resistance mode only with the resistor disconnected and unpowered. |
| Cannot set reference | Wait for a bright classification; check for at least 5 mW, steady lux and an uncovered panel. Press BOOT after startup. USB power and RESET should stay undisturbed. |
| Shading reduces power but no alert | Watch measured and reference mW together. The reference must be available, lux within its supported band, and measured power at or below 70% of expected for three consecutive samples. |
| Alert visible but silent, or buzzer continuously sounds | Repeat the standalone signal test. Check active trigger polarity and the GPIO4 connection; reflash if the polarity setting changes. |
