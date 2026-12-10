#include <Wire.h>
#include <BLEDevice.h>
#include <BLEServer.h>
#include <Chirale_TensorFlowLite.h>
#include "tensorflow/lite/micro/micro_interpreter.h"
#include "tensorflow/lite/micro/micro_mutable_op_resolver.h"
#include "suncheck_light_model.h"
#include "light_state.h"
#include "panel_monitor.h"

// ESP32-S3 DevKitC-1. Active-low 3.3 V buzzer module on GPIO4.
#ifndef SUNCHECK_BUZZER_ON
#define SUNCHECK_BUZZER_ON LOW
#endif
#ifndef SUNCHECK_RGB_PIN
#define SUNCHECK_RGB_PIN 38
#endif
constexpr uint8_t kLight = 0x23, kPower = 0x40, kBuzzer = 4;
constexpr char serviceId[] = "ba809650-30f9-4504-b753-313d53554e43";
constexpr char sampleId[] = "ba809651-30f9-4504-b753-313d53554e43";
alignas(16) static uint8_t arena[8192];
tflite::MicroMutableOpResolver<1> resolver;
tflite::MicroInterpreter* runtime = nullptr;
BLECharacteristic* telemetry;
BLEAdvertising* advertising;
BLEServer* server;
LightState light;
PanelMonitor panel;
uint16_t sequence = 0;
bool buttonDown = false, connected = false;

bool command(uint8_t address, uint8_t byte) {
  Wire.beginTransmission(address); Wire.write(byte);
  return Wire.endTransmission() == 0;
}
bool readWord(uint8_t address, uint16_t& value) {
  if (Wire.requestFrom(address, (uint8_t)2) != 2) return false;
  value = Wire.read() << 8;
  value |= Wire.read();
  return true;
}
bool inaRegister(uint8_t reg, uint16_t& value) {
  return command(kPower, reg) && readWord(kPower, value);
}
bool configurePower() {
  Wire.beginTransmission(kPower);
  Wire.write(0); Wire.write(0x01); Wire.write(0x9f); // 16 V, 40 mV, continuous shunt + bus
  return Wire.endTransmission() == 0;
}
void putWord(uint8_t* packet, int pos, uint16_t word) {
  packet[pos] = word & 255; packet[pos + 1] = word >> 8;
}
void setup() {
  Serial.begin(115200);
  digitalWrite(kBuzzer, !SUNCHECK_BUZZER_ON); pinMode(kBuzzer, OUTPUT);
  pinMode(0, INPUT_PULLUP);
  Wire.begin(8, 9); Wire.setTimeOut(100);
  command(kLight, 0x10); configurePower();
  const auto* model = tflite::GetModel(suncheck_light_model);
  if (resolver.AddFullyConnected() == kTfLiteOk && model->version() == TFLITE_SCHEMA_VERSION) {
    static tflite::MicroInterpreter interpreter(model, resolver, arena, sizeof(arena));
    if (interpreter.AllocateTensors() == kTfLiteOk) runtime = &interpreter;
  }
  BLEDevice::init("SunCheck Bench");
  server = BLEDevice::createServer();
  auto* service = server->createService(serviceId);
  telemetry = service->createCharacteristic(sampleId, BLECharacteristic::PROPERTY_READ);
  uint8_t empty[14] = {1};
  telemetry->setValue(empty, sizeof(empty));
  service->start();
  advertising = BLEDevice::getAdvertising();
  advertising->addServiceUUID(serviceId);
  advertising->setScanResponse(true); advertising->start();
}
void loop() {
  const unsigned long start = millis();
  const bool nowConnected = server->getConnectedCount() > 0;
  if (connected && !nowConnected) advertising->start();
  connected = nowConnected;
  bool pressed = digitalRead(0) == LOW;
  if (pressed && !buttonDown) panel.startReference();
  buttonDown = pressed;
  uint16_t raw = 0, bus = 0, shunt = 0;
  bool hasLight = readWord(kLight, raw) && raw < 65535;
  if (!hasLight) command(kLight, 0x10);
  float lux = raw / 1.2f;
  bool classified = false;
  if (runtime && hasLight) {
    auto* in = runtime->input(0);
    in->data.int8[0] = lightInput(lux, in->params.scale, in->params.zero_point);
    classified = runtime->Invoke() == kTfLiteOk;
    if (classified) light.step(runtime->output(0)->data.int8[0]);
  }
  if (!classified) light.reset();
  bool hasPower = inaRegister(2, bus) && inaRegister(1, shunt) && (bus & 2) && !(bus & 1);
  if (!hasPower) configurePower();
  int mv = (bus >> 3) * 4;
  // R100 breakout: each signed 10 microvolt shunt count is 0.1 mA.
  int deciMa = (int16_t)shunt;
  hasPower = hasPower && deciMa >= -1 && deciMa < 4000;
  if (deciMa < 0) deciMa = 0;
  float mw = mv * deciMa / 10000.0f;
  auto status = panel.step(hasPower && classified, light.on, lux, mw);
  neopixelWrite(SUNCHECK_RGB_PIN, panel.active ? 36 : 0, light.on && !panel.active ? 20 : 0, 0);
  uint8_t packet[14] = {1, (uint8_t)status, (uint8_t)((hasLight ? 1 : 0) | (hasPower ? 2 : 0)), 0};
  putWord(packet,4,++sequence); putWord(packet,6,lroundf(lux));
  putWord(packet,8,mv); putWord(packet,10,deciMa);
  putWord(packet,12,panel.expected < 0 ? 65535 : lroundf(panel.expected * 10));
  telemetry->setValue(packet,sizeof(packet));
  if (panel.beep) {
    digitalWrite(kBuzzer,SUNCHECK_BUZZER_ON); delay(150); digitalWrite(kBuzzer,!SUNCHECK_BUZZER_ON);
  }
  const unsigned long elapsed = millis() - start;
  if (elapsed < 1000) delay(1000 - elapsed);
}
