/*
 * Copyright (C) 2021 The Android Open Source Project
 * SPDX-License-Identifier: Apache-2.0
 *
 * franklin vendor shim: the one symbol the LineageOS g12 blob libamlaudiohal@7.0.so imports from
 * libaudioclient_aidl_conversion.so. Body copied verbatim from
 * frameworks/av/media/libaudioclient/AidlConversion.cpp (AOSP 17). In AOSP 17 that library is
 * system-only; vendor code must not load the system copy, so this vendor build provides it,
 * linked against the vendor (V5) audio common types exactly like the blob expects.
 */
#include <android/media/MicrophoneInfoFw.h>
#include <media/AidlConversionCppNdk.h>
#include <media/AidlConversionUtil.h>
#include <system/audio.h>

namespace android {

ConversionResult<media::MicrophoneInfoFw>
legacy2aidl_audio_microphone_characteristic_t_MicrophoneInfoFw(
        const audio_microphone_characteristic_t& legacy) {
    media::MicrophoneInfoFw aidl;
    RETURN_IF_ERROR(legacy2aidl_audio_microphone_characteristic_t_MicrophoneInfos(
                    legacy, &aidl.info, &aidl.dynamic));
    aidl.portId = VALUE_OR_RETURN(legacy2aidl_audio_port_handle_t_int32_t(legacy.id));
    return aidl;
}

}  // namespace android
