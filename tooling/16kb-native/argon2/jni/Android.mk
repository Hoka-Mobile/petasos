LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE     := argon2
LOCAL_C_INCLUDES := $(LOCAL_PATH)/include $(LOCAL_PATH)/argon2src $(LOCAL_PATH)/argon2src/blake2
LOCAL_CFLAGS     += -Wall
LOCAL_LDFLAGS    += -Wl,-z,max-page-size=16384
LOCAL_SRC_FILES  := org_signal_argon2_Argon2Native.c \
                    argon2src/blake2/blake2b.c \
                    argon2src/argon2.c \
                    argon2src/core.c \
                    argon2src/encoding.c \
                    argon2src/genkat.c \
                    argon2src/ref.c \
                    argon2src/thread.c
include $(BUILD_SHARED_LIBRARY)
