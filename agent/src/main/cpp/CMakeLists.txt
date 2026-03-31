cmake_minimum_required(VERSION 3.22.1)
project(ScriptLoader)

include_directories(
        gen
)

add_library(
        ScriptLoader
        SHARED
        ScriptLoader.cpp
        VisionNative.cpp
        UinputNative.cpp
        EvdevTouchNative.cpp
)

find_library(
        log-lib
        log
)

target_link_libraries(
        ScriptLoader
        ${log-lib}
)
