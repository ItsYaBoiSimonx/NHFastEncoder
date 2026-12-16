package com.nhfastencoder;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;

/**
 * Client-only addon. acceptableRemoteVersions = "*" lets you join servers that don't have it.
 */
@Mod(
    modid = NHFastEncoder.MODID,
    name = "NHFastEncoder",
    version = Tags.VERSION,
    acceptedMinecraftVersions = "[1.7.10]",
    acceptableRemoteVersions = "*",
    dependencies = "required-after:NotEnoughItems;required-after:appliedenergistics2;required-after:neenergistics")
public class NHFastEncoder {

    public static final String MODID = "nhfastencoder";
    public static final Logger LOG = LogManager.getLogger(MODID);

    @SidedProxy(clientSide = "com.nhfastencoder.ClientProxy", serverSide = "com.nhfastencoder.CommonProxy")
    public static CommonProxy proxy;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        proxy.preInit(event);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        proxy.init(event);
    }
}
