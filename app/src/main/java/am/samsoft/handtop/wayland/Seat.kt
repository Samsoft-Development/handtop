package am.samsoft.handtop.wayland

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.KeyEvent
import android.view.PointerIcon
import android.view.View

/** The single seat: routes Android input to the focused client's pointer and keyboard. */
class Seat(private val server: WaylandServer) {

    val pointers = ArrayList<WlPointer>()
    val keyboards = ArrayList<WlKeyboard>()

    private val focus = PointerFocus<WlSurface>()
    val pointerFocus: WlSurface? get() = focus.surface
    var keyboardFocus: WlSurface? = null
        private set
    private var modifiers = 0

    // ---- cursor: the pointer image a program sets (I-beam over text, arrows on borders) ----

    /** The view the mouse is over (a Linux window or the popup layer); it shows the icon. */
    var cursorView: View? = null
    private var cursorSurface: WlSurface? = null
    private var cursorHidden = false
    private var hotX = 0
    private var hotY = 0

    /** wl_pointer.set_cursor from [client]; a null surface hides the pointer. */
    fun setCursor(client: Client, surface: WlSurface?, hotspotX: Int, hotspotY: Int) {
        if (pointerFocus?.client !== client) return // only the program under the pointer
        cursorSurface = surface
        cursorHidden = surface == null
        hotX = hotspotX
        hotY = hotspotY
        applyCursor()
    }

    fun cursorCommitted(surface: WlSurface) {
        if (surface === cursorSurface) applyCursor()
    }

    private fun applyCursor() {
        val view = cursorView ?: return
        val icon = if (cursorHidden) {
            PointerIcon.getSystemIcon(view.context, PointerIcon.TYPE_NULL)
        } else {
            val surface = cursorSurface ?: return
            // A GPU bitmap reaches the system only through a read-back, and on a Galaxy S24 that
            // once failed and crashed the app at the next mouse event. The surface keeps cursors
            // in software; this is the safety net.
            val bitmap = surface.bitmap?.let {
                if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it
            } ?: return
            val scale = surface.bufferScale
            try {
                PointerIcon.create(
                    bitmap,
                    (hotX * scale).toFloat().coerceIn(0f, (bitmap.width - 1).toFloat()),
                    (hotY * scale).toFloat().coerceIn(0f, (bitmap.height - 1).toFloat()),
                )
            } catch (_: IllegalArgumentException) {
                return
            }
        }
        view.pointerIcon = icon
    }

    private fun time() = SystemClock.uptimeMillis().toInt()

    // ---- pointer ----

    fun pointerMotion(surface: WlSurface, x: Double, y: Double) {
        if (activeLock != null) return // a locked pointer only moves (relativeMotion)
        if (pointerFocus !== surface) {
            pointerLeave()
            focus.enter(surface)
            val serial = server.nextSerial()
            forPointers(surface) { p ->
                p.event(0) { uint(serial); obj(surface.id); fixed(x); fixed(y) }
                p.frame()
            }
        }
        forPointers(surface) { p ->
            p.event(2) { uint(time()); fixed(x); fixed(y) }
            p.frame()
        }
        surface.client.flush()
    }

    fun pointerLeave() {
        val old = focus.leave() ?: return
        val serial = server.nextSerial()
        forPointers(old) { p ->
            p.event(1) { uint(serial); obj(old.id) }
            p.frame()
        }
        old.client.flush()
    }

    fun pointerButton(button: Int, pressed: Boolean) {
        val surface = pointerFocus ?: return
        val serial = server.nextSerial()
        forPointers(surface) { p ->
            p.event(3) { uint(serial); uint(time()); uint(button); uint(if (pressed) 1 else 0) }
            p.frame()
        }
        surface.client.flush()
    }

    /** Scroll by [dy]/[dx] in surface units (positive = down / right). */
    fun pointerAxis(dx: Double, dy: Double) {
        val surface = pointerFocus ?: return
        forPointers(surface) { p ->
            if (p.version >= 5) p.event(6) { uint(0) } // axis_source: wheel
            if (dy != 0.0) p.event(4) { uint(time()); uint(0); fixed(dy) }
            if (dx != 0.0) p.event(4) { uint(time()); uint(1); fixed(dx) }
            p.frame()
        }
        surface.client.flush()
    }

