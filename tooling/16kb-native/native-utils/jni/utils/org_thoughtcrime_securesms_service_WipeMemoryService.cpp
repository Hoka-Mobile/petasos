#include <jni.h>
#include <stdlib.h>
#include <unistd.h>
#include <stdint.h>

static size_t native_page_size() {
  long s = sysconf(_SC_PAGESIZE);
  return s > 0 ? (size_t) s : 4096u;
}

extern "C" JNIEXPORT jlong JNICALL
Java_org_thoughtcrime_securesms_service_WipeMemoryService_allocPages(JNIEnv *, jclass, jint count) {
  if (count <= 0) return 0;
  size_t bytes = (size_t) count * native_page_size();
  void *p = malloc(bytes);
  return (jlong) (intptr_t) p;
}

extern "C" JNIEXPORT void JNICALL
Java_org_thoughtcrime_securesms_service_WipeMemoryService_freePages(JNIEnv *, jclass, jlong p) {
  free((void *) (intptr_t) p);
}

extern "C" JNIEXPORT void JNICALL
Java_org_thoughtcrime_securesms_service_WipeMemoryService_wipePage(JNIEnv *, jclass, jlong p, jint index) {
  size_t ps = native_page_size();
  unsigned char *page = ((unsigned char *) (intptr_t) p) + ((size_t) index * ps);
  for (size_t i = 0; i < ps; i += 4) {
    uint32_t v = (uint32_t) rand();
    if (i + 3 < ps) {
      page[i] = (unsigned char) (v);
      page[i + 1] = (unsigned char) (v >> 8);
      page[i + 2] = (unsigned char) (v >> 16);
      page[i + 3] = (unsigned char) (v >> 24);
    } else {
      for (size_t j = i; j < ps; j++) page[j] = (unsigned char) (rand() & 0xff);
    }
  }
}

extern "C" JNIEXPORT jint JNICALL
Java_org_thoughtcrime_securesms_service_WipeMemoryService_getPageSize(JNIEnv *, jclass) {
  return (jint) native_page_size();
}
