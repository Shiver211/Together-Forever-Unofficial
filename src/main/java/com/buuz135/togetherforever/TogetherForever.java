/*
 * This file is part of Hot or Not.
 *
 * Copyright 2018, Buuz135
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of
 * this software and associated documentation files (the "Software"), to deal in the
 * Software without restriction, including without limitation the rights to use, copy,
 * modify, merge, publish, distribute, sublicense, and/or sell copies of the Software,
 * and to permit persons to whom the Software is furnished to do so, subject to the
 * following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies
 * or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED,
 * INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR
 * PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE
 * FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE,
 * ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package com.buuz135.togetherforever;

import com.buuz135.togetherforever.action.IServerStoppable;
import com.buuz135.togetherforever.action.recovery.AbstractOfflineRecovery;
import com.buuz135.togetherforever.api.*;
import com.buuz135.togetherforever.api.annotation.PlayerInformation;
import com.buuz135.togetherforever.api.annotation.SyncAction;
import com.buuz135.togetherforever.api.command.TogetherForeverCommand;
import com.buuz135.togetherforever.api.data.DataManager;
import com.buuz135.togetherforever.api.data.DefaultPlayerInformation;
import com.buuz135.togetherforever.api.data.TogetherRegistries;
import com.buuz135.togetherforever.command.*;
import com.buuz135.togetherforever.config.TogetherForeverConfig;
import com.buuz135.togetherforever.utils.AnnotationHelper;
import com.feed_the_beast.ftblib.events.team.ForgeTeamPlayerJoinedEvent;
import com.feed_the_beast.ftblib.lib.data.ForgePlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.Style;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.discovery.ASMDataTable;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPostInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.event.FMLServerStoppingEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;


@Mod(
        modid = TogetherForever.MOD_ID,
        name = TogetherForever.MOD_NAME,
        version = TogetherForever.VERSION,
        dependencies = "required:forge@[14.23.1.2560,);required-after:ftblib;required-after:ftbutilities;after:gamestages@[2.0.90,);after:gctstages;after:reskillable@[1.9.1,);"
)
public class TogetherForever {

    public static final String MOD_ID = "togetherforever";
    public static final String MOD_NAME = "TogetherForever";
    public static final String VERSION = "1.0.2";

    public static Logger LOGGER;

    //Add a command to force sync players
    //Sync other player stuff when player joins
    /**
     * This is the instance of your mod as created by Forge. It will never be null.
     */
    @Mod.Instance(MOD_ID)
    public static TogetherForever INSTANCE;
    public static HashMap<String, Long> joinedPlayers = new HashMap<>();

    /**
     * This is the first initialization event. Register tile entities here.
     * The registry events below will have fired prior to entry to this method.
     */
    @Mod.EventHandler
    public void preinit(FMLPreInitializationEvent event) {
        LOGGER = event.getModLog();
        registerPlayerInformations(event.getAsmData());
        registerSyncActions(event.getAsmData());
        MinecraftForge.EVENT_BUS.register(this);
    }

    /**
     * This is the second initialization event. Register custom recipes
     */
    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {

    }

    /**
     * This is the final initialization event. Register actions from other mods here
     */
    @Mod.EventHandler
    public void postinit(FMLPostInitializationEvent event) {

    }

    @Mod.EventHandler
    public void serverLoad(FMLServerStartingEvent event) {
        TogetherForeverCommand command = new TogetherForeverCommand(Arrays.asList(new HelpCommand(), new ForceSyncCommand()));
        event.registerServerCommand(command);
        event.registerServerCommand(new TogetherForeverDebug());
    }

    @Mod.EventHandler
    public void serverStopping(FMLServerStoppingEvent event) {
        joinedPlayers.clear();
        for (ISyncAction<?, ? extends IOfflineSyncRecovery> action : TogetherRegistries.getSyncActions()) {
            if (action instanceof IServerStoppable) {
                ((IServerStoppable) action).onServerStopping();
            }
        }
    }

    @SubscribeEvent
    public void playerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.player instanceof EntityPlayerMP)) return;
        EntityPlayerMP playerMP = (EntityPlayerMP) event.player;
        ITogetherTeam team = TogetherForeverAPI.getInstance().getPlayerTeam(playerMP.getUniqueID());
        if (team == null || team.getPlayers().size() <= 1) return;
        if (!hasPendingOfflineRecovery(playerMP)) return;
        joinedPlayers.put(playerMP.getName(), System.currentTimeMillis());
        if (TogetherForeverConfig.syncDataSecondsDelay > 0)
            playerMP.sendMessage(new TextComponentTranslation("togetherforever.sync.delayed", TogetherForeverConfig.syncDataSecondsDelay)
                    .setStyle(new Style().setColor(TextFormatting.GOLD)));
    }

    private boolean hasPendingOfflineRecovery(EntityPlayerMP playerMP) {
        DataManager manager = TogetherForeverAPI.getInstance().getDataManager(playerMP.world);
        if (manager == null) return false;
        for (IOfflineSyncRecovery recovery : manager.getRecoveries()) {
            if (recovery instanceof AbstractOfflineRecovery) {
                if (((AbstractOfflineRecovery) recovery).hasRecoveryFor(playerMP.getUniqueID())) {
                    return true;
                }
            } else {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || joinedPlayers.isEmpty()) return;
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server == null) return;
        List<String> remove = new ArrayList<>();
        for (String name : joinedPlayers.keySet()) {
            if (System.currentTimeMillis() - joinedPlayers.get(name) >= TogetherForeverConfig.syncDataSecondsDelay * 1000L) {
                remove.add(name);
                EntityPlayerMP playerMP = server.getPlayerList().getPlayerByUsername(name);
                if (playerMP != null) {
                    playerMP.sendMessage(new TextComponentTranslation("togetherforever.sync.now")
                            .setStyle(new Style().setColor(TextFormatting.GOLD)));
                    DefaultPlayerInformation information = DefaultPlayerInformation.createInformation(playerMP);
                    DataManager manager = TogetherForeverAPI.getInstance().getDataManager(playerMP.world);
                    if (manager != null) {
                        for (IOfflineSyncRecovery recovery : manager.getRecoveries()) {
                            recovery.recoverMissingPlayer(information);
                        }
                        manager.markDirty();
                    }
                }
            }
        }
        for (String s : remove) {
            joinedPlayers.remove(s);
        }
    }

    /**
     * When a player joins a FTB team, sync everything the rest of the (online) team members
     * have into the joining player. This replaces the sync that the old invite system did on accept.
     */
    @SubscribeEvent
    public void onTeamPlayerJoined(ForgeTeamPlayerJoinedEvent event) {
        ForgePlayer joined = event.getPlayer();
        EntityPlayerMP joinedMP = joined.getPlayer();
        if (joinedMP == null) return;
        ITogetherTeam team = TogetherForeverAPI.getInstance().getPlayerTeam(joined.getId());
        if (team == null || team.getPlayers().size() <= 1) return;
        DefaultPlayerInformation joinedInfo = DefaultPlayerInformation.createInformation(joinedMP);
        for (IPlayerInformation member : team.getPlayers()) {
            if (member.getUUID().equals(joined.getId())) continue;
            if (member.getPlayer() == null) continue;
            for (ISyncAction<?, ? extends IOfflineSyncRecovery> action : TogetherRegistries.getSyncActions()) {
                action.syncJoinPlayer(joinedInfo, member);
            }
        }
    }

    private void registerSyncActions(ASMDataTable data) {
        for (ASMDataTable.ASMData asmData : data.getAll(SyncAction.class.getCanonicalName())) {
            if (!areAsmDependenciesLoaded(asmData)) continue;
            try {
                Class<?> aClass = Class.forName(asmData.getClassName());
                if (ISyncAction.class.isAssignableFrom(aClass)) {
                    SyncAction syncAction = aClass.getAnnotation(SyncAction.class);
                    if (syncAction != null && (syncAction.dependencies().length == 0 || areDependenciesLoaded(syncAction.dependencies()))) {
                        Object object = aClass.newInstance();
                        TogetherRegistries.registerSyncAction(syncAction.id(), (ISyncAction<?, ? extends IOfflineSyncRecovery>) object);
                    }
                }
            } catch (Throwable t) {
                LOGGER.error("Failed to load or register SyncAction class " + asmData.getClassName(), t);
            }
        }
    }

    private boolean areAsmDependenciesLoaded(ASMDataTable.ASMData asmData) {
        Object depsObj = asmData.getAnnotationInfo().get("dependencies");
        if (depsObj instanceof List<?>) {
            for (Object dep : (List<?>) depsObj) {
                if (dep instanceof String && !Loader.isModLoaded((String) dep)) {
                    return false;
                }
            }
        } else if (depsObj instanceof String[]) {
            return areDependenciesLoaded((String[]) depsObj);
        }
        return true;
    }

    private void registerPlayerInformations(ASMDataTable data) {
        for (Class aClass : AnnotationHelper.getAnnotatedClasses(data, PlayerInformation.class)) {
            if (IPlayerInformation.class.isAssignableFrom(aClass)) {
                PlayerInformation playerInformation = (PlayerInformation) aClass.getAnnotation(PlayerInformation.class);
                TogetherRegistries.registerPlayerInformation(playerInformation.id(), aClass);
            }
        }
    }

    private boolean areDependenciesLoaded(String[] deps) {
        for (String dep : deps) {
            if (!Loader.isModLoaded(dep)) return false;
        }
        return true;
    }
}
