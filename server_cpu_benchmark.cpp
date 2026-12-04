#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstdlib>
#include <fstream>
#include <iomanip>
#include <iostream>
#include <string>
#include <thread>
#include <vector>

struct Result { double seconds=0; uint64_t checksum=0, events=0, full=0, hold=0, work=0; };
static inline double density_for(uint64_t i, int scenario) {
  const double x = double(i % 10000) / 10000.0;
  switch(scenario) {
    case 0: return 0.05 + 0.10*x;
    case 1: return 0.75 + 0.20*x;
    case 2: return 0.30 + 0.08*x;
    case 3: return (i%100 < 7) ? 0.85 : 0.08;
    case 4: return (i%2) ? 0.82 : 0.08;
    case 5: return 0.05 + 0.90*x;
    case 6: return 0.15 + 0.70*double((i*7919)%10000)/10000.0;
    case 7: return (i%3==0) ? 0.28 : ((i%3==1) ? 0.38 : 0.30);
    case 8: return (i%1000==0) ? 0.95 : 0.08;
    default: return (i%40000 < 10000) ? 0.08 : ((i%40000 < 20000) ? 0.85 : ((i%40000 < 30000) ? 0.33 : 0.55));
  }
}
static Result run_engine(uint64_t ticks, int scenario, int threads, bool core10) {
  std::vector<std::thread> pool;
  std::vector<Result> parts(threads);
  auto start=std::chrono::steady_clock::now();
  for(int t=0;t<threads;t++) pool.emplace_back([&,t] {
    uint64_t begin=ticks*uint64_t(t)/threads, end=ticks*uint64_t(t+1)/threads;
    double ema=-1.0; int active=0, state=0; uint64_t sum=0;
    Result r;
    for(uint64_t i=begin;i<end;i++) {
      double d=density_for(i,scenario);
      ema = (ema<0.0) ? d : 0.65*ema + 0.35*d;
      int policy = ema<0.28 ? 1 : (ema>0.38 ? 2 : 0); // EVENTS, FULL_SCAN, HOLD
      if(policy==1) { active=1; r.events++; r.work += uint64_t(std::ceil(d*10000.0)); }
      else if(policy==2) { active=2; r.full++; r.work += 10000; }
      else { r.hold++; r.work += (active==1 ? uint64_t(std::ceil(d*10000.0)) : (active==2 ? 10000 : 0)); }
      if(core10) { state=(state+1)%10; sum += uint64_t((state%3==0)?3:((state%3==1)?6:9)); }
      else { state=(state+1)%2; sum += uint64_t(state); }
      sum ^= uint64_t(ema*1000000.0) + uint64_t(active*17);
    }
    r.checksum=sum; parts[t]=r;
  });
  for(auto &th:pool) th.join();
  auto stop=std::chrono::steady_clock::now();
  Result out; out.seconds=std::chrono::duration<double>(stop-start).count();
  for(auto &r:parts) { out.checksum^=r.checksum; out.events+=r.events; out.full+=r.full; out.hold+=r.hold; out.work+=r.work; }
  return out;
}
int main(int argc,char**argv) {
  uint64_t ticks=argc>1?std::strtoull(argv[1],nullptr,10):500000;
  std::cout<<"scenario,threads,engine,seconds,ticks_per_second,events,full_scan,hold,estimated_items,checksum\n";
  for(int s=0;s<10;s++) for(int n: {1,2,4}) for(bool c: {true,false}) {
    Result r=run_engine(ticks,s,n,c);
    std::cout<<s<<","<<n<<","<<(c?"CORE10":"BINARY")<<","<<std::setprecision(9)<<r.seconds<<","<<(ticks/r.seconds)<<","<<r.events<<","<<r.full<<","<<r.hold<<","<<r.work<<","<<r.checksum<<"\n";
  }
}
