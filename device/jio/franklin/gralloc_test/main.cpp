#include <ui/GraphicBuffer.h>
#include <cutils/native_handle.h>
#include <dlfcn.h>
#include <cstdio>
#include <cstdint>
using namespace android;
typedef int (*fn_h)(const native_handle_t*);
typedef uint64_t (*fn_u64)(const native_handle_t*);
static fn_h is_valid,is_overlay,get_width; static fn_u64 get_usage,afbc_mask;
static void test(uint64_t usage,const char*label){
  sp<GraphicBuffer> gb=new GraphicBuffer(64,64,HAL_PIXEL_FORMAT_RGBA_8888,usage);
  status_t err=gb->initCheck();
  if(err!=NO_ERROR){ printf("%-22s initCheck=%d\n",label,err); return; }
  const native_handle_t* nh=gb->getNativeBuffer()->handle;
  const unsigned char*p=reinterpret_cast<const unsigned char*>(nh);
  printf("%-22s flag1c=%02x ov=%d afbc=%d usage=0x%llx\n",label,
    p[0x1c], is_overlay?is_overlay(nh):-1, afbc_mask?(int)(afbc_mask(nh)!=0):-1,
    get_usage?(unsigned long long)get_usage(nh):0ULL);
}
int main(){
  setvbuf(stdout,NULL,_IONBF,0);
  void*lib=dlopen("/vendor/lib/libamgralloc_ext.so",RTLD_NOW);
  if(lib){
    is_valid=(fn_h)dlsym(lib,"_Z34am_gralloc_is_valid_graphic_bufferPK13native_handle");
    is_overlay=(fn_h)dlsym(lib,"_Z28am_gralloc_is_overlay_bufferPK13native_handle");
    get_width=(fn_h)dlsym(lib,"_Z20am_gralloc_get_widthPK13native_handle");
    get_usage=(fn_u64)dlsym(lib,"_Z20am_gralloc_get_usagePK13native_handle");
    afbc_mask=(fn_u64)dlsym(lib,"_Z28am_gralloc_get_vpu_afbc_maskPK13native_handle");
  }
  printf("lib=%p\n",lib);
  uint64_t base=0x800|0x200|0x100; // HW_COMPOSER|HW_RENDER|HW_TEXTURE
  test(base,              "base-composer");
  test(base|0x10000000,   "base|bit28");
  test(base|0x20000000,   "base|bit29");
  test(base|0x40000000,   "base|bit30");
  test(base|0x50000000,   "base|bit28+30");
  test(base|0x60000000,   "base|bit29+30");
  test(base|0x70000000,   "base|bit28+29+30");
  test(base|0x80000000,   "base|bit31");
  test(base|(1ULL<<32),   "base|bit32");
  test(base|(1ULL<<40),   "base|bit40");
  test(base|(1ULL<<48),   "base|bit48");
  test(0x200|0x100,       "render-only");
  test(0x200|0x100|0x40000000,"render|bit30");
  printf("done\n");
  return 0;
}
