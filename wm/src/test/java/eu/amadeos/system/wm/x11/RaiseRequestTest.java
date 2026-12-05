package eu.amadeos.system.wm.x11;

import eu.amadeos.system.base.x11.LibX11;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RaiseRequestTest {
    private static final int ABOVE = 0;
    private static final int BELOW = 1;

    @Test
    void toFrontAsksToComeToTheTop() {
        assertTrue(X11WindowManagerService.isRaiseRequest(LibX11.CWStackMode, ABOVE));
    }

    @Test
    void movingResizingLoweringOrStackingNextToAWindowIsNoRaise() {
        assertFalse(X11WindowManagerService.isRaiseRequest(LibX11.CWX | LibX11.CWY, ABOVE));
        assertFalse(X11WindowManagerService.isRaiseRequest(LibX11.CWStackMode, BELOW));
        assertFalse(X11WindowManagerService.isRaiseRequest(LibX11.CWStackMode | LibX11.CWSibling, ABOVE));
    }
}
