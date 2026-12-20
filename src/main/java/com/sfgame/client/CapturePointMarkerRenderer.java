package com.sfgame.client;

import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

/** Renders capture point labels through the vanilla text-display renderer. */
public final class CapturePointMarkerRenderer extends DisplayRenderer.TextDisplayRenderer {
    public CapturePointMarkerRenderer(EntityRendererProvider.Context context) {
        super(context);
    }
}
