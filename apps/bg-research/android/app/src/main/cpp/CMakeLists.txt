cmake_minimum_required(VERSION 3.13)

# Same entry point as React Native's default app setup (builds appmodules /
# TurboModules for the New Architecture), extended with our Cactus JNI lib.
project(appmodules)

include(${REACT_ANDROID_DIR}/cmake-utils/ReactNative-application.cmake)

add_library(cactusjni SHARED cactus/cactus_jni.cpp)
target_include_directories(cactusjni PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/cactus/include)
target_link_libraries(cactusjni
    PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/cactus/libs/arm64-v8a/libcactus.a
    log
)
target_compile_options(cactusjni PRIVATE -O2 -fexceptions)
