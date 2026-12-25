package com.nhfastencoder.client;

import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig.Type;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLPaths;

public final class ClientSetup {

    private ClientSetup() {}

    public static void init() {
        ModLoadingContext.get()
            .registerConfig(Type.CLIENT, Settings.SPEC);
        FMLJavaModLoadingContext.get()
            .getModEventBus()
            .addListener((RegisterKeyMappingsEvent e) -> {
                e.register(ClientEvents.PICK);
                e.register(ClientEvents.BIND);
            });
        ModData.init(
            FMLPaths.CONFIGDIR.get()
                .toFile());
        MinecraftForge.EVENT_BUS.register(new ClientEvents());
    }
}
