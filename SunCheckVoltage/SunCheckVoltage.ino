// Classic ESP32 Dev Module + INA219. No BLE, no load, no light sensor.
// The electrical measurement and the weather-model examples are independent.
#include <Wire.h>
#include <Chirale_TensorFlowLite.h>
#include "tensorflow/lite/micro/micro_interpreter.h"
#include "tensorflow/lite/micro/micro_mutable_op_resolver.h"
#include "solar_model.h"

#if !CONFIG_IDF_TARGET_ESP32
#error "For the classic ESP32 Dev Module only. Check the chip marking before uploading."
#endif

constexpr uint8_t address = 0x40;
constexpr uint16_t configWord = 0x399e;  // INA219 continuous bus voltage only
alignas(16) static uint8_t arena[16384];
tflite::MicroMutableOpResolver<1> ops;
tflite::MicroInterpreter* runtime = nullptr;
bool busOK = false, configured = false;
unsigned long lastPrint = 0;
int selected = 0;

bool readRegister(uint8_t reg, uint16_t& word) {
  Wire.beginTransmission(address);
  Wire.write(reg);
  if (Wire.endTransmission() != 0 || Wire.requestFrom(address, uint8_t(2)) != 2) return false;
  word = uint16_t(Wire.read()) << 8;
  word |= Wire.read();
  return true;
}

bool configureSensor() {
  Wire.beginTransmission(address);
  Wire.write(uint8_t(0));
  Wire.write(uint8_t(configWord >> 8));
  Wire.write(uint8_t(configWord));
  if (Wire.endTransmission() != 0) return false;
  uint16_t value;
  return readRegister(0, value) && value == configWord;
}

void printPanel() {
  if (!busOK) {
    Serial.println("PANEL | I2C failed to start. Check board and reset.");
    return;
  }
  if (!configured) {
    configured = configureSensor();
    if (!configured) {
      Serial.println("PANEL | No INA219 at 0x40. Check 3V3, GND, IO21 SDA, IO22 SCL.");
      return;
    }
    delay(5);
  }
  uint16_t word, config;
  if (!readRegister(0, config) || config != configWord || !readRegister(2, word)) {
    configured = false;
    Serial.println("PANEL | Read failed. Check wiring with power off.");
    return;
  }
  if (!(word & 2)) {
    Serial.println("PANEL | Waiting for voltage conversion.");
    return;
  }
  const unsigned mv = (word >> 3) * 4U;
  Serial.printf("INA219 | Bus voltage = %u.%03u V | No load\n", mv/1000, mv%1000);
}

void runExample() {
  if (!runtime) {
    Serial.println("MODEL | Setup failed. Voltage still works independently.");
    return;
  }
  auto* input = runtime->input(0);
  for (int i=0; i<3; ++i) input->data.int8[i] = weatherExamples[selected][i];
  const unsigned long start = micros();
  const auto status = runtime->Invoke();
  const unsigned long elapsed = micros() - start;
  if (status != kTfLiteOk) {
    Serial.println("MODEL | Invoke failed.");
    return;
  }
  auto* output = runtime->output(0);
  double power = (int(output->data.int8[0])-output->params.zero_point)*double(output->params.scale)*powerScale;
  Serial.printf("INT8 | Example %d: irradiation %.1f, air 30 C, panel 40 C\n", selected+1, selected ? 0.8 : 0.4);
  Serial.printf("     | Inverter estimate %.1f dataset units | Invoke %lu us\n", power, elapsed);
  Serial.println("     | Example weather only. Send 1 or 2 to change it.");
}

void setup() {
  Serial.begin(115200);
  delay(500);
  Serial.println("SunCheck | ESP32 voltage + separate TinyML examples");
  busOK = Wire.begin(21, 22);
  Wire.setTimeOut(100);
  const auto* model = tflite::GetModel(solarModel);
  if (model->version() == TFLITE_SCHEMA_VERSION && ops.AddFullyConnected() == kTfLiteOk) {
    static tflite::MicroInterpreter interpreter(model, ops, arena, sizeof(arena));
    if (interpreter.AllocateTensors() == kTfLiteOk &&
        interpreter.input(0)->type == kTfLiteInt8 && interpreter.input(0)->bytes == 3 &&
        interpreter.output(0)->type == kTfLiteInt8 && interpreter.output(0)->bytes == 1) {
      runtime = &interpreter;
      Serial.printf("MODEL | Micro arena used: %u bytes\n", unsigned(runtime->arena_used_bytes()));
    }
  }
  runExample();
}

void loop() {
  while (Serial.available()) {
    int key = Serial.read();
    if (key == '1' || key == '2') {
      selected = key - '1';
      runExample();
    }
  }
  if (millis() - lastPrint >= 1000) {
    lastPrint = millis();
    printPanel();
  }
  delay(10);
}
