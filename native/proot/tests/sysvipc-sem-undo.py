#!/usr/bin/env python3
# Checks SEM_UNDO in proot's System V IPC emulation (--sysvipc): when a process ends, the kernel
# reverts the semaphore operations it made with SEM_UNDO. Audacity relies on it: it holds a
# semaphore with SEM_UNDO while it runs, and without the undo its next start finds the semaphore
# taken, decides another Audacity is running, and fails ("unrecoverable error during startup").
#
# Run inside HandTop's Linux (proot with --sysvipc): python3 sysvipc-sem-undo.py
# Exit code 0 when every case passes. Each case makes its own semaphore set and removes it.
import ctypes
import os
import sys
import threading
import time

IPC_PRIVATE, IPC_CREAT, IPC_RMID = 0, 0o1000, 0
GETVAL, SETVAL = 12, 16
SEM_UNDO = 0x1000

libc = ctypes.CDLL(None, use_errno=True)


class Sembuf(ctypes.Structure):
    _fields_ = [("sem_num", ctypes.c_ushort), ("sem_op", ctypes.c_short), ("sem_flg", ctypes.c_short)]


def new_set(value):
    sid = libc.semget(IPC_PRIVATE, 1, IPC_CREAT | 0o600)
    assert sid >= 0, f"semget: errno {ctypes.get_errno()}"
    set_value(sid, value)
    return sid


def set_value(sid, value):
    assert libc.semctl(sid, 0, SETVAL, ctypes.c_long(value)) == 0, f"SETVAL: errno {ctypes.get_errno()}"


def value(sid):
    return libc.semctl(sid, 0, GETVAL)


def semop(sid, op, flags=0):
    buf = Sembuf(0, op, flags)
    if libc.semop(sid, ctypes.byref(buf), 1) != 0:
        raise OSError(ctypes.get_errno(), "semop")


def remove(sid):
    libc.semctl(sid, 0, IPC_RMID)


def in_child(body):
    """Runs body() in a forked process and waits for it; the child exits right after body()."""
    pid = os.fork()
    if pid == 0:
        code = 1
        try:
            body()
            code = 0
        finally:
            os._exit(code)
    _, status = os.waitpid(pid, 0)
    assert os.waitstatus_to_exitcode(status) == 0, "child failed"


def wait_exit(pid, seconds):
    """True if the process ended within the time; otherwise kills it."""
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        done, _ = os.waitpid(pid, os.WNOHANG)
        if done:
            return True
        time.sleep(0.05)
    os.kill(pid, 9)
    os.waitpid(pid, 0)
    return False


def undo_on_exit():
    sid = new_set(1)
    in_child(lambda: semop(sid, -1, SEM_UNDO))
    got = value(sid)
    remove(sid)
    assert got == 1, f"value after the holder exited: {got}, want 1"


def no_undo_without_flag():
    sid = new_set(1)
    in_child(lambda: semop(sid, -1))
    got = value(sid)
    remove(sid)
    assert got == 0, f"value: {got}, want 0"


def undo_kept_across_exec():
    sid = new_set(1)
    pid = os.fork()
    if pid == 0:
        try:
            semop(sid, -1, SEM_UNDO)
            os.execv("/bin/sh", ["sh", "-c", "exit 0"])
        finally:
            os._exit(1)
    os.waitpid(pid, 0)
    got = value(sid)
    remove(sid)
    assert got == 1, f"value after exec and exit: {got}, want 1"


def setval_clears_undo():
    sid = new_set(1)

    def body():
        semop(sid, -1, SEM_UNDO)
        set_value(sid, 5)

    in_child(body)
    got = value(sid)
    remove(sid)
    assert got == 5, f"value: {got}, want 5 (SETVAL drops pending undo)"


def undo_clamped_at_zero():
    sid = new_set(0)

    def body():
        semop(sid, +1, SEM_UNDO)  # adjustment -1
        semop(sid, -1)            # value back to 0 without undo

    in_child(body)
    got = value(sid)
    remove(sid)
    assert got == 0, f"value: {got}, want 0 (0 + -1 is clamped)"


def undo_wakes_waiter():
    sid = new_set(1)
    holder = os.fork()
    if holder == 0:
        try:
            semop(sid, -1, SEM_UNDO)
            time.sleep(1)
        finally:
            os._exit(0)
    time.sleep(0.3)  # the holder has the semaphore by now
    waiter = os.fork()
    if waiter == 0:
        try:
            semop(sid, -1)  # blocks until the holder's undo releases it
            os._exit(0)
        finally:
            os._exit(1)
    os.waitpid(holder, 0)
    woke = wait_exit(waiter, 5)
    remove(sid)
    assert woke, "a process waiting on the semaphore was not woken by the holder's exit"


def thread_exit_keeps_undo():
    sid = new_set(1)
    results = {}

    def body():
        worker = threading.Thread(target=lambda: semop(sid, -1, SEM_UNDO))
        worker.start()
        worker.join()
        results["after thread"] = value(sid)
        if results["after thread"] != 0:
            raise AssertionError(f"value after the thread ended: {results['after thread']}, want 0")

    in_child(body)
    got = value(sid)
    remove(sid)
    assert got == 1, f"value after the process exited: {got}, want 1"


def removed_set_then_exit():
    sid = new_set(1)
    holder = os.fork()
    if holder == 0:
        try:
            semop(sid, -1, SEM_UNDO)
            time.sleep(0.6)
        finally:
            os._exit(0)
    time.sleep(0.3)
    remove(sid)
    os.waitpid(holder, 0)
    # The emulation still works after an undo for a removed set.
    again = new_set(1)
    in_child(lambda: semop(again, -1, SEM_UNDO))
    got = value(again)
    remove(again)
    assert got == 1, f"value: {got}, want 1"


CASES = [
    undo_on_exit,
    no_undo_without_flag,
    undo_kept_across_exec,
    setval_clears_undo,
    undo_clamped_at_zero,
    undo_wakes_waiter,
    thread_exit_keeps_undo,
    removed_set_then_exit,
]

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
