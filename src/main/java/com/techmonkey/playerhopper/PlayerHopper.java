package com.techmonkey.playerhopper;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class PlayerHopper implements ModInitializer {
    public static final String MOD_ID = "player_hopper";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static final Identifier BLOCK_ID = id("player_hopper");
    private static final ResourceKey<Block> BLOCK_KEY = ResourceKey.create(Registries.BLOCK, BLOCK_ID);
    private static final ResourceKey<Item> ITEM_KEY = ResourceKey.create(Registries.ITEM, BLOCK_ID);

    public static final PlayerHopperBlock BLOCK = Registry.register(
            BuiltInRegistries.BLOCK,
            BLOCK_KEY,
            new PlayerHopperBlock(BlockBehaviour.Properties.of()
                    .setId(BLOCK_KEY)
                    .mapColor(MapColor.METAL)
                    .strength(3.0F, 4.8F)
                    .sound(BlockSoundSets.METAL)
                    .requiresCorrectToolForDrops()
                    .noOcclusion())
    );

    public static final BlockItem ITEM = Registry.register(
            BuiltInRegistries.ITEM,
            ITEM_KEY,
            new BlockItem(BLOCK, new Item.Properties().setId(ITEM_KEY).useBlockDescriptionPrefix())
    );

    public static final BlockEntityType<PlayerHopperBlockEntity> BLOCK_ENTITY = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            BLOCK_ID,
            FabricBlockEntityTypeBuilder.create(PlayerHopperBlockEntity::new, BLOCK).build()
    );

    @Override
    public void onInitialize() {
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.REDSTONE_BLOCKS)
                .register(output -> output.accept(ITEM));
        UseBlockCallback.EVENT.register((player, level, hand, hitResult) -> {
            if (hand != net.minecraft.world.InteractionHand.MAIN_HAND
                    || !player.isShiftKeyDown()
                    || player.getMainHandItem().getItem() != Items.BRUSH
                    || level.getBlockState(hitResult.getBlockPos()).getBlock() != BLOCK) {
                return net.minecraft.world.InteractionResult.PASS;
            }

            ItemStack offhandStack = player.getOffhandItem();
            if (offhandStack.getItem() instanceof BlockItem blockItem) {
                if (!level.isClientSide()
                        && level.getBlockEntity(hitResult.getBlockPos()) instanceof PlayerHopperBlockEntity hopper) {
                    hopper.setDisguise(blockItem.getBlock().defaultBlockState());
                }
                return net.minecraft.world.InteractionResult.SUCCESS;
            }

            if (offhandStack.isEmpty()) {
                if (!level.isClientSide()
                        && level.getBlockEntity(hitResult.getBlockPos()) instanceof PlayerHopperBlockEntity hopper) {
                    hopper.clearDisguise();
                }
                return net.minecraft.world.InteractionResult.SUCCESS;
            }

            return net.minecraft.world.InteractionResult.PASS;
        });
        LOGGER.info("Player Hopper initialized");
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
