package com.sfgame.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.sfgame.game.TeamSide;
import com.sfgame.network.MatchSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Draws wireframe-only dev boxes, the admin block-selection outline and the
 * hover label attached to the outline currently aimed at.
 */
final class DevRegionRenderer {
    private static final float OUTLINE_WIDTH = 2.0F;
    private static final int OUTLINE_ALPHA = 0xE0;
    static final int SELECTION_COLOR = 0xE000E5FF;
    private static final double STRIPE_LENGTH = 0.75D;
    private static final int MAX_STRIPE_SEGMENTS = 128;
    private static final int[][] VERTICAL_EDGE_INDICES = {
            {0, 2}, {1, 3}, {4, 6}, {5, 7}
    };
    private static final double EDGE_EPSILON = 1.0E-6D;
    private static float savedFogStart;
    private static float savedFogEnd;
    private static List<LabelTarget> labelTargets = List.of();

    private DevRegionRenderer() {
    }

    static void clearLabelTarget() {
        labelTargets = List.of();
    }

    static void render(PoseStack poseStack, Vec3 camera, List<MatchSnapshot.DevRegion> regions,
                       Matrix4f projection, @Nullable Vec3 lookVector, String dimension,
                       int guiWidth, int guiHeight) {
        if (regions.isEmpty()) {
            labelTargets = List.of();
            return;
        }
        poseStack.pushPose();
        poseStack.translate(-camera.x, -camera.y, -camera.z);
        Matrix4f pose = poseStack.last().pose();
        Matrix4f viewProjection = new Matrix4f(projection).mul(pose);

        beginOutlinePass();
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        buffer.begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
        int[][] palettes = overlapPalettes(regions);
        for (int index = 0; index < regions.size(); index++) {
            MatchSnapshot.DevRegion region = regions.get(index);
            int[] palette = palettes[index];
            if (palette == null) {
                edges(buffer, pose, poseStack.last().normal(), region.minX(), region.minY(), region.minZ(),
                        region.maxX(), region.maxY(), region.maxZ(), region.color());
            } else {
                edges(buffer, pose, poseStack.last().normal(), region.minX(), region.minY(), region.minZ(),
                        region.maxX(), region.maxY(), region.maxZ(), palette);
            }
        }
        BufferUploader.drawWithShader(buffer.end());
        endOutlinePass();

        labelTargets = computeLabelTargets(regions, viewProjection, camera, lookVector, dimension,
                guiWidth, guiHeight);
        poseStack.popPose();
    }

    static List<LabelTarget> computeLabelTargets(List<MatchSnapshot.DevRegion> regions, Matrix4f viewProjection,
                                                 Vec3 camera, @Nullable Vec3 lookVector, String dimension,
                                                 int guiWidth, int guiHeight) {
        if (lookVector != null && lookVector.lengthSqr() > 1e-8D) lookVector = lookVector.normalize();
        double centerX = guiWidth * 0.5D;
        double centerY = guiHeight * 0.5D;
        List<LabelTarget> targets = new ArrayList<>();
        for (MatchSnapshot.DevRegion region : regions) {
            if (!region.dimension().isEmpty() && !region.dimension().equals(dimension)) continue;
            Double rayDistance = lookVector == null ? null : rayBoxDistance(camera, lookVector, region);
            if (rayDistance == null) continue;
            EdgeHit vertical = closestVerticalEdge(region, viewProjection, camera, centerX, centerY,
                    guiWidth, guiHeight);
            if (vertical == null) continue;
            targets.add(new LabelTarget(region, vertical.point.x(), vertical.point.y(),
                    vertical.pixelDistance, rayDistance));
        }
        targets.sort(java.util.Comparator
                .comparingDouble(LabelTarget::rayDistance)
                .thenComparingDouble(LabelTarget::edgePixelDistance)
                .thenComparing(target -> target.region().key()));
        return targets;
    }

