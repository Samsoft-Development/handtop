/*
 * HandTop: box64 linked with -Wl,--wrap=mprotect, so every mprotect() call box64 makes, its
 * own and those of the x86 programs it runs, goes through here.
 *
 * Android does not let an app make a private file mapping executable once it has been
 * written to (SELinux "execmod", targetSdk >= 29). Wine maps Windows DLLs from files,
 * relocates them in place (the phone's 39-bit address space rarely gives a DLL its
 * preferred base) and then asks for read+execute: Android answers EACCES and Wine stops.
 * box64 never runs x86 pages natively (its dynarec translates them into its own memory),
 * so the native page does not need the execute bit: retry the call without it.
 */
#include <errno.h>
#include <stddef.h>
#include <sys/mman.h>

int __real_mprotect(void *addr, size_t len, int prot);

int __wrap_mprotect(void *addr, size_t len, int prot)
{
    int ret = __real_mprotect(addr, len, prot);
    if (ret == -1 && errno == EACCES && (prot & PROT_EXEC))
        ret = __real_mprotect(addr, len, prot & ~PROT_EXEC);
    return ret;
}
