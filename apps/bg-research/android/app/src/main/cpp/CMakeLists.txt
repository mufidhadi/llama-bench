cmake_minimum_required(VERSION 3.18.1)
project("cactusjni" CXX)

add_library(cactusjni SHARED cactus_jni.cpp)

target_include_directories(cactusjni PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/include)

target_link_libraries(cactusjni
    PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/libs/arm64-v8a/libcactus.a
    log
)

target_compile_options(cactusjni PRIVATE -O2 -fexceptions)
