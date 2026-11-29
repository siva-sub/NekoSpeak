// Android compatibility header for Open JTalk
#ifndef ANDROID_COMPAT_H
#define ANDROID_COMPAT_H

// Android NDK compatibility - provide missing POSIX definitions
#include <fcntl.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <unistd.h>

// For C++ code that expects these in global namespace
#ifndef O_RDONLY
#define O_RDONLY 0
#endif

#ifndef O_RDWR  
#define O_RDWR 2
#endif

// MeCab version strings
#ifndef PACKAGE
#define PACKAGE "open_jtalk"
#endif

#ifndef VERSION
#define VERSION "1.11.2"
#endif

#ifndef PACKAGE_VERSION
#define PACKAGE_VERSION "1.11.2"
#endif

#ifndef DIC_VERSION
#define DIC_VERSION 102
#endif

#endif // ANDROID_COMPAT_H