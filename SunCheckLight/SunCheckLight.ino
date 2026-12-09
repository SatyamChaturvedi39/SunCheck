#include <Wire.h>
#include <Chirale_TensorFlowLite.h>
#include "tensorflow/lite/micro/micro_interpreter.h"
#include "tensorflow/lite/micro/micro_mutable_op_resolver.h"
#include "suncheck_light_model.h"
#include "light_state.h"

// ESP32-S3-DevKitC-1 revision 1.1. Set 48 for revision 1.0.
#ifndef SUNCHECK_RGB_PIN
#define SUNCHECK_RGB_PIN 38
#endif
constexpr uint8_t kSensor = 0x23;
alignas(16) static uint8_t arena[8192];
tflite::MicroMutableOpResolver<1> resolver;
tflite::MicroInterpreter* runtime = nullptr;
LightState state;

bool sensorCommand(uint8_t command) {
  Wire.beginTransmission(kSensor);
  Wire.write(command);
  return Wire.endTransmission() == 0;
}

void indicate(bool on) {
  neopixelWrite(SUNCHECK_RGB_PIN, on ? 30 : 0, on ? 20 : 0, 0);
}

void setup() {
  Serial.begin(115200);
  indicate(false);
  Wire.begin(8, 9);
  Wire.setTimeOut(100);
  sensorCommand(0x10); // BH1750 continuous high-resolution mode, default MTreg.
  if (resolver.AddFullyConnected() != kTfLiteOk) return;
  const auto* model = tflite::GetModel(suncheck_light_model);
  if (model->version() != TFLITE_SCHEMA_VERSION) return;
  static tflite::MicroInterpreter interpreter(model, resolver, arena, sizeof(arena));
  if (interpreter.AllocateTensors() == kTfLiteOk) runtime = &interpreter;
}

void loop() {
  delay(500);
  if (!runtime || Wire.requestFrom(kSensor, (uint8_t)2) != 2) {
    state.reset();
    indicate(false);
    sensorCommand(0x10);
    return;
  }
  const int high = Wire.read();
  const int low = Wire.read();
  float lux = ((high << 8) | low) / 1.2f;
  auto* input = runtime->input(0);
  input->data.int8[0] = lightInput(lux, input->params.scale, input->params.zero_point);
  if (runtime->Invoke() != kTfLiteOk) {
    state.reset();
  } else {
    state.step(runtime->output(0)->data.int8[0]);
  }
  indicate(state.on);
}
