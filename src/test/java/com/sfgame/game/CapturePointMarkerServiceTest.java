package com.sfgame.game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CapturePointMarkerServiceTest {
    @Test
    void ownedMarkerUsesTeamColorAndStaysSteady() {
        CapturePointState state = new CapturePointState();
        state.reset(TeamSide.BLUE);

        CapturePointMarkerService.MarkerVisual dark = CapturePointMarkerService.MarkerVisual.from(state, false);
        CapturePointMarkerService.MarkerVisual bright = CapturePointMarkerService.MarkerVisual.from(state, true);
        assertEquals(TeamSide.BLUE, dark.side());
        assertFalse(dark.contested());
        assertTrue(dark.lit());
        assertEquals(dark, bright);
        assertEquals(0xFF, dark.textOpacity());
        assertTrue((dark.backgroundColor() >> 24 & 0xFF) == 0xD0);
        int red = dark.backgroundColor() >>> 16 & 0xFF;
        int blue = dark.backgroundColor() & 0xFF;
        assertTrue(blue > red);
    }

    @Test
    void neutralCaptureBlinksInCapturingTeamColor() {
        CapturePointState state = new CapturePointState();
        state.advance(TeamSide.RED, 0.4, false);

        CapturePointMarkerService.MarkerVisual on = CapturePointMarkerService.MarkerVisual.from(state, true);
        CapturePointMarkerService.MarkerVisual off = CapturePointMarkerService.MarkerVisual.from(state, false);
        assertEquals(TeamSide.RED, on.side());
        assertTrue(on.contested());
        assertTrue(on.lit());
        assertFalse(off.lit());
        assertEquals(0xFF, on.textOpacity());
        assertEquals(0x30, off.textOpacity());
        assertTrue((on.backgroundColor() >> 24 & 0xFF) > (off.backgroundColor() >> 24 & 0xFF));
    }

    @Test
    void contestedOrBeingNeutralizedMarkerBlinks() {
        CapturePointState contested = new CapturePointState();
        contested.reset(TeamSide.GREEN);
        contested.contested(true);
        assertTrue(CapturePointMarkerService.MarkerVisual.from(contested, true).contested());
        assertFalse(CapturePointMarkerService.MarkerVisual.from(contested, false).lit());

        CapturePointState attacked = new CapturePointState();
        attacked.reset(TeamSide.GREEN);
        attacked.advance(TeamSide.YELLOW, 0.25, false);
        CapturePointMarkerService.MarkerVisual visual = CapturePointMarkerService.MarkerVisual.from(attacked, false);
        assertEquals(TeamSide.GREEN, visual.side());
        assertTrue(visual.contested());
        assertFalse(visual.lit());
    }

    @Test
    void idleNeutralMarkerDoesNotBlink() {
        CapturePointState state = new CapturePointState();
        CapturePointMarkerService.MarkerVisual visual = CapturePointMarkerService.MarkerVisual.from(state, false);
        assertEquals(TeamSide.NONE, visual.side());
        assertFalse(visual.contested());
        assertTrue(visual.lit());
    }
}
