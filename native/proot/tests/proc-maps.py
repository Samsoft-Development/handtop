#!/usr/bin/env python3
# Checks that /proc/<pid>/maps shows guest paths under proot. The kernel writes host paths there
# (".../files/linux/rootfs/usr/lib/..."), which do not exist inside Linux; VLC finds its plugin
# directory from this file and started without any plugin.
#
# Run inside HandTop's Linux: python3 proc-maps.py
# Exit code 0 when every case passes.
import mmap
import os
import subprocess
import sys
import threading

ME = os.path.realpath(sys.executable)  # e.g. /usr/bin/python3.13, mapped by this process


def paths(maps_file):
    """The file paths named in a maps file."""
    found = []
    with open(maps_file) as f:
        for line in f:
            fields = line.split(maxsplit=5)
            if len(fields) == 6 and fields[5].startswith("/"):
                found.append(fields[5].rstrip("\n"))
    return found


def check_guest_paths(maps_file, program):
    named = paths(maps_file)
    assert program in named, f"{program} not in {maps_file}: {named[:3]}"
    host_like = [p for p in named if "/files/linux/rootfs/" in p]
    assert not host_like, f"host paths in {maps_file}: {host_like[:3]}"


def self_maps():
    check_guest_paths("/proc/self/maps", ME)


def pid_maps():
    check_guest_paths(f"/proc/{os.getpid()}/maps", ME)


def thread_maps():
    result = {}

    def body():
        try:
            check_guest_paths(f"/proc/{os.getpid()}/task/{threading.get_native_id()}/maps", ME)
            result["ok"] = True
        except AssertionError as e:
            result["error"] = e

    worker = threading.Thread(target=body)
    worker.start()
    worker.join()
    if "error" in result:
        raise result["error"]


def other_process_maps():
    child = subprocess.Popen(["sleep", "5"])
    try:
        program = os.path.realpath("/proc/%d/exe" % child.pid)
        # The child has exec'd sleep once its exe is not python any more.
        for _ in range(50):
            program = os.path.realpath("/proc/%d/exe" % child.pid)
            if program != ME:
                break
            threading.Event().wait(0.05)
        check_guest_paths(f"/proc/{child.pid}/maps", program)
    finally:
        child.kill()
        child.wait()


def deleted_file_keeps_its_mark():
    path = "/root/proc-maps-test.bin"
    with open(path, "wb") as f:
        f.write(b"\0" * 4096)
    f = open(path, "r+b")
    m = mmap.mmap(f.fileno(), 4096)
    os.unlink(path)
    try:
        named = paths("/proc/self/maps")
        assert f"{path} (deleted)" in named, f"no '{path} (deleted)' in {[p for p in named if 'proc-maps' in p]}"
    finally:
        m.close()
        f.close()


def pseudo_entries_stay():
    with open("/proc/self/maps") as f:
        text = f.read()
    assert "[stack]" in text, "no [stack] line"


CASES = [self_maps, pid_maps, thread_maps, other_process_maps, deleted_file_keeps_its_mark, pseudo_entries_stay]

failed = 0
for case in CASES:
    try:
        case()
        print(f"PASS {case.__name__}")
    except Exception as e:  # noqa: BLE001 - report every failure and go on
        failed += 1
        print(f"FAIL {case.__name__}: {e}")
print(f"{len(CASES) - failed}/{len(CASES)} passed")
sys.exit(1 if failed else 0)
