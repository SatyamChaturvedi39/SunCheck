#pragma once
#include <cmath>
#include <cstdint>

inline int8_t lightInput(float lux, float scale, int zero) {
  float feature = static_cast<float>(std::log1p(static_cast<double>(lux)));
  int value = static_cast<int>(std::floor(feature / static_cast<double>(scale) + 0.5)) + zero;
  return static_cast<int8_t>(value < -128 ? -128 : value > 127 ? 127 : value);
}
struct LightState {
  bool on = false;
  int count = 0;
  void reset() { on = false; count = 0; }
  void step(int byte) {
    bool change = on ? byte <= 14 : byte >= 20;
    count = change ? count + 1 : 0;
    if (count == 2) { on = !on; count = 0; }
  }
};
