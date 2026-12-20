package com.sfgame;

import com.mojang.logging.LogUtils;
import com.sfgame.command.FullFlagArgumentType;
import com.sfgame.config.SFGameConfig;
import com.sfgame.network.SFGameNetwork;
import com.sfgame.registry.ModEntities;
import com.sfgame.registry.ModItems;
import net.minecraft.commands.synchronization.ArgumentTypeInfo;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.commands.synchronization.SingletonArgumentInfo;
import net.minecraft.core.registries.Registries;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraft.gametest.framework.GameTestRegistry;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import org.slf4j.Logger;

@Mod(SFGame.MOD_ID)
public final class SFGame {
    public static final String MOD_ID = "sfgame";
    public static final Logger LOGGER = LogUtils.getLogger();
    public static final DeferredRegister<ArgumentTypeInfo<?, ?>> COMMAND_ARGUMENT_TYPES =
            DeferredRegister.create(Registries.COMMAND_ARGUMENT_TYPE, MOD_ID);

    static {
        COMMAND_ARGUMENT_TYPES.register("full_flag",
                () -> ArgumentTypeInfos.registerByClass(FullFlagArgumentType.class,
                        SingletonArgumentInfo.contextFree(FullFlagArgumentType::new)));
    }

    public SFGame(FMLJavaModLoadingContext loadingContext) {
        IEventBus modBus = loadingContext.getModEventBus();
        modBus.addListener(this::commonSetup);
        COMMAND_ARGUMENT_TYPES.register(modBus);
        ModEntities.ENTITY_TYPES.register(modBus);
        ModItems.ITEMS.register(modBus);
        loadingContext.registerConfig(ModConfig.Type.SERVER, SFGameConfig.SPEC);
        MinecraftForge.EVENT_BUS.register(this);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            SFGameNetwork.register();
            GameTestRegistry.register(com.sfgame.game.BeaconPlacementGameTest.class);
        });
    }
}
