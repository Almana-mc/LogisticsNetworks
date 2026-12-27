package me.almana.logisticsnetworks.client;

import com.mojang.blaze3d.vertex.PoseStack;
import me.almana.logisticsnetworks.item.WornWrench;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.almana.logisticsnetworks.ClientConfig;
import me.almana.logisticsnetworks.Config;
import me.almana.logisticsnetworks.LogisticsNetworks;
import me.almana.logisticsnetworks.client.flow.WrenchFlowRenderer;
import me.almana.logisticsnetworks.client.model.NodeModel;
import me.almana.logisticsnetworks.entity.LogisticsNodeEntity;
import me.almana.logisticsnetworks.integration.create.CreateCompat;
import me.almana.logisticsnetworks.integration.create.NodeAttachmentKey;
import me.almana.logisticsnetworks.integration.create.NodeRenderContext;
import me.almana.logisticsnetworks.integration.iris.IrisCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.gui.Font;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class LogisticsNodeRenderer extends EntityRenderer<LogisticsNodeEntity> {

    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(LogisticsNetworks.MOD_ID,
            "textures/entity/node.png");
    private static final ResourceLocation FRAME_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            LogisticsNetworks.MOD_ID, "textures/block/node_frame.png");
    private static final float MODEL_SCALE = 1.002f;
    private static final float BOUNDS_OFFSET = 0.5f;
    private static final float BLOCK_MIN = -0.5f;
    private static final float BLOCK_MAX = 0.5f;
    private static final float BLOCK_BOTTOM = 0.0f;
    private static final float BLOCK_TOP = 1.0f;
    private static final double SHAPE_SIDE_EPS = 1.0E-4;
    private final NodeModel<LogisticsNodeEntity> model;

    private static final List<LogisticsNodeEntity> cachedNodeList = new ArrayList<>();
    private static Set<Integer> allowedNodeIds;
    private static Set<Integer> visibleNodeIds;
    private static long lastComputeTick = -1;
    private static net.minecraft.client.multiplayer.ClientLevel selectionLevel;
    private static final Map<NodeAttachmentKey, LogisticsNodeEntity> nodesByAttachment = new HashMap<>();
    private static long lastLookupTick = -1;

    public LogisticsNodeRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.model = new NodeModel<>(context.bakeLayer(NodeModel.LAYER_LOCATION));
    }

    @Override
    public void render(LogisticsNodeEntity entity, float yaw, float partialTick, PoseStack poseStack,
            MultiBufferSource buffer, int light) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null)
            return;

        NodeRenderContext context = CreateCompat.getRenderContext(entity, partialTick);
        if (context == null)
            return;

        boolean isVisible = entity.isRenderVisible();
        boolean isHighlighted = entity.isHighlighted();
        boolean isHoldingWrench = holdingWrench(mc);
        boolean shadowPass = IrisCompat.isRenderingShadowPass();

        if (!isVisible && !isHighlighted && !isHoldingWrench)
            return;

        updateAllowedNodes(mc);

        if (isHoldingWrench && allowedNodeIds != null && !allowedNodeIds.contains(entity.getId())) {
            isHoldingWrench = false;
            if (!isVisible && !isHighlighted)
                return;
        }

        boolean canRenderModel = visibleNodeIds == null || visibleNodeIds.contains(entity.getId());
        poseStack.pushPose();
        Vec3 offset = context.position().subtract(entity.getPosition(partialTick));
        poseStack.translate(offset.x, offset.y, offset.z);
        poseStack.pushPose();
        poseStack.mulPose(context.rotation());
        if ((isVisible || isHoldingWrench || isHighlighted) && canRenderModel) {
            if (isHoldingWrench && !shadowPass) {
                WrenchFlowRenderer.queue(entity, poseStack.last(), mc.gameRenderer.getMainCamera().getPosition());
            }
            renderModel(entity, context, partialTick, poseStack, buffer, light, isVisible);
        }

        if (isHighlighted && !shadowPass) {
            NodeHighlightRenderer.queue(context, 0.15F, 0.45F, 1.0F, 0.35F, true);
        } else if (isHoldingWrench && !shadowPass) {
            int networkColor = entity.getNetworkColor();
            float red = ((networkColor >> 16) & 0xFF) / 255.0F;
            float green = ((networkColor >> 8) & 0xFF) / 255.0F;
            float blue = (networkColor & 0xFF) / 255.0F;
            NodeHighlightRenderer.queue(context, red, green, blue, 0.35F, false);
            renderWrenchDebug(entity, context.rotation(), poseStack, buffer, light);
        }
        poseStack.popPose();

        if (!shadowPass && (isHoldingWrench || isHighlighted)) {
            super.render(entity, yaw, partialTick, poseStack, buffer, light);
        }
        poseStack.popPose();
    }

    private static long wrenchCheckTick = Long.MIN_VALUE;
    private static boolean holdingWrench;

    private static boolean holdingWrench(Minecraft mc) {
        long tick = mc.level.getGameTime();
        if (tick != wrenchCheckTick) {
            wrenchCheckTick = tick;
            holdingWrench = !WornWrench.held(mc.player).isEmpty();
        }
        return holdingWrench;
    }

    @Override
    protected boolean shouldShowName(LogisticsNodeEntity entity) {
        var mc = Minecraft.getInstance();
        return mc.player != null && holdingWrench(mc)
                && (allowedNodeIds == null || allowedNodeIds.contains(entity.getId()));
    }

    @Override
    protected void renderNameTag(LogisticsNodeEntity entity, Component displayName, PoseStack poseStack,
            MultiBufferSource buffer, int packedLight, float partialTick) {
        String networkName = entity.getNetworkName();
        String title = (networkName == null || networkName.isBlank()) ? "No Network" : networkName;
        String nodeLabel = entity.getNodeLabel();
        poseStack.pushPose();
        if (!nodeLabel.isEmpty()) {
            super.renderNameTag(entity, Component.literal(nodeLabel), poseStack, buffer, packedLight, partialTick);
            poseStack.translate(0.0F, 9.0F * 1.15F * 0.025F, 0.0F);
        }
        super.renderNameTag(entity, Component.literal(title), poseStack, buffer, packedLight, partialTick);
        poseStack.popPose();
    }

    private void renderModel(LogisticsNodeEntity entity, NodeRenderContext context, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int light, boolean isVisible) {
        int color = isVisible ? -1 : 0x55FFFFFF;
        if (ClientConfig.connectedNodeTextures
                && renderConnectedModel(entity, context, partialTick, poseStack, buffer, light, color)) {
            return;
        }

        VertexConsumer consumer = buffer
                .getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(entity)));
        poseStack.pushPose();
        poseStack.translate(0.0, 0.5, 0.0);
        poseStack.scale(-MODEL_SCALE, -MODEL_SCALE, MODEL_SCALE);
        poseStack.translate(0.0, -1.0, 0.0);
        model.renderToBuffer(poseStack, consumer, light, OverlayTexture.NO_OVERLAY, color);
        poseStack.popPose();
    }

    private boolean renderConnectedModel(LogisticsNodeEntity entity, NodeRenderContext context, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int light, int color) {
        AABB shapeBounds = shapeBounds(context.shapeLevel(), context.shapePos());
        if (shapeBounds == null) {
            return false;
        }

        int connections = getConnectionMask(entity, context, partialTick);
        RenderBounds bounds = renderBounds(connections, shapeBounds);

        Matrix4f matrix = poseStack.last().pose();
        VertexConsumer consumer = buffer.getBuffer(RenderType.entityCutoutNoCull(FRAME_TEXTURE));
        NodeGeometry.emit(matrix, consumer, bounds.connections(), light, color,
                bounds.minX(), bounds.minY(), bounds.minZ(), bounds.maxX(), bounds.maxY(), bounds.maxZ());
        return true;
    }

    private void renderWrenchDebug(LogisticsNodeEntity entity, Quaternionf rotation, PoseStack poseStack,
            MultiBufferSource buffer, int light) {
        if (Config.debugMode) {
            poseStack.pushPose();
            poseStack.translate(0.0, -0.75, 0.0);
            renderDebugInfo(entity, new Quaternionf(rotation).conjugate(), poseStack, buffer, light);
            poseStack.popPose();
        }
    }

    private void renderDebugInfo(LogisticsNodeEntity entity, Quaternionf inverseRotation, PoseStack poseStack,
            MultiBufferSource buffer, int light) {
        poseStack.pushPose();
        poseStack.translate(0.0, -0.25, 0.0);

        String nodeId = "Node: " + entity.getUUID().toString().substring(0, 8);
        renderLabel(entity, nodeId, inverseRotation, poseStack, buffer, light);

        poseStack.translate(0.0, -0.25, 0.0);

        StringBuilder channels = new StringBuilder("Ch: ");
        for (int i = 0; i < entity.getChannels().length; i++) {
            var channel = entity.getChannel(i);
            if (channel != null && channel.isEnabled()) {
                channels.append(i).append(" ");
            }
        }
        renderLabel(entity, channels.toString(), inverseRotation, poseStack, buffer, light);

        poseStack.popPose();
    }

    private void renderLabel(LogisticsNodeEntity entity, String text, Quaternionf inverseRotation,
            PoseStack poseStack, MultiBufferSource buffer, int light) {
        poseStack.pushPose();
        poseStack.mulPose(inverseRotation);
        poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
        poseStack.scale(-0.025F, -0.025F, 0.025F);

        var font = this.getFont();
        float x = (float) (-font.width(text) / 2);
        int fullbright = 15728880;

        font.drawInBatch(text, x, 0, 0x20FFFFFF, false, poseStack.last().pose(), buffer,
                Font.DisplayMode.SEE_THROUGH, 0x40000000, fullbright);
        font.drawInBatch(text, x, 0, 0xFFFFFFFF, false, poseStack.last().pose(), buffer,
                Font.DisplayMode.NORMAL, 0, fullbright);

        poseStack.popPose();
    }

    static void clearLevelCache() {
        selectionLevel = null;
        cachedNodeList.clear();
        nodesByAttachment.clear();
        lastLookupTick = -1;
    }

    private static void updateAllowedNodes(Minecraft mc) {
        if (selectionLevel != mc.level) {
            selectionLevel = mc.level;
            allowedNodeIds = null;
            visibleNodeIds = null;
            lastComputeTick = -5;
        }
        if (mc.level == null || mc.player == null) {
            allowedNodeIds = null;
            visibleNodeIds = null;
            lastComputeTick = -1;
            return;
        }
        long tick = mc.level.getGameTime();
        if (tick - lastComputeTick < 5)
            return;
        lastComputeTick = tick;

        cachedNodeList.clear();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof LogisticsNodeEntity node) {
                cachedNodeList.add(node);
            }
        }

        int wrenchLimit = ClientConfig.maxRenderedNodes;
        int visibleLimit = ClientConfig.maxVisibleNodes;
        boolean needsSort = cachedNodeList.size() > wrenchLimit
                || (visibleLimit > 0 && cachedNodeList.size() > visibleLimit);

        if (!needsSort) {
            allowedNodeIds = null;
            visibleNodeIds = null;
            return;
        }

        double px = mc.player.getX(), py = mc.player.getY(), pz = mc.player.getZ();
        cachedNodeList.sort(Comparator.comparingDouble(n -> n.distanceToSqr(px, py, pz)));

        if (cachedNodeList.size() > wrenchLimit) {
            if (allowedNodeIds == null) {
                allowedNodeIds = new HashSet<>(wrenchLimit * 2);
            } else {
                allowedNodeIds.clear();
            }
            for (int i = 0; i < wrenchLimit && i < cachedNodeList.size(); i++) {
                allowedNodeIds.add(cachedNodeList.get(i).getId());
            }
        } else {
            allowedNodeIds = null;
        }

        if (visibleLimit > 0 && cachedNodeList.size() > visibleLimit) {
            if (visibleNodeIds == null) {
                visibleNodeIds = new HashSet<>(visibleLimit * 2);
            } else {
                visibleNodeIds.clear();
            }
            for (int i = 0; i < visibleLimit && i < cachedNodeList.size(); i++) {
                visibleNodeIds.add(cachedNodeList.get(i).getId());
            }
        } else {
            visibleNodeIds = null;
        }
    }

    private static int getConnectionMask(LogisticsNodeEntity entity, NodeRenderContext context, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return NodeConnectionMask.NONE;
        }

        updateNodeLookup(mc, partialTick);

        int mask = NodeConnectionMask.NONE;
        NodeAttachmentKey attachmentKey = context.attachmentKey();
        AABB bounds = shapeBounds(context.shapeLevel(), context.shapePos());
        if (bounds == null) {
            return NodeConnectionMask.NONE;
        }

        for (Direction direction : Direction.values()) {
            LogisticsNodeEntity neighbor = nodesByAttachment.get(relative(attachmentKey, direction));
            if (neighbor != null && neighbor != entity
                    && hasMatchingBounds(neighbor, bounds, direction, partialTick)) {
                mask = NodeConnectionMask.add(mask, direction);
            }
        }
        for (Direction first : Direction.values()) {
            for (Direction second : Direction.values()) {
                if (first.ordinal() >= second.ordinal() || !NodeConnectionMask.isCornerPair(first, second)) {
                    continue;
                }
                if (!NodeConnectionMask.has(mask, first) || !NodeConnectionMask.has(mask, second)) {
                    continue;
                }
                NodeAttachmentKey cornerKey = relative(relative(attachmentKey, first), second);
                LogisticsNodeEntity corner = nodesByAttachment.get(cornerKey);
                if (corner == null || !hasCornerBounds(corner, bounds, first, second, partialTick)) {
                    mask = NodeConnectionMask.addCorner(mask, first, second);
                }
            }
        }
        return mask;
    }

    private static RenderBounds renderBounds(int connections, AABB bounds) {
        int boundsConnections = trimConnectionsToBounds(connections, bounds);
        float minX = (float) bounds.minX - BOUNDS_OFFSET;
        float minY = (float) bounds.minY;
        float minZ = (float) bounds.minZ - BOUNDS_OFFSET;
        float maxX = (float) bounds.maxX - BOUNDS_OFFSET;
        float maxY = (float) bounds.maxY;
        float maxZ = (float) bounds.maxZ - BOUNDS_OFFSET;

        if (NodeConnectionMask.has(boundsConnections, Direction.WEST)) minX = BLOCK_MIN;
        if (NodeConnectionMask.has(boundsConnections, Direction.EAST)) maxX = BLOCK_MAX;
        if (NodeConnectionMask.has(boundsConnections, Direction.DOWN)) minY = BLOCK_BOTTOM;
        if (NodeConnectionMask.has(boundsConnections, Direction.UP)) maxY = BLOCK_TOP;
        if (NodeConnectionMask.has(boundsConnections, Direction.NORTH)) minZ = BLOCK_MIN;
        if (NodeConnectionMask.has(boundsConnections, Direction.SOUTH)) maxZ = BLOCK_MAX;

        return new RenderBounds(minX, minY, minZ, maxX, maxY, maxZ, boundsConnections);
    }

    private static int trimConnectionsToBounds(int connections, AABB bounds) {
        int trimmed = connections;
        for (Direction direction : Direction.values()) {
            if (NodeConnectionMask.has(trimmed, direction) && !touchesSide(bounds, direction)) {
                trimmed = NodeConnectionMask.remove(trimmed, direction);
            }
        }
        return trimmed;
    }

    private static boolean touchesSide(AABB bounds, Direction direction) {
        return switch (direction) {
            case WEST -> bounds.minX <= SHAPE_SIDE_EPS;
            case EAST -> bounds.maxX >= 1.0 - SHAPE_SIDE_EPS;
            case DOWN -> bounds.minY <= SHAPE_SIDE_EPS;
            case UP -> bounds.maxY >= 1.0 - SHAPE_SIDE_EPS;
            case NORTH -> bounds.minZ <= SHAPE_SIDE_EPS;
            case SOUTH -> bounds.maxZ >= 1.0 - SHAPE_SIDE_EPS;
        };
    }

    private static AABB shapeBounds(BlockGetter level, BlockPos pos) {
        BlockState blockState = level.getBlockState(pos);
        VoxelShape shape = blockState.getShape(level, pos, CollisionContext.empty());
        return shape.isEmpty() ? null : shape.bounds();
    }

    private static boolean hasMatchingBounds(LogisticsNodeEntity node, AABB bounds, Direction direction,
            float partialTick) {
        if (!isRenderableNeighbor(node)) {
            return false;
        }
        NodeRenderContext context = CreateCompat.getRenderContext(node, partialTick);
        AABB otherBounds = context == null ? null : shapeBounds(context.shapeLevel(), context.shapePos());
        return otherBounds != null && sameCrossSection(bounds, otherBounds, direction.getAxis());
    }

    private static boolean hasCornerBounds(LogisticsNodeEntity node, AABB bounds, Direction first,
            Direction second, float partialTick) {
        if (!isRenderableNeighbor(node)) {
            return false;
        }
        NodeRenderContext context = CreateCompat.getRenderContext(node, partialTick);
        AABB otherBounds = context == null ? null : shapeBounds(context.shapeLevel(), context.shapePos());
        return otherBounds != null && sameRemainingSection(bounds, otherBounds, first.getAxis(), second.getAxis());
    }

    private static boolean sameCrossSection(AABB first, AABB second, Direction.Axis axis) {
        return switch (axis) {
            case X -> sameY(first, second) && sameZ(first, second);
            case Y -> sameX(first, second) && sameZ(first, second);
            case Z -> sameX(first, second) && sameY(first, second);
        };
    }

    private static boolean sameRemainingSection(AABB first, AABB second, Direction.Axis firstAxis,
            Direction.Axis secondAxis) {
        if (firstAxis != Direction.Axis.X && secondAxis != Direction.Axis.X) {
            return sameX(first, second);
        }
        if (firstAxis != Direction.Axis.Y && secondAxis != Direction.Axis.Y) {
            return sameY(first, second);
        }
        return sameZ(first, second);
    }

    private static boolean sameX(AABB first, AABB second) {
        return close(first.minX, second.minX) && close(first.maxX, second.maxX);
    }

    private static boolean sameY(AABB first, AABB second) {
        return close(first.minY, second.minY) && close(first.maxY, second.maxY);
    }

    private static boolean sameZ(AABB first, AABB second) {
        return close(first.minZ, second.minZ) && close(first.maxZ, second.maxZ);
    }

    private static boolean close(double first, double second) {
        return Math.abs(first - second) <= SHAPE_SIDE_EPS;
    }

    private static boolean isRenderableNeighbor(LogisticsNodeEntity node) {
        return node.isAlive() && (node.isRenderVisible() || node.isHighlighted() || isWrenchVisible(node));
    }

    public static boolean isWrenchVisible(LogisticsNodeEntity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !holdingWrench(mc)) {
            return false;
        }
        updateAllowedNodes(mc);
        return allowedNodeIds == null || allowedNodeIds.contains(entity.getId());
    }

    private static NodeAttachmentKey relative(NodeAttachmentKey key, Direction direction) {
        return new NodeAttachmentKey(key.contraptionId(), key.position().relative(direction));
    }

    private static void updateNodeLookup(Minecraft mc, float partialTick) {
        long tick = mc.level.getGameTime();
        if (tick == lastLookupTick) {
            return;
        }
        lastLookupTick = tick;

        nodesByAttachment.clear();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof LogisticsNodeEntity node && node.isActive()) {
                NodeRenderContext context = CreateCompat.getRenderContext(node, partialTick);
                if (context != null) {
                    nodesByAttachment.put(context.attachmentKey(), node);
                }
            }
        }
    }

    private record RenderBounds(float minX, float minY, float minZ, float maxX, float maxY, float maxZ,
            int connections) {
    }

    @Override
    protected int getBlockLightLevel(LogisticsNodeEntity entity, BlockPos pos) {
        return 15;
    }

    @Override
    public ResourceLocation getTextureLocation(LogisticsNodeEntity entity) {
        return TEXTURE;
    }
}
