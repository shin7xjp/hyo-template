cmake_minimum_required(VERSION 3.22)
project(hyo_app LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Locate hyo-core framework without hardcoded developer paths
if(DEFINED HYO_CORE_DIR AND EXISTS "${HYO_CORE_DIR}/CMakeLists.txt")
    set(HYO_CORE_PATH "${HYO_CORE_DIR}")
elseif(DEFINED ENV{HYO_CORE_DIR} AND EXISTS "$ENV{HYO_CORE_DIR}/CMakeLists.txt")
    set(HYO_CORE_PATH "$ENV{HYO_CORE_DIR}")
elseif(DEFINED ENV{HYO_SDK_DIR} AND EXISTS "$ENV{HYO_SDK_DIR}/core/CMakeLists.txt")
    set(HYO_CORE_PATH "$ENV{HYO_SDK_DIR}/core")
elseif(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/../../hyo-core/CMakeLists.txt")
    set(HYO_CORE_PATH "${CMAKE_CURRENT_SOURCE_DIR}/../../hyo-core")
else()
    message(FATAL_ERROR
        "Could not locate hyo-core. Set HYO_CORE_DIR or HYO_SDK_DIR environment variable "
        "to point to your Hyo SDK installation."
    )
endif()

message(STATUS "Using Hyo Core from: ${HYO_CORE_PATH}")

add_subdirectory(
    "${HYO_CORE_PATH}"
    "${CMAKE_CURRENT_BINARY_DIR}/hyo-core-build"
)
