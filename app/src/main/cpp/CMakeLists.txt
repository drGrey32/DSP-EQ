cmake_minimum_required(VERSION 3.22.1)
project(soundstage_i2c C)
add_library(soundstage_i2c SHARED i2c.c)
target_link_libraries(soundstage_i2c log)
