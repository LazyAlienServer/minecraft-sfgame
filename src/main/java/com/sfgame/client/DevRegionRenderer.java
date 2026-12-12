package com.sfgame.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sfgame.network.MatchSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;

/** Draws the translucent dev-mode boxes for configured spawns and capture regions. */
final class DevRegionRenderer {
    private DevRegionRenderer() {
    }

    static void render(PoseStack poseStack, Vec3 camera, List<MatchSnapshot.DevRegion> regions) {
        if (regions.isEmpty()) return;
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(RenderType.debugQuads());
        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);
        Matrix4f pose = poseStack.last().pose();
        for (MatchSnapshot.DevRegion region : regions) box(consumer, pose, region);
        poseStack.popPose();
        buffers.endLastBatch();
    }

    private static void box(VertexConsumer consumer, Matrix4f pose, MatchSnapshot.DevRegion region) {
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
        // debugQuads is unculled, so face winding does not matter.
        quad(consumer, pose, red, green, blue, alpha,
                minX, minY, minZ, maxX, minY, minZ, maxX, minY, maxZ, minX, minY, maxZ);
        quad(consumer, pose, red, green, blue, alpha,
                minX, maxY, minZ, minX, maxY, maxZ, maxX, maxY, maxZ, maxX, maxY, minZ);
        quad(consumer, pose, red, green, blue, alpha,
                minX, minY, minZ, minX, maxY, minZ, maxX, maxY, minZ, maxX, minY, minZ);
        quad(consumer, pose, red, green, blue, alpha,
                minX, minY, maxZ, maxX, minY, maxZ, maxX, maxY, maxZ, minX, maxY, maxZ);
        quad(consumer, pose, red, green, blue, alpha,
                minX, minY, minZ, minX, minY, maxZ, minX, maxY, maxZ, minX, maxY, minZ);
        quad(consumer, pose, red, green, blue, alpha,
                maxX, minY, minZ, maxX, maxY, minZ, maxX, maxY, maxZ, maxX, minY, maxZ);
    }

    private static void quad(VertexConsumer consumer, Matrix4f pose, int red, int green, int blue, int alpha,
                             double x1, double y1, double z1, double x2, double y2, double z2,
                             double x3, double y3, double z3, double x4, double y4, double z4) {
        vertex(consumer, pose, x1, y1, z1, red, green, blue, alpha);
        vertex(consumer, pose, x2, y2, z2, red, green, blue, alpha);
        vertex(consumer, pose, x3, y3, z3, red, green, blue, alpha);
        vertex(consumer, pose, x4, y4, z4, red, green, blue, alpha);
    }

    private static void vertex(VertexConsumer consumer, Matrix4f pose,
                               double x, double y, double z, int red, int green, int blue, int alpha) {
        consumer.vertex(pose, (float) x, (float) y, (float) z)
                .color(red, green, blue, alpha)
                .endVertex();
    }
}
