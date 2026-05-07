cmake_minimum_required(VERSION 3.22.1)
project(ScriptLoader)

set(SCRIPTX_DIR ${CMAKE_CURRENT_LIST_DIR}/third_party/scriptx)
set(LUA_DIR ${CMAKE_CURRENT_LIST_DIR}/third_party/lua/src)

file(GLOB LUA_SOURCES CONFIGURE_DEPENDS
        ${LUA_DIR}/*.c
)
list(REMOVE_ITEM LUA_SOURCES
        ${LUA_DIR}/lua.c
        ${LUA_DIR}/luac.c
)

add_library(
        lua_runtime
        STATIC
        ${LUA_SOURCES}
)

target_include_directories(
        lua_runtime
        PUBLIC
        ${LUA_DIR}
)

add_library(
        scriptx_runtime
        STATIC
        ${SCRIPTX_DIR}/src/Engine.cc
        ${SCRIPTX_DIR}/src/Native.cc
        ${SCRIPTX_DIR}/src/Reference.cc
        ${SCRIPTX_DIR}/src/Scope.cc
        ${SCRIPTX_DIR}/src/Utils.cc
        ${SCRIPTX_DIR}/src/utils/Helper.cc
        ${SCRIPTX_DIR}/src/utils/MessageQueue.cc
        ${SCRIPTX_DIR}/src/utils/ThreadPool.cc
        ${SCRIPTX_DIR}/backend/Lua/LuaByteBufferImpl.cc
        ${SCRIPTX_DIR}/backend/Lua/LuaEngine.cc
        ${SCRIPTX_DIR}/backend/Lua/LuaEngine-Native.cc
        ${SCRIPTX_DIR}/backend/Lua/LuaException.cc
        ${SCRIPTX_DIR}/backend/Lua/LuaHelper.cc
        ${SCRIPTX_DIR}/backend/Lua/LuaLocalReference.cc
        ${SCRIPTX_DIR}/backend/Lua/LuaNative.cc
        ${SCRIPTX_DIR}/backend/Lua/LuaScope.cc
        ${SCRIPTX_DIR}/backend/Lua/LuaUtils.cc
        ${SCRIPTX_DIR}/backend/Lua/LuaValue.cc
)

target_include_directories(
        scriptx_runtime
        PUBLIC
        ${SCRIPTX_DIR}/src/include
        ${SCRIPTX_DIR}/src
        ${LUA_DIR}
)

target_compile_options(
        scriptx_runtime
        PRIVATE
        -DSCRIPTX_BACKEND_TRAIT_PREFIX=../backend/Lua/trait/Trait
)

target_link_libraries(
        scriptx_runtime
        PUBLIC
        lua_runtime
)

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

target_include_directories(
        ScriptLoader
        PRIVATE
        ${SCRIPTX_DIR}/src/include
        ${SCRIPTX_DIR}/src
        ${LUA_DIR}
)

target_compile_options(
        ScriptLoader
        PRIVATE
        -DSCRIPTX_BACKEND_TRAIT_PREFIX=../backend/Lua/trait/Trait
)

find_library(
        log-lib
        log
)

target_link_libraries(
        ScriptLoader
        scriptx_runtime
        ${log-lib}
        dl
        m
)
