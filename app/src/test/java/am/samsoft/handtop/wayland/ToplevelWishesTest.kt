package am.samsoft.handtop.wayland

import am.samsoft.handtop.wayland.FullscreenRequest.Outcome
import am.samsoft.handtop.wayland.ToplevelWishes.Show
import org.junit.Assert.assertEquals
import org.junit.Test

class ToplevelWishesTest {

    private val w = ToplevelWishes()

    @Test
    fun nothingAskedShowsNormal() {
        assertEquals(Show(fullscreen = false, maximized = false), w.showAs(restoring = false))
    }

    @Test
    fun maximizeAskedBeforeTheWindowShowsIsShownMaximized() {
        w.maximize(true)
        assertEquals(Show(fullscreen = false, maximized = true), w.showAs(restoring = false))
    }

    @Test
    fun framedWindowAsBigAsTheScreenIsShownMaximized() {
        w.fullscreenDecided(Outcome.MAXIMIZE)
        assertEquals(Show(fullscreen = false, maximized = true), w.showAs(restoring = false))
    }

    @Test
    fun gameIsShownFullScreen() {
        w.fullscreenDecided(Outcome.FULLSCREEN)
        assertEquals(Show(fullscreen = true, maximized = false), w.showAs(restoring = false))
    }

    @Test
    fun unsetFullscreenUndoesOnlyTheMaximizeItMade() {
        w.fullscreenDecided(Outcome.MAXIMIZE)
        w.unsetFullscreen()
        assertEquals(Show(fullscreen = false, maximized = false), w.showAs(restoring = false))
        w.maximize(true)
        w.fullscreenDecided(Outcome.MAXIMIZE)
        w.unsetFullscreen()
        assertEquals(Show(fullscreen = false, maximized = true), w.showAs(restoring = false))
    }

    @Test
    fun unsetMaximizedUndoesBoth() {
        w.maximize(true)
        w.fullscreenDecided(Outcome.MAXIMIZE)
        w.maximize(false)
        assertEquals(Show(fullscreen = false, maximized = false), w.showAs(restoring = false))
    }

    @Test
    fun recreatedDesktopShowsTheWindowAsTheUserLeftIt() {
        // Word asks to be maximized at every start; the user then restored it with HandTop's button.
        w.maximize(true)
        w.sent(maximized = true, fullscreen = false)
        w.sent(maximized = false, fullscreen = false)
        assertEquals(Show(fullscreen = false, maximized = false), w.showAs(restoring = true))
    }

    @Test
    fun recreatedDesktopKeepsAWindowTheUserMaximized() {
        w.sent(maximized = true, fullscreen = false)
        assertEquals(Show(fullscreen = false, maximized = true), w.showAs(restoring = true))
    }

    @Test
    fun recreatedDesktopKeepsAGameFullScreen() {
        w.fullscreenDecided(Outcome.FULLSCREEN)
        w.sent(maximized = false, fullscreen = true)
        assertEquals(Show(fullscreen = true, maximized = false), w.showAs(restoring = true))
    }

    @Test
    fun windowNeverShownKeepsWhatItAskedFor() {
        // Mapped while the desktop was away: HandTop never told it a state.
        w.maximize(true)
        assertEquals(Show(fullscreen = false, maximized = true), w.showAs(restoring = true))
    }
}
