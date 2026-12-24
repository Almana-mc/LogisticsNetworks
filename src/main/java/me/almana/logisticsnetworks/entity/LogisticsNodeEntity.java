package me.almana.logisticsnetworks.entity;

import com.mojang.logging.LogUtils;
import me.almana.logisticsnetworks.Config;
import me.almana.logisticsnetworks.component.ComponentCodecs;
import me.almana.logisticsnetworks.data.ChannelData;
import me.almana.logisticsnetworks.data.INodeTracker;
import me.almana.logisticsnetworks.data.IoSide;
import me.almana.logisticsnetworks.data.LogisticsNetwork;
import me.almana.logisticsnetworks.data.NetworkRegistry;
import me.almana.logisticsnetworks.data.NodeRouteChannels;
import me.almana.logisticsnetworks.data.SlotStack;
import me.almana.logisticsnetworks.integration.create.CreateCompat;
import me.almana.logisticsnetworks.logic.NodeAccessPolicy;
import me.almana.logisticsnetworks.registration.Registration;
import me.almana.logisticsnetworks.upgrade.NodeUpgradeData;
import me.almana.logisticsnetworks.utils.ItemStackUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

public class LogisticsNodeEntity extends Entity {

    private static final Logger LOGGER = LogUtils.getLogger();

    public static final int UPGRADE_SLOT_COUNT = 6;
    public static final int CHANNEL_COUNT = 9;

