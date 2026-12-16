package com.batchpatterns;

import java.io.File;

import net.minecraftforge.common.MinecraftForge;

import com.batchpatterns.client.BPConfig;
import com.batchpatterns.client.BPData;
import com.batchpatterns.client.ClientEvents;

import codechicken.nei.guihook.GuiContainerManager;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;

public class ClientProxy extends CommonProxy {

    @Override
    public void preInit(FMLPreInitializationEvent event) {
        File dir = event.getModConfigurationDirectory();
        BPConfig.load(new File(dir, "batchpatterns.cfg"));
        BPData.init(dir);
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
