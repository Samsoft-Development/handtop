/*
 * HandTop: box64 may be built on a newer glibc (Ubuntu 26.04 has 2.43) but must run on every
 * distribution HandTop offers, down to Debian 13 (glibc 2.41). glibc 2.43 gave these float
 * functions new symbol versions; bind box64's references to the arm64 originals (GLIBC_2.17),
 * which newer glibc keeps. build-windows.sh force-includes this header and still refuses a
 * box64 that needs a newer glibc for anything else.
 */
#ifndef HANDTOP_GLIBC_COMPAT_H
#define HANDTOP_GLIBC_COMPAT_H
/* Force-included before anything else, so no libc header (not even features.h: the sources
   define _GNU_SOURCE first) may be included here. The package is glibc-only anyway. */
#if defined(__aarch64__) && defined(__linux__)
__asm__(".symver acosf,acosf@GLIBC_2.17");
__asm__(".symver acoshf,acoshf@GLIBC_2.17");
__asm__(".symver asinf,asinf@GLIBC_2.17");
__asm__(".symver atan2f,atan2f@GLIBC_2.17");
__asm__(".symver coshf,coshf@GLIBC_2.17");
__asm__(".symver log10f,log10f@GLIBC_2.17");
__asm__(".symver sinhf,sinhf@GLIBC_2.17");
__asm__(".symver sqrtf,sqrtf@GLIBC_2.17");
#endif
#endif
