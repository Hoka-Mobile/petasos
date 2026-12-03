LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE     := native-utils
LOCAL_C_INCLUDES := $(LOCAL_PATH)/utils/
LOCAL_CFLAGS     += -Wall
LOCAL_LDFLAGS    += -Wl,-z,max-page-size=16384
LOCAL_SRC_FILES  := utils/org_thoughtcrime_securesms_util_FileUtils.cpp \
                    utils/org_thoughtcrime_securesms_service_WipeMemoryService.cpp
include $(BUILD_SHARED_LIBRARY)
