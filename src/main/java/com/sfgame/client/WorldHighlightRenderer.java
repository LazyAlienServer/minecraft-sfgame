package com.sfgame.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.entity.Display;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.List;

/** Draws world-space wireframe highlights for respawn beacons and capture point labels. */
final class WorldHighlightRenderer {
    private static final float LINE_WIDTH = 2.5F;
    private static final double MARKER_HALF_WIDTH = 0.55D;
    private static final double MARKER_MIN_Y = -0.05D;
    private static final double MARKER_MAX_Y = 1.05D;

    record Box(AABB bounds, int argb) { }

    private WorldHighlightRenderer() {
    }

    static AABB markerBox(double x, double y, double z) {
        return new AABB(x - MARKER_HALF_WIDTH, y + MARKER_MIN_Y, z - MARKER_HALF_WIDTH,
                x + MARKER_HALF_WIDTH, y + MARKER_MAX_Y, z + MARKER_HALF_WIDTH);
    }

    static int markerColor(Display.TextDisplay.TextRenderState state) {
        if (state == null) return 0;
        TextColor textColor = state.text().getStyle().getColor();
        int rgb = textColor == null ? 0xAAAAAA : textColor.getValue() & 0xFFFFFF;
        return 0xFF000000 | rgb;
    }

    static void render(PoseStack poseStack, Vec3 camera, List<Box> depthTested, List<Box> throughBlocks) {
        if (depthTested.isEmpty() && throughBlocks.isEmpty()) return;
        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);
        Matrix4f pose = poseStack.last().pose();
        Matrix3f normal = poseStack.last().normal();
        float previousFogStart = RenderSystem.getShaderFogStart();
        float previousFogEnd = RenderSystem.getShaderFogEnd();
        try {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            // rendertype_lines expands LINES into screen-space quads using the Normal attribute.
            RenderSystem.setShader(GameRenderer::getRendertypeLinesShader);
            RenderSystem.lineWidth(LINE_WIDTH);
            RenderSystem.setShaderFogStart(1.0E9F);
            RenderSystem.setShaderFogEnd(2.0E9F);
            drawPass(pose, normal, depthTested, true);
            drawPass(pose, normal, throughBlocks, false);
        } finally {
            RenderSystem.setShaderFogStart(previousFogStart);
            RenderSystem.setShaderFogEnd(previousFogEnd);
            RenderSystem.lineWidth(1.0F);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            poseStack.popPose();
        }
    }

    private static void drawPass(Matrix4f pose, Matrix3f normal, List<Box> boxes, boolean depthTest) {
        if (boxes.isEmpty()) return;
        if (depthTest) RenderSystem.enableDepthTest();
        else RenderSystem.disableDepthTest();
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        buffer.begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
        for (Box box : boxes) {
            AABB bounds = box.bounds();
            edges(buffer, pose, normal, bounds.minX, bounds.minY, bounds.minZ,
                    bounds.maxX, bounds.maxY, bounds.maxZ, box.argb());
        }
        BufferUploader.drawWithShader(buffer.end());
    }

    private static void edges(BufferBuilder buffer, Matrix4f pose, Matrix3f normal,
                              double minX, double minY, double minZ,
                              double maxX, double maxY, double maxZ, int argb) {
        // Bottom ring.
        line(buffer, pose, normal, argb, minX, minY, minZ, maxX, minY, minZ, 1.0F, 0.0F, 0.0F);
        line(buffer, pose, normal, argb, maxX, minY, minZ, maxX, minY, maxZ, 0.0F, 0.0F, 1.0F);
        line(buffer, pose, normal, argb, maxX, minY, maxZ, minX, minY, maxZ, 1.0F, 0.0F, 0.0F);
        line(buffer, pose, normal, argb, minX, minY, maxZ, minX, minY, minZ, 0.0F, 0.0F, 1.0F);
        // Top ring.
        line(buffer, pose, normal, argb, minX, maxY, minZ, maxX, maxY, minZ, 1.0F, 0.0F, 0.0F);
        line(buffer, pose, normal, argb, maxX, maxY, minZ, maxX, maxY, maxZ, 0.0F, 0.0F, 1.0F);
        line(buffer, pose, normal, argb, maxX, maxY, maxZ, minX, maxY, maxZ, 1.0F, 0.0F, 0.0F);
        line(buffer, pose, normal, argb, minX, maxY, maxZ, minX, maxY, minZ, 0.0F, 0.0F, 1.0F);
        // Verticals.
        line(buffer, pose, normal, argb, minX, minY, minZ, minX, maxY, minZ, 0.0F, 1.0F, 0.0F);
        line(buffer, pose, normal, argb, maxX, minY, minZ, maxX, maxY, minZ, 0.0F, 1.0F, 0.0F);
        line(buffer, pose, normal, argb, maxX, minY, maxZ, maxX, maxY, maxZ, 0.0F, 1.0F, 0.0F);
        line(buffer, pose, normal, argb, minX, minY, maxZ, minX, maxY, maxZ, 0.0F, 1.0F, 0.0F);
    }

    private static void line(BufferBuilder buffer, Matrix4f pose, Matrix3f normal, int argb,
                             double x1, double y1, double z1, double x2, double y2, double z2,
                             float nx, float ny, float nz) {
        int alpha = argb >>> 24 & 0xFF;
        int red = argb >>> 16 & 0xFF;
        int green = argb >>> 8 & 0xFF;
        int blue = argb & 0xFF;
        vertex(buffer, pose, normal, x1, y1, z1, red, green, blue, alpha, nx, ny, nz);
        vertex(buffer, pose, normal, x2, y2, z2, red, green, blue, alpha, nx, ny, nz);
    }

    private static void vertex(BufferBuilder buffer, Matrix4f pose, Matrix3f normal,
                               double x, double y, double z, int red, int green, int blue, int alpha,
                               float nx, float ny, float nz) {
        buffer.vertex(pose, (float) x, (float) y, (float) z)
                .color(red, green, blue, alpha)
                .normal(normal, nx, ny, nz)
                .endVertex();
    }
}
