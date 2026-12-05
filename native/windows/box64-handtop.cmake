# HandTop additions to box64, appended to box64's CMakeLists.txt by build-windows.sh:
# the execmod retry (see box64-mprotect-retry.c) wraps every mprotect() call of the box64 target.
target_sources(${BOX64} PRIVATE ${CMAKE_SOURCE_DIR}/handtop/box64-mprotect-retry.c)
target_link_options(${BOX64} PRIVATE "LINKER:--wrap=mprotect")
