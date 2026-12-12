cmake_minimum_required(VERSION 3.22)
project(rustclient_hooks LANGUAGES CXX)

set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_CXX_STANDARD 23)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(rustclient_hooks SHARED
    RustClientHooks.cpp
    PingHook.cpp
    CoordsHook.cpp
    ReachHook.cpp
)

target_include_directories(rustclient_hooks PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${CMAKE_SOURCE_DIR}/preloader/include
)

target_compile_options(rustclient_hooks PRIVATE
    -fexceptions
    -frtti
    -fvisibility=hidden
    -fvisibility-inlines-hidden
    -O3
)

target_link_libraries(rustclient_hooks PRIVATE
    preloader
    android
    log
)

target_link_options(rustclient_hooks PRIVATE
    -Wl,--exclude-libs,ALL
    -Wl,-Bsymbolic
    -Wl,-z,max-page-size=16384
)