    // ---- pointer lock: a game's mouse look (see PointerConstraints) ----

    /** The constraint (a lock or a confinement) on each surface that has one. */
    val constraints = HashMap<WlSurface, Resource>()
    val relativePointers = ArrayList<RelativePointer>()

    /** The lock holding the mouse now: no absolute motion meanwhile. */
    private var activeLock: LockedPointer? = null
        set(value) {
            field = value
            focus.held = value != null
        }

    fun lockRequested(lock: LockedPointer) {
        constraints[lock.surface] = lock
        lock.surface.toplevelView()?.pointerLocked(lock)
    }

    /** A lock made before [view] showed its window. */
    fun lockFor(view: ToplevelView): LockedPointer? =
        constraints.values.firstOrNull { it is LockedPointer && it.surface.toplevelView() === view } as LockedPointer?

    fun constraintGone(constraint: Resource, surface: WlSurface) {
        if (constraints[surface] === constraint) constraints.remove(surface)
        if (constraint is LockedPointer) lockGone(constraint)
    }

    private fun lockGone(lock: LockedPointer) {
        if (activeLock === lock) activeLock = null
        lock.surface.toplevelView()?.pointerLockGone(lock)
    }

    /** HandTop holds the mouse for [lock]'s window: the pointer is on its surface and only moves. */
    fun activateLock(lock: LockedPointer) {
        if (lock.spent || constraints[lock.surface] !== lock) return
        if (pointerFocus !== lock.surface) {
            activeLock = null
            pointerMotion(lock.surface, lock.surface.width / 2.0, lock.surface.height / 2.0)
        }
        activeLock = lock
        lock.activate()
    }

    fun deactivateLock(lock: LockedPointer) {
        if (activeLock === lock) activeLock = null
        lock.deactivate()
    }

    /** The mouse moved by [dx], [dy] (surface units) while locked. */
    fun relativeMotion(dx: Double, dy: Double) {
        val surface = pointerFocus ?: return
        val utime = System.nanoTime() / 1000
        relativePointers.filter { it.client === surface.client }.forEach { it.motion(utime, dx, dy) }
        forPointers(surface) { it.frame() }
        surface.client.flush()
    }

    private inline fun forPointers(surface: WlSurface, action: (WlPointer) -> Unit) {
        pointers.filter { it.client === surface.client }.forEach(action)
    }

    // ---- keyboard ----

    fun setKeyboardFocus(surface: WlSurface?) {
        if (keyboardFocus === surface) return
        val previous = keyboardFocus
        keyboardFocus?.let { old ->
            val serial = server.nextSerial()
            keyboards.filter { it.client === old.client }.forEach { k -> k.event(2) { uint(serial); obj(old.id) } }
            old.client.flush()
        }
        keyboardFocus = surface
        if (surface != null) {
            // The selection is announced before the keyboard enters (wl_data_device spec).
            server.clipboard.sendSelection(surface.client)
            val serial = server.nextSerial()
            keyboards.filter { it.client === surface.client }.forEach { k ->
                k.event(1) { uint(serial); obj(surface.id); array(ByteArray(0)) }
                k.event(4) { uint(serial); uint(modifiers); uint(0); uint(0); uint(0) }
            }
            surface.client.flush()
        }
        server.textInputs.focusChanged(previous, surface)
    }

