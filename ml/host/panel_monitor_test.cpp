#include <cassert>
#include "../../SunCheckLight/panel_monitor.h"

int main() {
  PanelMonitor p;
  assert(p.step(true, true, 1000, 100) == NeedsReference);
  p.startReference();
  for (int i = 0; i < 7; ++i) assert(p.step(true, true, 1000, 100) == Calibrating);
  assert(p.step(true, true, 1000, 100) == Tracking);
  assert(p.expected == 100);
  for (int cycle = 0; cycle < 2; ++cycle) {
    assert(p.step(true, true, 1000, 70) == WatchDrop && !p.beep);
    assert(p.step(true, true, 1000, 70) == WatchDrop && !p.beep);
    assert(p.step(true, true, 1000, 70) == InspectPanel && p.beep);
    assert(p.step(true, true, 1000, 65) == InspectPanel && !p.beep);
    assert(p.step(true, true, 1000, 90) == InspectPanel);
    assert(p.step(true, true, 1000, 90) == InspectPanel);
    assert(p.step(true, true, 1000, 90) == Tracking);
  }
  assert(p.step(true, true, 500, 30) == OutsideReference && p.expected < 0);
  assert(p.step(true, false, 20, 0) == LowLight && !p.active);
  assert(p.step(false, true, 1000, 0) == Unavailable && !p.beep);
  p.startReference();
  assert(p.step(true, true, 1000, 80) == Calibrating);
  assert(p.step(true, true, 1200, 85) == OutsideReference);
  assert(p.referenceMw == 100);
}
