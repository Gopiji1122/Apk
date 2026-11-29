cmake_minimum_required(VERSION 3.22.1)
project("oneshot_raw_engine")

add_library(
    oneshot_raw_engine
    SHARED
    raw_engine.cpp
)

find_library(log-lib log)
find_library(jnigraphics-lib jnigraphics)

target_link_libraries(
    oneshot_raw_engine
    ${jnigraphics-lib}
    ${log-lib}
    m
)