    /** Sends an Android key event to the focused surface; false if it has no Linux key code. */
    fun key(event: KeyEvent): Boolean {
        val surface = keyboardFocus ?: return false
        // A character outside the US layout (e.g. a Russian layout on a hardware keyboard)
        // can't be a key here: send it as text when the program takes text input.
        val char = event.unicodeChar
        if (char > 0x7F && !Character.isISOControl(char)) {
            val input = server.textInputs.active()
            if (input != null) {
                if (event.action == KeyEvent.ACTION_DOWN) input.commitString(String(Character.toChars(char)))
                return true
            }
        }
        val code = Keycodes.evdev(event)
        if (code == 0) return false
        val pressed = event.action == KeyEvent.ACTION_DOWN
        if (pressed && event.repeatCount > 0) return true // the client repeats keys itself
        val serial = server.nextSerial()
        val clientKeyboards = keyboards.filter { it.client === surface.client }
        // Clients keep modifier state only from wl_keyboard.modifiers, so it must be current
        // before the key arrives. A modifier key's own event may not carry its meta bit yet
        // (injected keys, some keyboards): account for it here.
        var newModifiers = Keycodes.modifierMask(event.metaState)
        val own = Keycodes.modifierOf(event.keyCode)
        if (own != 0) newModifiers = if (pressed) newModifiers or own else newModifiers and own.inv()
        if (newModifiers != modifiers) {
            modifiers = newModifiers
            clientKeyboards.forEach { k -> k.event(4) { uint(serial); uint(modifiers); uint(0); uint(0); uint(0) } }
        }
        clientKeyboards.forEach { k ->
            k.event(3) { uint(serial); uint(time()); uint(code); uint(if (pressed) 1 else 0) }
        }
        surface.client.flush()
        return true
    }

    fun surfaceGone(surface: WlSurface) {
        (constraints.remove(surface) as? LockedPointer)?.let { lockGone(it) }
        focus.gone(surface)
        if (keyboardFocus === surface) {
            keyboardFocus = null
            server.textInputs.changed()
        }
    }
}

class WlSeat(client: Client, id: Int, version: Int) : Resource(client, id, version) {
    override val iface = "wl_seat"

    init {
        event(0) { uint(CAP_POINTER or CAP_KEYBOARD) }
        if (version >= 2) event(1) { string("seat0") }
    }

    override fun dispatch(opcode: Int, r: MessageReader) {
        val seat = client.server.seat
        when (opcode) {
            0 -> seat.pointers += client.register(WlPointer(client, r.newId(), version))
            1 -> {
                val keyboard = client.register(WlKeyboard(client, r.newId(), version))
                seat.keyboards += keyboard
                keyboard.sendKeymap()
            }
            2 -> client.register(Stub(client, r.newId(), version, "wl_touch", destroyOpcode = 0))
            3 -> destroy()
            else -> super.dispatch(opcode, r)
        }
    }

    private companion object {
        const val CAP_POINTER = 1
        const val CAP_KEYBOARD = 2
    }
}

class WlPointer(client: Client, id: Int, version: Int) : Resource(client, id, version) {
    override val iface = "wl_pointer"

    override fun dispatch(opcode: Int, r: MessageReader) {
        when (opcode) {
            0 -> { // set_cursor(serial, surface, hotspot x, y): shown as an Android pointer icon
                r.uint()
                val surface = client.optional<WlSurface>(r.obj())
                val x = r.int()
                val y = r.int()
                surface?.role = SurfaceRole.Cursor
                client.server.seat.setCursor(client, surface, x, y)
            }
            1 -> destroy()
            else -> super.dispatch(opcode, r)
        }
    }

    fun frame() {
        if (version >= 5) event(5)
    }

    override fun destroyed() {
        client.server.seat.pointers.remove(this)
    }
}

class WlKeyboard(client: Client, id: Int, version: Int) : Resource(client, id, version) {
    override val iface = "wl_keyboard"

    fun sendKeymap() {
        val keymap = client.server.keymap
        val fd = Native.memfdWithData(keymap)
        if (fd >= 0) event(0) { uint(1); fd(fd); uint(keymap.size) } // format xkb_v1
        if (version >= 4) event(5) { int(30); int(500) } // repeat_info: 30/s after 500 ms
    }

    override fun dispatch(opcode: Int, r: MessageReader) {
        if (opcode == 0) destroy() else super.dispatch(opcode, r)
    }

    override fun destroyed() {
        client.server.seat.keyboards.remove(this)
    }
}
