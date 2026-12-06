cmake_minimum_required(VERSION 3.22.1)
cmake_policy(SET CMP0077 NEW)

project(openjtalk_g2p C CXX)

set(OPEN_JTALK_VERSION 1.10)
set(CMAKE_C_STANDARD 99)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_CXX_STANDARD 11)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Suppress deprecated register warnings in old code
if(CMAKE_CXX_COMPILER_ID MATCHES "Clang|GNU")
    add_compile_options(-Wno-deprecated-register)
endif()

set(SRC_DIR ${CMAKE_CURRENT_SOURCE_DIR}/src)

# Generate config.h for Android
file(WRITE ${CMAKE_BINARY_DIR}/mecab/config.h
"#ifndef MECAB_CONFIG_H
#define MECAB_CONFIG_H
#define HAVE_CTYPE_H 1
#define HAVE_DIRENT_H 1
#define HAVE_FCNTL_H 1
#define HAVE_INTTYPES_H 1
#define HAVE_MEMORY_H 1
#define HAVE_STDINT_H 1
#define HAVE_STDLIB_H 1
#define HAVE_STRINGS_H 1
#define HAVE_STRING_H 1
#define HAVE_SYS_MMAN_H 1
#define HAVE_SYS_STAT_H 1
#define HAVE_SYS_TYPES_H 1
#define HAVE_UNISTD_H 1
#define HAVE_GETENV 1
#define HAVE_MMAP 1
#define HAVE_OPENDIR 1
#define HAVE_STRSTR 1
#define DIC_VERSION 102
#define MECAB_DEFAULT_RC \"dummy\"
#define CHARSET_UTF_8 1
#define PACKAGE \"open_jtalk\"
#define VERSION \"${OPEN_JTALK_VERSION}\"
#endif
")

include_directories(
    ${SRC_DIR}/mecab/src
    ${SRC_DIR}/text2mecab
    ${SRC_DIR}/mecab2njd
    ${SRC_DIR}/njd
    ${SRC_DIR}/njd_set_pronunciation
    ${SRC_DIR}/njd_set_digit
    ${SRC_DIR}/njd_set_accent_phrase
    ${SRC_DIR}/njd_set_accent_type
    ${SRC_DIR}/njd_set_long_vowel
    ${SRC_DIR}/njd_set_unvoiced_vowel
    ${SRC_DIR}/njd2jpcommon
    ${SRC_DIR}/jpcommon
    ${CMAKE_BINARY_DIR}/mecab
)

file(GLOB MECAB_SRCS ${SRC_DIR}/mecab/src/*.c ${SRC_DIR}/mecab/src/*.cpp)
file(GLOB TEXT2MECAB_SRCS ${SRC_DIR}/text2mecab/*.c ${SRC_DIR}/text2mecab/*.cpp)
file(GLOB MECAB2NJD_SRCS ${SRC_DIR}/mecab2njd/*.c ${SRC_DIR}/mecab2njd/*.cpp)
file(GLOB NJD_SRCS ${SRC_DIR}/njd/*.c ${SRC_DIR}/njd/*.cpp)
file(GLOB NJD_SET_PRONUN_SRCS ${SRC_DIR}/njd_set_pronunciation/*.c ${SRC_DIR}/njd_set_pronunciation/*.cpp)
file(GLOB NJD_SET_DIGIT_SRCS ${SRC_DIR}/njd_set_digit/*.c ${SRC_DIR}/njd_set_digit/*.cpp)
file(GLOB NJD_SET_ACCENT_PHRASE_SRCS ${SRC_DIR}/njd_set_accent_phrase/*.c ${SRC_DIR}/njd_set_accent_phrase/*.cpp)
file(GLOB NJD_SET_ACCENT_TYPE_SRCS ${SRC_DIR}/njd_set_accent_type/*.c ${SRC_DIR}/njd_set_accent_type/*.cpp)
file(GLOB NJD_SET_LONG_VOWEL_SRCS ${SRC_DIR}/njd_set_long_vowel/*.c ${SRC_DIR}/njd_set_long_vowel/*.cpp)
file(GLOB NJD_SET_UNVOICED_VOWEL_SRCS ${SRC_DIR}/njd_set_unvoiced_vowel/*.c ${SRC_DIR}/njd_set_unvoiced_vowel/*.cpp)
file(GLOB NJD2JPCOMMON_SRCS ${SRC_DIR}/njd2jpcommon/*.c ${SRC_DIR}/njd2jpcommon/*.cpp)
file(GLOB JPCOMMON_SRCS ${SRC_DIR}/jpcommon/*.c ${SRC_DIR}/jpcommon/*.cpp)

add_library(openjtalk SHARED
    ${MECAB_SRCS}
    ${TEXT2MECAB_SRCS}
    ${MECAB2NJD_SRCS}
    ${NJD_SRCS}
    ${NJD_SET_PRONUN_SRCS}
    ${NJD_SET_DIGIT_SRCS}
    ${NJD_SET_ACCENT_PHRASE_SRCS}
    ${NJD_SET_ACCENT_TYPE_SRCS}
    ${NJD_SET_LONG_VOWEL_SRCS}
    ${NJD_SET_UNVOICED_VOWEL_SRCS}
    ${NJD2JPCOMMON_SRCS}
    ${JPCOMMON_SRCS}
)

target_compile_definitions(openjtalk PRIVATE
    HAVE_CONFIG_H
    DIC_VERSION=102
    MECAB_DEFAULT_RC=\"dummy\"
    MECAB_WITHOUT_SHARE_DIC
    PACKAGE=\"open_jtalk\"
    VERSION=\"${OPEN_JTALK_VERSION}\"
    CHARSET_UTF_8
    MECAB_UTF8_USE_ONLY
)

find_library(log-lib log)
target_link_libraries(openjtalk ${log-lib})