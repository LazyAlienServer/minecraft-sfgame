package com.sfgame.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.sfgame.network.MatchSnapshot;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Draws the translucent dev-mode boxes for configured spawns and capture regions.
 *
 * <p>Geometry is always visible through terrain (dev tool): depth testing and
 * back-face culling are disabled for this pass, so nested regions cannot cull
 * each other and no face can z-fight with a block or another overlay plane.
 * Every box also gets an edge outline.</p>
 */
final class DevRegionRenderer {
    private static final float OUTLINE_WIDTH = 2.0F;
    private static final int OUTLINE_ALPHA = 0xE0;

    private DevRegionRenderer() {
    }

    static void render(PoseStack poseStack, Vec3 camera, List<MatchSnapshot.DevRegion> regions) {
        if (regions.isEmpty()) return;
        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);
        Matrix4f pose = poseStack.last().pose();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();

        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (MatchSnapshot.DevRegion region : regions) faces(buffer, pose, region);
        BufferUploader.drawWithShader(buffer.end());

        RenderSystem.lineWidth(OUTLINE_WIDTH);
        buffer.begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR);
        for (MatchSnapshot.DevRegion region : regions) edges(buffer, pose, region);
        BufferUploader.drawWithShader(buffer.end());
        RenderSystem.lineWidth(1.0F);

        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        poseStack.popPose();
    }

    private static void faces(BufferBuilder buffer, Matrix4f pose, MatchSnapshot.DevRegion region) {
        int alpha = region.color() >>> 24 & 0xFF;
        int red = region.color() >>> 16 & 0xFF;
        int green = region.color() >>> 8 & 0xFF;
        int blue = region.color() & 0xFF;
        double minX = region.minX();
        double minY = region.minY();
        double minZ = region.minZ();
        double maxX = region.maxX();
        double maxY = region.maxY();
        double maxZ = region.maxZ();
        // Winding is irrelevant: culling is disabled for the overlay pass.
        quad(buffer, pose, red, green, blue, alpha,
                minX, minY, minZ, maxX, minY, minZ, maxX, minY, maxZ, minX, minY, maxZ);
        quad(buffer, pose, red, green, blue, alpha,
                minX, maxY, minZ, minX, maxY, maxZ, maxX, maxY, maxZ, maxX, maxY, minZ);
        quad(buffer, pose, red, green, blue, alpha,
                minX, minY, minZ, minX, maxY, minZ, maxX, maxY, minZ, maxX, minY, minZ);
        quad(buffer, pose, red, green, blue, alpha,
                minX, minY, maxZ, maxX, minY, maxZ, maxX, maxY, maxZ, minX, maxY, maxZ);
        quad(buffer, pose, red, green, blue, alpha,
                minX, minY, minZ, minX, minY, maxZ, minX, maxY, maxZ, minX, maxY, minZ);
        quad(buffer, pose, red, green, blue, alpha,
                maxX, minY, minZ, maxX, maxY, minZ, maxX, maxY, maxZ, maxX, minY, maxZ);
    }

    private static void edges(BufferBuilder buffer, Matrix4f pose, MatchSnapshot.DevRegion region) {
        int alpha = Math.max(region.color() >>> 24 & 0xFF, OUTLINE_ALPHA);
        int red = region.color() >>> 16 & 0xFF;
        int green = region.color() >>> 8 & 0xFF;
        int blue = region.color() & 0xFF;
        double minX = region.minX();
        double minY = region.minY();
        double minZ = region.minZ();
        double maxX = region.maxX();
        double maxY = region.maxY();
        double maxZ = region.maxZ();
        // Bottom ring.
        line(buffer, pose, red, green, blue, alpha, minX, minY, minZ, maxX, minY, minZ);
        line(buffer, pose, red, green, blue, alpha, maxX, minY, minZ, maxX, minY, maxZ);
        line(buffer, pose, red, green, blue, alpha, maxX, minY, maxZ, minX, minY, maxZ);
        line(buffer, pose, red, green, blue, alpha, minX, minY, maxZ, minX, minY, minZ);
        // Top ring.
        line(buffer, pose, red, green, blue, alpha, minX, maxY, minZ, maxX, maxY, minZ);
        line(buffer, pose, red, green, blue, alpha, maxX, maxY, minZ, maxX, maxY, maxZ);
        line(buffer, pose, red, green, blue, alpha, maxX, maxY, maxZ, minX, maxY, maxZ);
        line(buffer, pose, red, green, blue, alpha, minX, maxY, maxZ, minX, maxY, minZ);
        // Verticals.
        line(buffer, pose, red, green, blue, alpha, minX, minY, minZ, minX, maxY, minZ);
        line(buffer, pose, red, green, blue, alpha, maxX, minY, minZ, maxX, maxY, minZ);
        line(buffer, pose, red, green, blue, alpha, maxX, minY, maxZ, maxX, maxY, maxZ);
        line(buffer, pose, red, green, blue, alpha, minX, minY, maxZ, minX, maxY, maxZ);
    }

    private static void quad(BufferBuilder buffer, Matrix4f pose, int red, int green, int blue, int alpha,
                             double x1, double y1, double z1, double x2, double y2, double z2,
                             double x3, double y3, double z3, double x4, double y4, double z4) {
        vertex(buffer, pose, x1, y1, z1, red, green, blue, alpha);
        vertex(buffer, pose, x2, y2, z2, red, green, blue, alpha);
        vertex(buffer, pose, x3, y3, z3, red, green, blue, alpha);
        vertex(buffer, pose, x4, y4, z4, red, green, blue, alpha);
    }

    private static void line(BufferBuilder buffer, Matrix4f pose, int red, int green, int blue, int alpha,
                             double x1, double y1, double z1, double x2, double y2, double z2) {
        vertex(buffer, pose, x1, y1, z1, red, green, blue, alpha);
        vertex(buffer, pose, x2, y2, z2, red, green, blue, alpha);
    }

    private static void vertex(BufferBuilder buffer, Matrix4f pose,
                               double x, double y, double z, int red, int green, int blue, int alpha) {
        buffer.vertex(pose, (float) x, (float) y, (float) z)
                .color(red, green, blue, alpha)
                .endVertex();
    }
}
