cmake_minimum_required(VERSION 3.22)
project(gdalbridge CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(GDAL CONFIG REQUIRED)

set(RUST_CORE "${CMAKE_CURRENT_SOURCE_DIR}/../geolab_core/target/aarch64-linux-android/release/libgeolab_core.a")

add_library(gdalbridge SHARED gdalbridge.cpp)

if(TARGET GDAL::GDAL)
    target_link_libraries(gdalbridge PRIVATE GDAL::GDAL log)
else()
    target_include_directories(gdalbridge PRIVATE ${GDAL_INCLUDE_DIRS})
    target_link_libraries(gdalbridge PRIVATE ${GDAL_LIBRARIES} log)
endif()

target_link_libraries(gdalbridge PRIVATE ${RUST_CORE} dl m)

target_link_options(gdalbridge PRIVATE "-Wl,-s" "-Wl,-z,max-page-size=16384" "-Wl,--gc-sections")
