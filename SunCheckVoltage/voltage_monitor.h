#pragma once
#include <stdint.h>
#include <stdlib.h>
#include "voltage_model.h"
#include "tensorflow/lite/micro/micro_interpreter.h"
#include "tensorflow/lite/micro/micro_mutable_op_resolver.h"

// Mirrors ml/voltage.py. Values are millivolts. The current sample is never
// included in its own forecast. Suspect readings cannot normalize an alert.
class VoltageMonitor {
 public:
  tflite::MicroInterpreter *engine = nullptr;
  int base=0, expected=0, q=0, streak=0, good=0, alarm=0, direction=0, used=0;
  int history[8]={};
  const char *state="Calibrating";

  bool begin() {
    alignas(16) static uint8_t arena[16384];
    static tflite::MicroMutableOpResolver<1> resolver;
    if (resolver.AddFullyConnected()!=kTfLiteOk) return false;
    const auto *model=tflite::GetModel(voltageModel);
    if(model->version()!=TFLITE_SCHEMA_VERSION) return false;
    static tflite::MicroInterpreter net(model,resolver,arena,sizeof(arena));
    if(net.AllocateTensors()!=kTfLiteOk || net.input(0)->type!=kTfLiteInt8 ||
       net.input(0)->bytes!=8 || net.input(0)->params.scale!=1 ||
       net.input(0)->params.zero_point!=0 || net.output(0)->bytes!=1 ||
       net.output(0)->type!=kTfLiteInt8) return false;
    engine=&net;
    return true;
  }

  void reset(const char *why="Calibrating") {
    base=expected=q=streak=good=alarm=direction=used=0;
    state=why;
  }

  void push(int v) {
    if(used==8) {
      for(int i=1;i<8;++i) history[i-1]=history[i];
      --used;
    }
    history[used++]=v;
  }

  int average() const {
    int sum=0;
    for(int v:history) sum+=v;
    return (sum+4)/8;
  }

  void step(int mv) {
    if(!engine) return reset("Model error");
    if(mv<0 || mv>26000) return reset("Sensor error");
    if(!base) {
      if(mv<500) return reset("Need light");
      state="Calibrating";
      push(mv);
      if(used<8) return;
      int low=mv, high=mv;
      for(int v:history) { if(v<low)low=v; if(v>high)high=v; }
      if((high-low)*20>low) return;
      base=average();
      state="Ready";
      return;
    }
    auto *input=engine->input(0);
    for(int i=0;i<8;++i) {
      // Floor division, including negative half steps.
      int n=(history[i]-base)*512+base, d=base*2;
      int b=n>=0 ? n/d : -((-n+d-1)/d);
      input->data.int8[i]=b < -128 ? -128 : b>127 ? 127 : b;
    }
#ifdef ARDUINO
    unsigned long start=micros();
#endif
    if(engine->Invoke()!=kTfLiteOk) return reset("Model error");
#ifdef ARDUINO
    invokeUs=micros()-start;
#endif
    auto *out=engine->output(0);
    q=out->data.int8[0];
    expected=int(base*(1.+(q-out->params.zero_point)*double(out->params.scale)/256.)+.5);
    const int diff=mv-expected;
    int next=abs(diff)*10>=expected ? (diff>0?1:-1) : 0;
    if(next) {
      good=0;
      streak=next==direction ? (streak<3?streak+1:3) : 1;
      if(streak>=3) alarm=next;
    } else {
      streak=0;
      if(alarm) {
        good=abs(diff)*20<=expected ? good+1 : 0;
        if(good>=2) alarm=good=0;
      }
      if(!alarm) {
        push(mv);
        if(abs(mv-base)*5>base) { base=average(); if(base<500) base=500; }
      }
    }
    direction=next;
    if(alarm) state=good?"Recovering":alarm<0?"Inspect low":"Inspect high";
    else state=next<0?"Watch low":next>0?"Watch high":"Normal";
  }
  unsigned long invokeUs=0;
  bool led(unsigned long ms) const {
    if(!expected) return false;
    if(good) return ms%1000<500;
    if(alarm<0) return ms%250<125;
    if(alarm>0) return ms%1000<100 || (ms%1000>=200 && ms%1000<300);
    return !direction || ms%1000<500;
  }
};
