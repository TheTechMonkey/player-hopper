package com.techmonkey.playerhopper;

import com.techmonkey.playerhopper.mixin.BlockDisplayAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.UUID;

public final class PlayerHopperBlockEntity extends BaseContainerBlockEntity implements WorldlyContainer {
    private static final Component DEFAULT_NAME = Component.translatable("container.player_hopper.player_hopper");
    private static final int[] ALL_SLOTS = {0, 1, 2, 3, 4};
    private static final int TRANSFER_COOLDOWN = 8;

    private NonNullList<ItemStack> items = NonNullList.withSize(5, ItemStack.EMPTY);
    private int transferCooldown;
    private BlockState disguise;
    private UUID displayUuid;
    private int displayCheckDelay;

    public PlayerHopperBlockEntity(BlockPos pos, BlockState state) {
        super(PlayerHopper.BLOCK_ENTITY, pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, PlayerHopperBlockEntity hopper) {
        if (!(level instanceof ServerLevel serverLevel)) return;

        hopper.maintainDisguiseDisplay(serverLevel);

        if (!state.getValue(HopperBlock.ENABLED)) return;
        if (hopper.transferCooldown-- > 0) return;

        boolean changed = hopper.pushOneItem(serverLevel, state);
        changed |= hopper.pullOneItemFromNearbyPlayer(serverLevel, pos);
        if (changed) {
            hopper.setChanged();
            level.blockEntityChanged(pos);
        }
        hopper.transferCooldown = TRANSFER_COOLDOWN;
    }

    private boolean pushOneItem(ServerLevel level, BlockState state) {
        Direction outputDirection = state.getValue(HopperBlock.FACING);
        Container destination = HopperBlockEntity.getContainerAt(level, worldPosition.relative(outputDirection));
        if (destination == null) return false;

        for (int slot = 0; slot < items.size(); slot++) {
            ItemStack sourceStack = items.get(slot);
            if (sourceStack.isEmpty()) continue;

            ItemStack oneItem = sourceStack.copyWithCount(1);
            ItemStack remainder = HopperBlockEntity.addItem(this, destination, oneItem, outputDirection.getOpposite());
            if (remainder.isEmpty()) {
                sourceStack.shrink(1);
                if (sourceStack.isEmpty()) items.set(slot, ItemStack.EMPTY);
                destination.setChanged();
                return true;
            }
        }
        return false;
    }

    private boolean pullOneItemFromNearbyPlayer(ServerLevel level, BlockPos pos) {
        if (isCompletelyFull()) return false;

        // A 3x3 footprint centered over the hopper, covering the two standing levels
        // requested: directly above and one additional block higher.
        AABB collectionArea = new AABB(
                pos.getX() - 1.0, pos.getY() + 1.0, pos.getZ() - 1.0,
                pos.getX() + 2.0, pos.getY() + 3.0, pos.getZ() + 2.0);
        List<Player> players = level.getEntitiesOfClass(Player.class, collectionArea,
                player -> player.isAlive() && !player.isSpectator());

        for (Player player : players) {
            Inventory inventory = player.getInventory();
            NonNullList<ItemStack> mainInventory = inventory.getNonEquipmentItems();
            int lastMainSlot = Math.min(35, mainInventory.size() - 1);

            // Slots 0-8 are the hotbar. Only slots 9-35 may be extracted.
            for (int slot = 9; slot <= lastMainSlot; slot++) {
                ItemStack sourceStack = mainInventory.get(slot);
                if (sourceStack.isEmpty()) continue;

                ItemStack oneItem = sourceStack.copyWithCount(1);
                ItemStack remainder = HopperBlockEntity.addItem(inventory, this, oneItem, null);
                if (remainder.isEmpty()) {
                    sourceStack.shrink(1);
                    if (sourceStack.isEmpty()) mainInventory.set(slot, ItemStack.EMPTY);
                    inventory.setChanged();
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isCompletelyFull() {
        for (ItemStack stack : items) {
            if (stack.isEmpty() || stack.getCount() < stack.getMaxStackSize()) return false;
        }
        return true;
    }

    public void setDisguise(BlockState disguise) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        this.disguise = disguise;
        setChanged();
        BlockState current = getBlockState();
        if (!current.getValue(PlayerHopperBlock.DISGUISED)) {
            serverLevel.setBlock(worldPosition, current.setValue(PlayerHopperBlock.DISGUISED, true), 3);
        }
        removeDisplay(serverLevel);
        spawnDisplay(serverLevel);
    }

    public void clearDisguise() {
        if (!(level instanceof ServerLevel serverLevel)) return;
        this.disguise = null;
        setChanged();
        removeDisplay(serverLevel);
        BlockState current = getBlockState();
        if (current.getValue(PlayerHopperBlock.DISGUISED)) {
            serverLevel.setBlock(worldPosition, current.setValue(PlayerHopperBlock.DISGUISED, false), 3);
        }
    }

    private void maintainDisguiseDisplay(ServerLevel level) {
        if (disguise == null) return;
        if (displayCheckDelay-- > 0) return;
        displayCheckDelay = 40;

        if (displayUuid != null && level.getEntityInAnyDimension(displayUuid) instanceof Display.BlockDisplay) return;

        List<Display.BlockDisplay> existing = level.getEntitiesOfClass(
                Display.BlockDisplay.class,
                new AABB(worldPosition).inflate(0.25),
                display -> display.entityTags().contains(displayTag()));
        if (!existing.isEmpty()) {
            displayUuid = existing.getFirst().getUUID();
            for (int i = 1; i < existing.size(); i++) existing.get(i).discard();
            return;
        }
        spawnDisplay(level);
    }

    private void spawnDisplay(ServerLevel level) {
        if (disguise == null) return;
        Display.BlockDisplay display = new Display.BlockDisplay(net.minecraft.world.entity.EntityTypes.BLOCK_DISPLAY, level);
        ((BlockDisplayAccessor) (Object) display).playerHopper$setBlockState(disguise);
        display.setPos(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ());
        display.setNoGravity(true);
        display.addTag(displayTag());
        if (level.addFreshEntity(display)) {
            displayUuid = display.getUUID();
        }
    }

    private void removeDisplay(ServerLevel level) {
        if (displayUuid != null) {
            if (level.getEntityInAnyDimension(displayUuid) instanceof Display.BlockDisplay display) display.discard();
            displayUuid = null;
        }
        for (Display.BlockDisplay display : level.getEntitiesOfClass(
                Display.BlockDisplay.class,
                new AABB(worldPosition).inflate(0.25),
                candidate -> candidate.entityTags().contains(displayTag()))) {
            display.discard();
        }
    }

    private String displayTag() {
        return "player_hopper_disguise_" + worldPosition.asLong();
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        net.minecraft.world.ContainerHelper.loadAllItems(input, items);
        disguise = input.read("Disguise", BlockState.CODEC).orElse(null);
        String uuid = input.getStringOr("DisplayUuid", "");
        try {
            displayUuid = uuid.isEmpty() ? null : UUID.fromString(uuid);
        } catch (IllegalArgumentException ignored) {
            displayUuid = null;
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        net.minecraft.world.ContainerHelper.saveAllItems(output, items);
        if (disguise != null) output.store("Disguise", BlockState.CODEC, disguise);
        if (displayUuid != null) output.putString("DisplayUuid", displayUuid.toString());
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel serverLevel) {
            removeDisplay(serverLevel);
            Containers.dropContents(level, pos, this);
        }
    }

    @Override
    protected Component getDefaultName() {
        return DEFAULT_NAME;
    }

    @Override
    protected NonNullList<ItemStack> getItems() {
        return items;
    }

    @Override
    protected void setItems(NonNullList<ItemStack> items) {
        this.items = items;
    }

    @Override
    public int getContainerSize() {
        return 5;
    }

    @Override
    protected AbstractContainerMenu createMenu(int containerId, Inventory inventory) {
        return new HopperMenu(containerId, inventory, this);
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return ALL_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction direction) {
        return true;
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction direction) {
        return true;
    }
}
