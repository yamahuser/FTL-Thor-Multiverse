#!/bin/sh
set -eu
root=$(pwd)
cd native/android/engine/src/main/jni
for abi in arm64-v8a x86_64; do
    "$ANDROID_NDK_HOME/ndk-build" NDK_PROJECT_PATH=. APP_BUILD_SCRIPT=Android.mk NDK_APPLICATION_MK=Application.mk APP_ABI="$abi"
    mkdir -p "$root/src/main/jniLibs/$abi"
    cp libs/"$abi"/*.so "$root/src/main/jniLibs/$abi/"
done