    private static final EntityDataAccessor<BlockPos> ATTACHED_POS = SynchedEntityData
            .defineId(LogisticsNodeEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Boolean> VALID = SynchedEntityData.defineId(LogisticsNodeEntity.class,
            EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Optional<UUID>> NETWORK_ID = SynchedEntityData
            .defineId(LogisticsNodeEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> NETWORK_NAME = SynchedEntityData
            .defineId(LogisticsNodeEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> NETWORK_COLOR = SynchedEntityData
            .defineId(LogisticsNodeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> RENDER_VISIBLE = SynchedEntityData
            .defineId(LogisticsNodeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Optional<UUID>> OWNER_UUID = SynchedEntityData
            .defineId(LogisticsNodeEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> NODE_LABEL = SynchedEntityData
            .defineId(LogisticsNodeEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> HIGHLIGHTED = SynchedEntityData
            .defineId(LogisticsNodeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Optional<UUID>> CREATE_CONTRAPTION_ID = SynchedEntityData
            .defineId(LogisticsNodeEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<BlockPos> CREATE_LOCAL_POS = SynchedEntityData
            .defineId(LogisticsNodeEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Long> ROUTE_CHANNELS = SynchedEntityData
            .defineId(LogisticsNodeEntity.class, EntityDataSerializers.LONG);

    private final ChannelData[] channels = new ChannelData[CHANNEL_COUNT];
    private final ItemStack[] upgradeItems = new ItemStack[UPGRADE_SLOT_COUNT];
    private long labelRevision;

    private final long[] channelCooldowns = new long[CHANNEL_COUNT * ChannelData.LANES];
    private final float[] backoffTicks = new float[CHANNEL_COUNT * ChannelData.LANES];

    private int signal = -1;
    private boolean mounted;

    public LogisticsNodeEntity(EntityType<LogisticsNodeEntity> entityType, Level level) {
        super(entityType, level);
        this.setNoGravity(true);
        this.noPhysics = true;

        for (int i = 0; i < CHANNEL_COUNT; i++) {
            this.channels[i] = new ChannelData();
        }

        Arrays.fill(this.upgradeItems, ItemStack.EMPTY);
        refreshRouteChannels();
    }

    public LogisticsNodeEntity(EntityType<LogisticsNodeEntity> entityType, Level level, BlockPos pos) {
        this(entityType, level);
        this.setPos(Vec3.atCenterOf(pos));
        this.setAttachedPos(pos);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(ATTACHED_POS, BlockPos.ZERO);
        builder.define(VALID, false);
        builder.define(NETWORK_ID, Optional.empty());
        builder.define(NETWORK_NAME, "");
        builder.define(NETWORK_COLOR, me.almana.logisticsnetworks.data.NetworkColors.DEFAULT);
        builder.define(RENDER_VISIBLE, true);
        builder.define(OWNER_UUID, Optional.empty());
        builder.define(NODE_LABEL, "");
        builder.define(HIGHLIGHTED, false);
        builder.define(CREATE_CONTRAPTION_ID, Optional.empty());
        builder.define(CREATE_LOCAL_POS, BlockPos.ZERO);
        builder.define(ROUTE_CHANNELS, 0L);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag compound) {
        ComponentCodecs.parse(NodeState.CODEC, registryAccess(), compound).ifPresent(this::applyState);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag compound) {
        compound.merge((CompoundTag) ComponentCodecs.encode(NodeState.CODEC, registryAccess(), captureState()));
    }

    NodeState captureState() {
        return new NodeState(getAttachedPos(), isValid(), Optional.ofNullable(getNetworkId()), getNetworkName(),
                getNetworkColor(), isRenderVisible(), Optional.ofNullable(getOwnerUUID()), getNodeLabel(),
                labelRevision, isHighlighted(), Optional.ofNullable(getCreateContraptionId()), getCreateLocalPos(),
                List.of(channels), SlotStack.nonEmpty(Arrays.asList(upgradeItems)));
    }

    void applyState(NodeState state) {
        setAttachedPos(state.attachedPos());
        setValid(state.valid());
        state.networkId().ifPresent(this::setNetworkId);
        setNetworkName(state.networkName());
        setNetworkColor(state.networkColor());
        setRenderVisible(state.renderVisible());
        state.owner().ifPresent(this::setOwnerUUID);
        // Label resets revision; keep order
        setNodeLabel(state.nodeLabel());
        setLabelRevision(state.labelRevision());
        setHighlighted(state.highlighted());
        entityData.set(CREATE_CONTRAPTION_ID, state.createContraptionId());
        entityData.set(CREATE_LOCAL_POS, state.createLocalPos());
        for (int i = 0; i < Math.min(CHANNEL_COUNT, state.channels().size()); i++) {
            channels[i].copyFrom(state.channels().get(i));
        }
        System.arraycopy(SlotStack.toSlots(state.upgrades(), UPGRADE_SLOT_COUNT), 0, upgradeItems, 0,
                UPGRADE_SLOT_COUNT);
        refreshRouteChannels();
    }

    public CompoundTag saveNodeState() {
        CompoundTag tag = new CompoundTag();
        addAdditionalSaveData(tag);
        return tag;
    }

    public void loadNodeState(CompoundTag tag) {
        readAdditionalSaveData(tag);
    }

    @Override
    public void tick() {
        boolean upkeep = this.tickCount <= 1 || this.tickCount % 5 == 0;
        if (upkeep && !this.level().isClientSide()) {
            refreshRouteChannels();
        }
        if (isMountedOnCreate()) {
            CreateCompat.tickMountedNode(this);
            return;
        }
        if (!upkeep || this.level().isClientSide()) return;

        BlockPos attached = getAttachedPos();
        if (!attached.equals(BlockPos.ZERO)) {
            Vec3 target = Vec3.atBottomCenterOf(attached);
            if (distanceToSqr(target) > 0.001) {
                setPos(target);
            }

            if (this.tickCount % 20 == 0) {
                if (this.level().isEmptyBlock(attached)) {
                    if (this.getNetworkId() != null && this.level() instanceof ServerLevel serverLevel) {
                        NetworkRegistry registry = NetworkRegistry.get(serverLevel);
                        registry.removeNodeFromNetwork(this.getNetworkId(), this.getUUID());
                        registry.evictCapabilities(serverLevel, attached);
                    }
                    if (Config.dropNodeItem) {
                        this.spawnAtLocation(
                                Registration.LOGISTICS_NODE_ITEM.get());
                    }
                    this.discard();
                }
            }
        }
    }

    private void refreshRouteChannels() {
        long bits = 0L;
        if (isValidNode() && getNetworkId() != null && CreateCompat.isResolved(this)) {
            bits = NodeRouteChannels.encode(channels, isMountedOnCreate(), NodeUpgradeData.availableTypes(this));
        }
        this.entityData.set(ROUTE_CHANNELS, bits);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distanceSq) {
        return distanceSq < 48.0 * 48.0;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        if (isMountedOnCreate()) {
            // Fits any contraption rotation
            return AABB.ofSize(position(), 2.5, 2.5, 2.5);
        }
        return new AABB(getX() - 0.5, getY(), getZ() - 0.5, getX() + 0.5, getY() + 1.0, getZ() + 0.5);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void push(double x, double y, double z) {
    }

    @Override
    public void push(Entity entity) {
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    // Hides nodes from minimap radars
    @Override
    public boolean isInvisible() {
        return true;
    }

    @Override
    public void kill() {
        LOGGER.warn(
                "Attempt to kill LogisticsNodeEntity ignored. Please use '/logisticsnetworks removeNodes' or '/ln removeNodes' instead to safely remove nodes.");
    }

    @Override
    public boolean teleportTo(ServerLevel level, double x, double y, double z, Set<RelativeMovement> relativeMovements,
            float yRot, float xRot) {
        return false;
    }

    @Override
    public void teleportTo(double x, double y, double z) {
    }

    @Nullable
    @Override
    public Entity changeDimension(DimensionTransition transition) {
        return null;
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket(ServerEntity serverEntity) {
        return super.getAddEntityPacket(serverEntity);
    }

    public void setAttachedPos(BlockPos pos) {
        this.entityData.set(ATTACHED_POS, pos);
    }

    public BlockPos getAttachedPos() {
        return this.entityData.get(ATTACHED_POS);
    }

    public int signal() {
        if (isMountedOnCreate()) {
            return 0;
        }
        if (signal < 0) {
            signal = level().getBestNeighborSignal(getAttachedPos());
            ((INodeTracker) level()).logisticsNetworks$registerNode(this);
        }
        return signal;
    }

    public void forgetSignal() {
        signal = -1;
        if (level() instanceof INodeTracker tracker) {
            tracker.logisticsNetworks$removeNode(this);
        }
    }

    public void moveAttachment(BlockPos pos, Vec3 entityPos) {
        forgetSignal();
        BlockPos previousPos = getAttachedPos();
        setPos(entityPos);
        setAttachedPos(pos);

        if (this.level() instanceof ServerLevel serverLevel && getNetworkId() != null) {
            NetworkRegistry registry = NetworkRegistry.get(serverLevel);
            registry.evictCapabilities(serverLevel, previousPos);
            registry.evictCapabilities(serverLevel, pos);
            registry.invalidateNetwork(getNetworkId());
        }
    }

    public boolean isMountedOnCreate() {
        return mounted;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (CREATE_CONTRAPTION_ID.equals(key)) {
            mounted = entityData.get(CREATE_CONTRAPTION_ID).isPresent();
        }
    }

    @Nullable
    public UUID getCreateContraptionId() {
        return entityData.get(CREATE_CONTRAPTION_ID).orElse(null);
    }

    public BlockPos getCreateLocalPos() {
        return entityData.get(CREATE_LOCAL_POS);
    }

    public void mountOnCreate(UUID contraptionId, BlockPos localPos) {
        forgetSignal();
        entityData.set(CREATE_CONTRAPTION_ID, Optional.of(contraptionId));
        entityData.set(CREATE_LOCAL_POS, localPos.immutable());
        if (level() instanceof ServerLevel serverLevel && getNetworkId() != null) {
            NetworkRegistry registry = NetworkRegistry.get(serverLevel);
            registry.evictCapabilities(serverLevel, getAttachedPos());
            registry.invalidateNetwork(getNetworkId());
        }
    }

    public void updateMountedPosition(Vec3 position) {
        setPos(position);
        setAttachedPos(BlockPos.containing(position));
    }

    public void dismountFromCreate(BlockPos attachedPos, Vec3 position,
            UnaryOperator<Direction> directionTransform) {
        entityData.set(CREATE_CONTRAPTION_ID, Optional.empty());
        entityData.set(CREATE_LOCAL_POS, BlockPos.ZERO);
        for (ChannelData channel : channels) {
            Direction direction = channel.getIoSide().direction();
            if (direction != null) {
                channel.setIoSide(IoSide.of(directionTransform.apply(direction)));
            }
        }
        moveAttachment(attachedPos, position);
    }

    public void setValid(boolean valid) {
        this.entityData.set(VALID, valid);
    }

    public boolean isValid() {
        return this.entityData.get(VALID);
    }

    public boolean isValidNode() {
        return isValid();
    }

    public boolean isActive() {
        return isValidNode() && isAlive();
    }

    @Nullable
    public UUID getNetworkId() {
        return this.entityData.get(NETWORK_ID).orElse(null);
    }

    public void setNetworkId(@Nullable UUID networkId) {
        this.entityData.set(NETWORK_ID, Optional.ofNullable(networkId));
        if (networkId == null) {
            setNetworkName("");
            setNetworkColor(me.almana.logisticsnetworks.data.NetworkColors.DEFAULT);
        }
    }

    public String getNetworkName() {
        return this.entityData.get(NETWORK_NAME);
    }

    public void setNetworkName(@Nullable String networkName) {
        this.entityData.set(NETWORK_NAME, networkName == null ? "" : networkName);
    }

    public int getNetworkColor() {
        return this.entityData.get(NETWORK_COLOR);
    }

    public void setNetworkColor(int color) {
        this.entityData.set(NETWORK_COLOR, me.almana.logisticsnetworks.data.NetworkColors.mask(color));
    }

    public boolean isRenderVisible() {
        return this.entityData.get(RENDER_VISIBLE);
    }

    public void setRenderVisible(boolean visible) {
        this.entityData.set(RENDER_VISIBLE, visible);
    }

    public boolean isHighlighted() {
        return this.entityData.get(HIGHLIGHTED);
    }

    public void setHighlighted(boolean highlighted) {
        this.entityData.set(HIGHLIGHTED, highlighted);
    }

    public long getRouteChannels() {
        return this.entityData.get(ROUTE_CHANNELS);
    }

    @Nullable
    public UUID getOwnerUUID() {
        return this.entityData.get(OWNER_UUID).orElse(null);
    }

    public void setOwnerUUID(@Nullable UUID ownerUuid) {
        this.entityData.set(OWNER_UUID, Optional.ofNullable(ownerUuid));
    }

    public boolean isOwnedBy(Player player) {
        UUID owner = getOwnerUUID();
        return NodeAccessPolicy.canAccess(owner, player);
    }

    public String getNodeLabel() {
        return this.entityData.get(NODE_LABEL);
    }

    public void setNodeLabel(@Nullable String label) {
        String sanitized = label == null ? "" : label.trim();
        if (sanitized.length() > 48) {
            sanitized = sanitized.substring(0, 48);
        }
        if (!sanitized.equals(getNodeLabel())) labelRevision = 0;
        this.entityData.set(NODE_LABEL, sanitized);
    }

    public long getLabelRevision() {
        return labelRevision;
    }

    public void setLabelRevision(long revision) {
        labelRevision = Math.max(0, revision);
    }

    @Nullable
    public ChannelData getChannel(int index) {
        if (index < 0 || index >= CHANNEL_COUNT)
            return null;
        return channels[index];
    }

    public ChannelData[] getChannels() {
        return channels;
    }

    public ItemStack getUpgradeItem(int slot) {
        if (slot < 0 || slot >= UPGRADE_SLOT_COUNT)
            return ItemStack.EMPTY;
        return upgradeItems[slot];
    }

    public void setUpgradeItem(int slot, ItemStack stack) {
        if (slot >= 0 && slot < UPGRADE_SLOT_COUNT) {
            int previousTier = NodeUpgradeData.getUpgradeTier(this);
            upgradeItems[slot] = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
            if (!level().isClientSide) {
                int tier = NodeUpgradeData.getUpgradeTier(this);
                if (previousTier != tier) {
                    for (int index = 0; index < channels.length; index++) {
                        ChannelData channel = channels[index];
                        NodeUpgradeData.applyTierChange(channel, previousTier, tier);
                        channel.resetResourceRotation();
                        me.almana.logisticsnetworks.network.ServerPayloadHandler.sendChannelSyncToViewers(this, index, channel);
                    }
                }
            }
        }
    }

    public long getLastExecution(int index, int lane) {
        return channelCooldowns[index * ChannelData.LANES + lane];
    }

    public void setLastExecution(int index, int lane, long time) {
        channelCooldowns[index * ChannelData.LANES + lane] = time;
    }

    public float getBackoffTicks(int index, int lane) {
        return backoffTicks[index * ChannelData.LANES + lane];
    }

    public void setBackoffTicks(int index, int lane, float value) {
        backoffTicks[index * ChannelData.LANES + lane] = value;
    }

    public void dropUpgrades(@Nullable Player player) {
        for (int i = 0; i < UPGRADE_SLOT_COUNT; i++) {
            ItemStack stack = upgradeItems[i];
            if (!stack.isEmpty()) {
                if (player == null) {
                    spawnAtLocation(stack.copy());
                } else {
                    ItemStackUtils.give(player, stack.copy());
                }
                upgradeItems[i] = ItemStack.EMPTY;
            }
        }
    }

    public void dropUpgrades() {
        dropUpgrades(null);
    }

    public void dropFilters() {
        for (int channelIndex = 0; channelIndex < CHANNEL_COUNT; channelIndex++) {
            ChannelData channel = channels[channelIndex];
            channel.clearFilterItems();
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        this.dropFilters();
        this.dropUpgrades();
        super.remove(reason);
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        forgetPreparedNodes();
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        forgetSignal();
        forgetPreparedNodes();
    }

    private void forgetPreparedNodes() {
        if (level() instanceof ServerLevel serverLevel && getNetworkId() != null) {
            NetworkRegistry registry = NetworkRegistry.get(serverLevel);
            LogisticsNetwork network = registry.getNetwork(getNetworkId());
            if (network != null) {
                network.setPreparedNodes(null);
                if (network.rememberPosition(getUUID(), GlobalPos.of(level().dimension(), getAttachedPos()))) {
                    registry.setDirty();
                }
            }
        }
    }
}
