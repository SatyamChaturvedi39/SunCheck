#pragma once
#include <cmath>
#include <stdint.h>

// Same status numbers as the version 1 BLE decoder on Android.
enum PanelStatus : uint8_t { Unavailable, LowLight, NeedsReference, Calibrating,
                            OutsideReference, Tracking, WatchDrop, InspectPanel };
struct PanelMonitor {
  float referenceLux = 0, referenceMw = 0;
  float sumLux = 0, sumMw = 0, firstLux = 0, expected = -1;
  int collected = -1, low = 0, recovered = 0;
  bool active = false, beep = false;
  void resetRun() { low = recovered = 0; active = false; }
  void startReference() { collected = 0; sumLux = sumMw = 0; resetRun(); }
  PanelStatus step(bool valid, bool bright, float lux, float mw) {
    beep = false;
    expected = -1;
    if (!valid || !bright || lux <= 0) {
      collected = -1; resetRun();
      return valid ? LowLight : Unavailable;
    }
    if (collected >= 0) {
      if (collected == 0) firstLux = lux;
      if (mw < 5 || std::fabs(lux - firstLux) > firstLux * 0.10f) {
        collected = -1;
        return OutsideReference;
      }
      sumLux += lux; sumMw += mw;
      if (++collected < 8) return Calibrating;
      referenceLux = sumLux / collected;
      referenceMw = sumMw / collected;
      collected = -1;
    }
    if (referenceLux <= 0) return NeedsReference;
    float ratio = lux / referenceLux;
    if (ratio < .8f || ratio > 1.2f) { resetRun(); return OutsideReference; }
    expected = referenceMw * ratio;
    if (active) {
      recovered = mw * 100 >= expected * 90 ? recovered + 1 : 0;
      if (recovered >= 3) resetRun();
    } else {
      low = mw * 100 <= expected * 70 ? low + 1 : 0;
      if (low >= 3) { active = true; beep = true; }
    }
    return active ? InspectPanel : low ? WatchDrop : Tracking;
  }
};
