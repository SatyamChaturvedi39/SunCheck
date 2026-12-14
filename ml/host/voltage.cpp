#include <cstdio>
#include "voltage_monitor.h"
int main() {
  VoltageMonitor m;
  if(!m.begin()) return 1;
  fprintf(stderr,"Host arena %u bytes\n",unsigned(m.engine->arena_used_bytes()));
  int v;
  while(scanf("%d",&v)==1) {
    m.step(v);
    printf("%d,%s,%d,%d\n",v,m.state,m.expected,m.q);
  }
  return 0;
}
