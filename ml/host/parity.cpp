#include <cstdio>
#include <cstdlib>
#include "suncheck_light_model.h"
#include "light_state.h"
#include "tensorflow/lite/micro/micro_interpreter.h"
#include "tensorflow/lite/micro/micro_mutable_op_resolver.h"

int main() {
  alignas(16) static uint8_t arena[8192];
  tflite::MicroMutableOpResolver<1> ops;
  if (ops.AddFullyConnected() != kTfLiteOk) return 1;
  tflite::MicroInterpreter runtime(tflite::GetModel(suncheck_light_model), ops, arena, sizeof(arena));
  if (runtime.AllocateTensors() != kTfLiteOk) return 2;
  auto* in = runtime.input(0);
  float lux;
  int expectedIn, expectedOut, led, cases = 0;
  LightState state;
  while (std::scanf("%f %d %d %d", &lux, &expectedIn, &expectedOut, &led) == 4) {
    if (lux < 0) {
      state.reset();
    } else {
      int q = lightInput(lux, in->params.scale, in->params.zero_point);
      if (q != expectedIn) return 3;
      in->data.int8[0] = q;
      if (runtime.Invoke() != kTfLiteOk) return 4;
      int output = runtime.output(0)->data.int8[0];
      if (std::abs(output-expectedOut) > 1) return 5;
      state.step(output);
    }
    if (state.on != static_cast<bool>(led)) return 6;
    cases++;
  }
  if (!cases) return 7;
  std::printf("%d vectors passed; host arena used %lu of %lu bytes\n", cases, (unsigned long)runtime.arena_used_bytes(), (unsigned long)sizeof(arena));
}
