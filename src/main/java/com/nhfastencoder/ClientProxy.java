package com.nhfastencoder;

import java.io.File;

import net.minecraftforge.common.MinecraftForge;

import com.nhfastencoder.client.ClientEvents;
import com.nhfastencoder.client.ModConfig;
import com.nhfastencoder.client.ModData;

import codechicken.nei.guihook.GuiContainerManager;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;

public class ClientProxy extends CommonProxy {

    @Override
    public void preInit(FMLPreInitializationEvent event) {
        File dir = event.getModConfigurationDirectory();
        // This mod was called Batch Patterns up to 0.2.0: keep its settings, queue and bindings.
        moveOld(new File(dir, "batchpatterns.cfg"), new File(dir, "nhfastencoder.cfg"));
        moveOld(new File(dir, "batchpatterns-data.dat"), new File(dir, "nhfastencoder-data.dat"));
        ModConfig.load(new File(dir, "nhfastencoder.cfg"));
        ModData.init(dir);
    }

    private static void moveOld(File old, File now) {
        if (old.exists() && !now.exists() && !old.renameTo(now)) {
            NHFastEncoder.LOG.warn("Could not move {} to {}", old, now);
        }
    }

    @Override
    public void init(FMLInitializationEvent event) {
        ClientEvents events = new ClientEvents();
        ClientEvents.registerKeys();
        MinecraftForge.EVENT_BUS.register(events);
        FMLCommonHandler.instance()
            .bus()
            .register(events);
        GuiContainerManager.addInputHandler(events);
    }
}
