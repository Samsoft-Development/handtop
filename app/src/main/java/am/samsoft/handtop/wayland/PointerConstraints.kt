package am.samsoft.handtop.wayland

/**
 * zwp_pointer_constraints_v1: a game locks the pointer to its window for mouse look. HandTop
 * answers a lock with Android's pointer capture (see [am.samsoft.handtop.wm.MouseCapture]):
 * the cursor is hidden and the game gets the mouse's movements through
 * zwp_relative_pointer_v1. A confinement (the cursor kept inside the window) is accepted, but
 * Android cannot hold a visible cursor inside a window: it is never activated.
 */
class PointerConstraints(client: Client, id: Int) : Resource(client, id, 1) {
    override val iface = "zwp_pointer_constraints_v1"

    override fun dispatch(opcode: Int, r: MessageReader) {
        when (opcode) {
            0 -> destroy()
            1, 2 -> { // lock_pointer / confine_pointer(id, surface, pointer, region, lifetime)
                val newId = r.newId()
                val surface = client.require<WlSurface>(r.obj())
                r.obj() // the wl_pointer: HandTop has one seat, one pointer
                r.obj() // region: the whole surface is fine for a hidden cursor
                val persistent = r.uint() == LIFETIME_PERSISTENT
                val seat = client.server.seat
                if (seat.constraints.containsKey(surface)) {
                    throw ProtocolError(id, ERROR_ALREADY_CONSTRAINED, "the surface already has a constraint")
                }
                if (opcode == 1) {
                    seat.lockRequested(client.register(LockedPointer(client, newId, surface, persistent)))
                } else {
                    seat.constraints[surface] = client.register(ConfinedPointer(client, newId, surface))
                }
            }
            else -> super.dispatch(opcode, r)
        }
    }

    private companion object {
        const val ERROR_ALREADY_CONSTRAINED = 1
        const val LIFETIME_PERSISTENT = 2
    }
}

/**
 * A pointer lock on [surface]. Active while HandTop holds the mouse for the window; a oneshot
 * lock is spent once it ends, a persistent one can become active again (a click into the window).
 */
class LockedPointer(
    client: Client,
    id: Int,
    val surface: WlSurface,
    private val persistent: Boolean,
) : Resource(client, id, 1) {
    override val iface = "zwp_locked_pointer_v1"

    var active = false
        private set

    /** A oneshot lock that ended: it never becomes active again. */
    var spent = false
        private set

    override fun dispatch(opcode: Int, r: MessageReader) {
        when (opcode) {
            0 -> destroy()
            1 -> { r.fixed(); r.fixed() } // set_cursor_position_hint: the cursor shows where it was
            2 -> r.obj() // set_region
            else -> super.dispatch(opcode, r)
        }
    }

    fun activate() {
        if (active || spent) return
        active = true
        event(0)
        client.flush()
    }

    fun deactivate() {
        if (!active) return
        active = false
        if (!persistent) spent = true
        event(1)
        client.flush()
    }

    override fun destroyed() = client.server.seat.constraintGone(this, surface)
}

/** A pointer confinement: accepted and never activated (see [PointerConstraints]). */
class ConfinedPointer(client: Client, id: Int, private val surface: WlSurface) : Resource(client, id, 1) {
    override val iface = "zwp_confined_pointer_v1"

    override fun dispatch(opcode: Int, r: MessageReader) {
        when (opcode) {
            0 -> destroy()
            1 -> r.obj() // set_region
            else -> super.dispatch(opcode, r)
        }
    }

    override fun destroyed() = client.server.seat.constraintGone(this, surface)
}

/** zwp_relative_pointer_manager_v1: the mouse's movements, for a locked pointer. */
class RelativePointerManager(client: Client, id: Int) : Resource(client, id, 1) {
    override val iface = "zwp_relative_pointer_manager_v1"

    override fun dispatch(opcode: Int, r: MessageReader) {
        when (opcode) {
            0 -> destroy()
            1 -> { // get_relative_pointer(id, pointer)
                val newId = r.newId()
                r.obj()
                client.server.seat.relativePointers += client.register(RelativePointer(client, newId))
            }
            else -> super.dispatch(opcode, r)
        }
    }
}

class RelativePointer(client: Client, id: Int) : Resource(client, id, 1) {
    override val iface = "zwp_relative_pointer_v1"

    override fun dispatch(opcode: Int, r: MessageReader) {
        if (opcode == 0) destroy() else super.dispatch(opcode, r)
    }

    /** relative_motion: [utime] in microseconds; HandTop has no acceleration to leave out. */
    fun motion(utime: Long, dx: Double, dy: Double) = event(0) {
        uint((utime ushr 32).toInt())
        uint(utime.toInt())
        fixed(dx)
        fixed(dy)
        fixed(dx)
        fixed(dy)
    }

    override fun destroyed() {
        client.server.seat.relativePointers.remove(this)
    }
}