    @Nullable
    private static EdgeHit closestVerticalEdge(MatchSnapshot.DevRegion region, Matrix4f viewProjection, Vec3 camera,
                                               double centerX, double centerY, int guiWidth, int guiHeight) {
        Vec3[] corners = corners(region);
        EdgeHit best = null;
        for (int[] edge : VERTICAL_EDGE_INDICES) {
            Vec3 first = corners[edge[0]];
            Vec3 second = corners[edge[1]];
            ScreenPoint a = project(viewProjection, first, guiWidth, guiHeight);
            ScreenPoint b = project(viewProjection, second, guiWidth, guiHeight);
            if (a == null || b == null) continue;
            double dx = b.x() - a.x();
            double dy = b.y() - a.y();
            double lengthSq = dx * dx + dy * dy;
            double t = lengthSq <= 1e-9D ? 0.0D
                    : ((centerX - a.x()) * dx + (centerY - a.y()) * dy) / lengthSq;
            t = Math.max(0.0D, Math.min(1.0D, t));
            double px = a.x() + t * dx;
            double py = a.y() + t * dy;
            double pixelDistance = Math.hypot(px - centerX, py - centerY);
            Vec3 worldPoint = first.add(second.subtract(first).scale(t));
            double worldDistance = worldPoint.distanceTo(camera);
            if (best == null || pixelDistance < best.pixelDistance
                    || (pixelDistance == best.pixelDistance && worldDistance < best.worldDistance)) {
                best = new EdgeHit(new ScreenPoint(px, py), pixelDistance, worldDistance);
            }
        }
        return best;
    }

    private static Vec3[] corners(MatchSnapshot.DevRegion region) {
        return new Vec3[]{
                new Vec3(region.minX(), region.minY(), region.minZ()),
                new Vec3(region.minX(), region.minY(), region.maxZ()),
                new Vec3(region.minX(), region.maxY(), region.minZ()),
                new Vec3(region.minX(), region.maxY(), region.maxZ()),
                new Vec3(region.maxX(), region.minY(), region.minZ()),
                new Vec3(region.maxX(), region.minY(), region.maxZ()),
                new Vec3(region.maxX(), region.maxY(), region.minZ()),
                new Vec3(region.maxX(), region.maxY(), region.maxZ())
        };
    }

    @Nullable
    private static Double rayBoxDistance(Vec3 origin, Vec3 direction, MatchSnapshot.DevRegion region) {
        double tMin = 0.0D;
        double tMax = Double.POSITIVE_INFINITY;
        double[] mins = {region.minX(), region.minY(), region.minZ()};
        double[] maxs = {region.maxX(), region.maxY(), region.maxZ()};
        double[] originValues = {origin.x(), origin.y(), origin.z()};
        double[] directions = {direction.x(), direction.y(), direction.z()};
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(directions[axis]) < 1e-9D) {
                if (originValues[axis] < mins[axis] || originValues[axis] > maxs[axis]) return null;
                continue;
            }
            double inverse = 1.0D / directions[axis];
            double first = (mins[axis] - originValues[axis]) * inverse;
            double second = (maxs[axis] - originValues[axis]) * inverse;
            if (first > second) {
                double swap = first;
                first = second;
                second = swap;
            }
            tMin = Math.max(tMin, first);
            tMax = Math.min(tMax, second);
            if (tMin > tMax) return null;
        }
        if (tMax < 0.0D) return null;
        return tMin;
    }

    @Nullable
    private static ScreenPoint project(Matrix4f viewProjection, Vec3 point, int guiWidth, int guiHeight) {
        Vector4f projected = new Vector4f((float) point.x(), (float) point.y(), (float) point.z(), 1.0F);
        viewProjection.transform(projected);
        if (projected.w <= 0.0001F || !Float.isFinite(projected.x()) || !Float.isFinite(projected.y())) return null;
        double ndcX = projected.x() / projected.w;
        double ndcY = projected.y() / projected.w;
        if (ndcX < -4.0D || ndcX > 4.0D || ndcY < -4.0D || ndcY > 4.0D) return null;
        return new ScreenPoint((ndcX + 1.0D) * 0.5D * guiWidth,
                (1.0D - (ndcY + 1.0D) * 0.5D) * guiHeight);
    }

    static void renderLabel(GuiGraphics graphics, boolean detailed) {
        List<LabelTarget> targets = labelTargets;
        if (targets.isEmpty()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.font == null) return;
        Font font = minecraft.font;
        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();
        int lineHeight = 10;
        List<PlacedLabel> placed = new ArrayList<>();
        for (LabelTarget target : targets) {
            List<String> lines = labelLines(target.region, detailed);
            int width = 0;
            for (String line : lines) width = Math.max(width, font.width(line));
            int boxWidth = width + 8;
            int boxHeight = lines.size() * lineHeight + 4;
            int maxX = Math.max(4, screenWidth - boxWidth - 4);
            int maxY = Math.max(4, screenHeight - boxHeight - 4);
            int desiredX = Math.max(4, Math.min(maxX, (int) Math.round(target.anchorX + 10.0D)));
            int desiredY = Math.max(4, Math.min(maxY, (int) Math.round(target.anchorY - boxHeight - 8.0D)));
            int x = desiredX;
            int y = desiredY;
            int stepY = boxHeight + 6;
            boolean found = false;
            for (int attempt = 0; attempt < 32; attempt++) {
                int offsetSteps = (attempt + 1) / 2;
                int direction = (attempt & 1) == 0 ? 1 : -1;
                int candidateY = Math.max(4, Math.min(maxY, desiredY + direction * offsetSteps * stepY));
                if (isLabelPositionFree(placed, desiredX, candidateY, boxWidth, boxHeight)) {
                    y = candidateY;
                    found = true;
                    break;
                }
            }
            if (!found) {
                int stepX = 24;
                outer:
                for (int xAttempt = 1; xAttempt <= 12; xAttempt++) {
                    int xOffsetSteps = (xAttempt + 1) / 2;
                    int xDirection = (xAttempt & 1) == 1 ? 1 : -1;
                    int candidateX = Math.max(4, Math.min(maxX,
                            desiredX + xDirection * xOffsetSteps * stepX));
                    for (int yAttempt = 0; yAttempt < 12; yAttempt++) {
                        int yOffsetSteps = (yAttempt + 1) / 2;
                        int yDirection = (yAttempt & 1) == 0 ? 1 : -1;
                        int candidateY = Math.max(4, Math.min(maxY,
                                desiredY + yDirection * yOffsetSteps * stepY));
                        if (isLabelPositionFree(placed, candidateX, candidateY, boxWidth, boxHeight)) {
                            x = candidateX;
                            y = candidateY;
                            found = true;
                            break outer;
                        }
                    }
                }
            }
            placed.add(new PlacedLabel(x, y, boxWidth, boxHeight, target, lines));
        }
        for (PlacedLabel label : placed) {
            int x = label.x();
            int y = label.y();
            int boxWidth = label.boxWidth();
            int boxHeight = label.boxHeight();
            int accent = 0xFF000000 | (label.target().region().color() & 0xFFFFFF);
            graphics.fill(x - 2, y - 2, x + boxWidth + 2, y + boxHeight + 2, 0xCC101010);
            graphics.fill(x - 2, y - 2, x, y + boxHeight + 2, accent);
            List<String> lines = label.lines();
            for (int i = 0; i < lines.size(); i++) {
                graphics.drawString(font, lines.get(i), x + 3, y + i * lineHeight,
                        i == 0 ? 0xFFFFFFFF : 0xFFD8D8D8, true);
            }
        }
    }

    private static boolean isLabelPositionFree(List<PlacedLabel> placed, int x, int y,
                                               int boxWidth, int boxHeight) {
        for (PlacedLabel other : placed) {
            if (other.intersects(x, y, boxWidth, boxHeight)) return false;
        }
        return true;
    }

    static List<String> labelLines(MatchSnapshot.DevRegion region, boolean detailed) {
        String base = baseLabel(region);
        if (region.hasOrdinal()) base += " #" + region.index();
        List<String> lines = new ArrayList<>();
        lines.add(base);
        if (!detailed) return lines;
        String team = teamName(region.team());
        String role = region.slot().isBlank() ? "" : Component.translatable("sfgame.dev_region.slot." + region.slot()).getString();
        lines.add(Component.translatable("sfgame.dev_region.detail.meta", region.kind(), team,
                region.sectorId().isBlank() ? "-" : region.sectorId(),
                region.pointId().isBlank() ? "-" : region.pointId(),
                role.isBlank() ? "-" : role,
                region.index() > 0 ? region.index() + "/" + region.count() : "-").getString());
        lines.add(Component.translatable("sfgame.dev_region.detail.dimension",
                region.dimension().isBlank() ? "-" : region.dimension()).getString());
        lines.add(Component.translatable("sfgame.dev_region.detail.bounds",
                format(region.minX()), format(region.minY()), format(region.minZ()),
                format(region.maxX()), format(region.maxY()), format(region.maxZ())).getString());
        lines.add(Component.translatable("sfgame.dev_region.detail.size",
                format(region.maxX() - region.minX()), format(region.maxY() - region.minY()),
                format(region.maxZ() - region.minZ())).getString());
        return lines;
    }

    private static String baseLabel(MatchSnapshot.DevRegion region) {
        String kind = region.kind();
        String team = teamName(region.team());
        String area = kind.endsWith("_dot") ? "dot" : "region";
        if (kind.equals("team_spawn_dot") || kind.equals("team_spawn_region")) {
            return Component.translatable("sfgame.dev_region.team_spawn." + area, team).getString();
        }
        if (kind.equals("sector_spawn_dot") || kind.equals("sector_spawn_region")) {
            String role = Component.translatable("sfgame.dev_region.slot."
                    + (region.slot().isBlank() ? "unknown" : region.slot())).getString();
            return Component.translatable("sfgame.dev_region.sector_spawn." + area,
                    region.sectorId(), role).getString();
        }
        if (kind.startsWith("point_respawn_inside_")) {
            return Component.translatable("sfgame.dev_region.point_respawn.inside." + area,
                    region.sectorId(), region.pointId(), team).getString();
        }
        if (kind.startsWith("point_respawn_nearby_")) {
            return Component.translatable("sfgame.dev_region.point_respawn.nearby." + area,
                    region.sectorId(), region.pointId(), team).getString();
        }
        if (kind.equals("capture_point")) {
            if (!region.sectorId().isBlank()) {
                return Component.translatable("sfgame.dev_region.breakthrough_point",
                        region.sectorId(), region.pointId()).getString();
            }
            return Component.translatable("sfgame.dev_region.domination_point", region.pointId()).getString();
        }
        if (kind.equals("ctf_home_capture")) {
            return Component.translatable("sfgame.dev_region.ctf_home_capture", team).getString();
        }
        if (kind.equals("ctf_home_flag")) {
            return Component.translatable("sfgame.dev_region.ctf_home_flag", team).getString();
        }
        if (kind.equals("ctf_home_depot")) {
            return Component.translatable("sfgame.dev_region.ctf_home_depot", team).getString();
        }
        if (kind.equals("ctf_forward")) {
            return Component.translatable("sfgame.dev_region.ctf_forward", team).getString();
        }
        if (kind.equals("selection")) {
            return Component.translatable("sfgame.dev_region.selection").getString();
        }
        return Component.translatable("sfgame.dev_region.unknown").getString();
    }

    private static String teamName(TeamSide team) {
        if (team == null || team == TeamSide.NONE) return "-";
        return Component.translatable("sfgame.dev_region.team." + team.id()).getString();
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static void beginOutlinePass() {
        savedFogStart = RenderSystem.getShaderFogStart();
        savedFogEnd = RenderSystem.getShaderFogEnd();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        // 1.20.1 expands VertexFormat.Mode.LINES as screen-space quads in
        // rendertype_lines; position_color has no Normal attribute and would
        // collapse the duplicated vertices into degenerate triangles.
        RenderSystem.setShader(GameRenderer::getRendertypeLinesShader);
        RenderSystem.lineWidth(OUTLINE_WIDTH);
        RenderSystem.setShaderFogStart(1.0E9F);
        RenderSystem.setShaderFogEnd(2.0E9F);
    }

    private static void endOutlinePass() {
        RenderSystem.setShaderFogStart(savedFogStart);
        RenderSystem.setShaderFogEnd(savedFogEnd);
        RenderSystem.lineWidth(1.0F);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    static int[][] overlapPalettes(List<MatchSnapshot.DevRegion> regions) {
        int count = regions.size();
        int[][] palettes = new int[count][];
        boolean[] visited = new boolean[count];
        for (int start = 0; start < count; start++) {
            if (visited[start] || isSelection(regions.get(start))) continue;
            List<Integer> component = new ArrayList<>();
            List<Integer> queue = new ArrayList<>();
            visited[start] = true;
            queue.add(start);
            for (int cursor = 0; cursor < queue.size(); cursor++) {
                int current = queue.get(cursor);
                component.add(current);
                MatchSnapshot.DevRegion first = regions.get(current);
                for (int other = 0; other < count; other++) {
                    if (visited[other] || isSelection(regions.get(other))) continue;
                    if (overlaps(first, regions.get(other))) {
                        visited[other] = true;
                        queue.add(other);
                    }
                }
            }
            if (component.size() <= 1) continue;
            component.sort(java.util.Comparator.comparingInt(index -> index));
            int[] palette = new int[component.size()];
            for (int slot = 0; slot < component.size(); slot++) {
                int color = regions.get(component.get(slot)).color();
                palette[slot] = (OUTLINE_ALPHA << 24) | (color & 0xFFFFFF);
            }
            for (int index : component) palettes[index] = palette;
        }
        return palettes;
    }

    private static boolean isSelection(MatchSnapshot.DevRegion region) {
        return "selection".equals(region.kind());
    }

    private static boolean overlaps(MatchSnapshot.DevRegion first, MatchSnapshot.DevRegion second) {
        if (!first.dimension().equals(second.dimension())) return false;
        double[] ax = {first.minX(), first.maxX()};
        double[] ay = {first.minY(), first.maxY()};
        double[] az = {first.minZ(), first.maxZ()};
        double[] bx = {second.minX(), second.maxX()};
        double[] by = {second.minY(), second.maxY()};
        double[] bz = {second.minZ(), second.maxZ()};
        for (double xa : ax) for (double za : az) for (double xb : bx) for (double zb : bz) {
            if (near(xa, xb) && near(za, zb)
                    && positiveOverlap(first.minY(), first.maxY(), second.minY(), second.maxY())) return true;
        }
        for (double ya : ay) for (double za : az) for (double yb : by) for (double zb : bz) {
            if (near(ya, yb) && near(za, zb)
                    && positiveOverlap(first.minX(), first.maxX(), second.minX(), second.maxX())) return true;
        }
        for (double xa : ax) for (double ya : ay) for (double xb : bx) for (double yb : by) {
            if (near(xa, xb) && near(ya, yb)
                    && positiveOverlap(first.minZ(), first.maxZ(), second.minZ(), second.maxZ())) return true;
        }
        return false;
    }

    private static boolean near(double first, double second) {
        return Math.abs(first - second) <= EDGE_EPSILON;
    }

    private static boolean positiveOverlap(double firstMin, double firstMax, double secondMin, double secondMax) {
        return Math.min(firstMax, secondMax) - Math.max(firstMin, secondMin) > EDGE_EPSILON;
    }

    private static void edges(BufferBuilder buffer, Matrix4f pose, Matrix3f normal,
                              double minX, double minY, double minZ,
                              double maxX, double maxY, double maxZ, int argb) {
        edges(buffer, pose, normal, minX, minY, minZ, maxX, maxY, maxZ, null, argb);
    }

    private static void edges(BufferBuilder buffer, Matrix4f pose, Matrix3f normal,
                              double minX, double minY, double minZ,
                              double maxX, double maxY, double maxZ, int[] palette) {
        edges(buffer, pose, normal, minX, minY, minZ, maxX, maxY, maxZ, palette, palette[0]);
    }

    private static void edges(BufferBuilder buffer, Matrix4f pose, Matrix3f normal,
                              double minX, double minY, double minZ,
                              double maxX, double maxY, double maxZ,
                              @Nullable int[] palette, int fallbackArgb) {
        // Bottom ring (X edges use +X normal, Z edges use +Z normal, etc.;
        // rendertype_lines projects Normal to determine screen-space width).
        edge(buffer, pose, normal, palette, fallbackArgb, minX, minY, minZ, maxX, minY, minZ, 1, 0, 0);
        edge(buffer, pose, normal, palette, fallbackArgb, maxX, minY, minZ, maxX, minY, maxZ, 0, 0, 1);
        edge(buffer, pose, normal, palette, fallbackArgb, maxX, minY, maxZ, minX, minY, maxZ, 1, 0, 0);
        edge(buffer, pose, normal, palette, fallbackArgb, minX, minY, maxZ, minX, minY, minZ, 0, 0, 1);
        // Top ring.
        edge(buffer, pose, normal, palette, fallbackArgb, minX, maxY, minZ, maxX, maxY, minZ, 1, 0, 0);
        edge(buffer, pose, normal, palette, fallbackArgb, maxX, maxY, minZ, maxX, maxY, maxZ, 0, 0, 1);
        edge(buffer, pose, normal, palette, fallbackArgb, maxX, maxY, maxZ, minX, maxY, maxZ, 1, 0, 0);
        edge(buffer, pose, normal, palette, fallbackArgb, minX, maxY, maxZ, minX, maxY, minZ, 0, 0, 1);
        // Verticals.
        edge(buffer, pose, normal, palette, fallbackArgb, minX, minY, minZ, minX, maxY, minZ, 0, 1, 0);
        edge(buffer, pose, normal, palette, fallbackArgb, maxX, minY, minZ, maxX, maxY, minZ, 0, 1, 0);
        edge(buffer, pose, normal, palette, fallbackArgb, maxX, minY, maxZ, maxX, maxY, maxZ, 0, 1, 0);
        edge(buffer, pose, normal, palette, fallbackArgb, minX, minY, maxZ, minX, maxY, maxZ, 0, 1, 0);
    }

    private static void edge(BufferBuilder buffer, Matrix4f pose, Matrix3f normal,
                             @Nullable int[] palette, int fallbackArgb,
                             double x1, double y1, double z1, double x2, double y2, double z2,
                             float nx, float ny, float nz) {
        if (palette == null || palette.length <= 1) {
            coloredLine(buffer, pose, normal, fallbackArgb, x1, y1, z1, x2, y2, z2, nx, ny, nz);
            return;
        }
        double dx = x2 - x1;
        double dy = y2 - y1;
        double dz = z2 - z1;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        int segments = stripeSegments(length, palette.length);
        for (int segment = 0; segment < segments; segment++) {
            double from = (double) segment / segments;
            double to = (double) (segment + 1) / segments;
            coloredLine(buffer, pose, normal, palette[segment % palette.length],
                    x1 + dx * from, y1 + dy * from, z1 + dz * from,
                    x1 + dx * to, y1 + dy * to, z1 + dz * to, nx, ny, nz);
        }
    }

    static int stripeSegments(double edgeLength, int colorCount) {
        int cap = Math.max(MAX_STRIPE_SEGMENTS, colorCount);
        return Math.min(cap, Math.max(colorCount,
                (int) Math.ceil(edgeLength / STRIPE_LENGTH)));
    }

    private static void coloredLine(BufferBuilder buffer, Matrix4f pose, Matrix3f normal, int argb,
                                    double x1, double y1, double z1, double x2, double y2, double z2,
                                    float nx, float ny, float nz) {
        int alpha = Math.max(argb >>> 24 & 0xFF, OUTLINE_ALPHA);
        int red = argb >>> 16 & 0xFF;
        int green = argb >>> 8 & 0xFF;
        int blue = argb & 0xFF;
        line(buffer, pose, normal, red, green, blue, alpha, x1, y1, z1, x2, y2, z2, nx, ny, nz);
    }

    private static void line(BufferBuilder buffer, Matrix4f pose, Matrix3f normal,
                             int red, int green, int blue, int alpha,
                             double x1, double y1, double z1, double x2, double y2, double z2,
                             float nx, float ny, float nz) {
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

    private record ScreenPoint(double x, double y) { }

    private record EdgeHit(ScreenPoint point, double pixelDistance, double worldDistance) { }

    record LabelTarget(MatchSnapshot.DevRegion region, double anchorX, double anchorY,
                       double edgePixelDistance, double rayDistance) { }

    private record PlacedLabel(int x, int y, int boxWidth, int boxHeight,
                               LabelTarget target, List<String> lines) {
        boolean intersects(int otherX, int otherY, int otherWidth, int otherHeight) {
            int left = x - 2;
            int top = y - 2;
            int right = x + boxWidth + 2;
            int bottom = y + boxHeight + 2;
            int otherLeft = otherX - 2;
            int otherTop = otherY - 2;
            int otherRight = otherX + otherWidth + 2;
            int otherBottom = otherY + otherHeight + 2;
            return left < otherRight + 2 && right + 2 > otherLeft
                    && top < otherBottom + 2 && bottom + 2 > otherTop;
        }
    }
}
