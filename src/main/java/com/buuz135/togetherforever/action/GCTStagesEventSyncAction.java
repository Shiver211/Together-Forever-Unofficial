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
package com.buuz135.togetherforever.action;

import com.buuz135.togetherforever.action.recovery.GCTStageOfflineRecovery;
import com.buuz135.togetherforever.api.IPlayerInformation;
import com.buuz135.togetherforever.api.ITogetherTeam;
import com.buuz135.togetherforever.api.TogetherForeverAPI;
import com.buuz135.togetherforever.api.action.EventSyncAction;
import com.buuz135.togetherforever.api.annotation.SyncAction;
import com.buuz135.togetherforever.config.TogetherForeverConfig;
import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.SetMultimap;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@SyncAction(id = "gctstages_event_sync", dependencies = {"gctstages"})
public class GCTStagesEventSyncAction extends EventSyncAction<PlayerEvent, GCTStageOfflineRecovery> implements IServerStoppable {

    private static final ThreadLocal<Integer> SYNC_DEPTH = ThreadLocal.withInitial(() -> 0);

    private final SetMultimap<UUID, String> stageUnlocks;

    public GCTStagesEventSyncAction() {
        super(GCTStagesBridge.requireAddEventClass(), GCTStageOfflineRecovery.class);
        this.stageUnlocks = LinkedHashMultimap.create();
    }

    private static boolean isSyncing() {
        return SYNC_DEPTH.get() > 0;
    }

    private static void runSuppressed(Runnable action) {
        int depth = SYNC_DEPTH.get();
        SYNC_DEPTH.set(depth + 1);
        try {
            action.run();
        } finally {
            if (depth == 0) {
                SYNC_DEPTH.remove();
            } else {
                SYNC_DEPTH.set(depth);
            }
        }
    }

    @Override
    public NBTTagCompound transformEventToNBT(PlayerEvent event) {
        NBTTagCompound compound = new NBTTagCompound();
        String stage = GCTStagesBridge.getStageName(event);
        if (stage != null) {
            compound.setString("Stage", stage);
        }
        return compound;
    }

    public static void unlockPlayerStage(EntityPlayerMP playerMP, String stage) {
        if (playerMP == null || stage == null || stage.isEmpty()) return;
        if (!GCTStagesBridge.hasStage(playerMP, stage)) {
            MinecraftServer server = playerMP.getServer();
            if (server != null) {
                runSuppressed(() -> GCTStagesBridge.addStage(playerMP, stage));
            }
        }
    }

    public static void unlockPlayerStages(EntityPlayerMP playerMP, Collection<String> stages) {
        if (playerMP == null || stages == null || stages.isEmpty()) return;
        MinecraftServer server = playerMP.getServer();
        if (server == null) return;
        List<String> missing = new ArrayList<>();
        for (String stage : stages) {
            if (stage != null && !stage.isEmpty() && !GCTStagesBridge.hasStage(playerMP, stage)) {
                missing.add(stage);
            }
        }
        if (!missing.isEmpty()) {
            runSuppressed(() -> GCTStagesBridge.addStages(playerMP, missing));
        }
    }

    @Override
    public List<IPlayerInformation> triggerSync(PlayerEvent object, ITogetherTeam togetherTeam) {
        List<IPlayerInformation> playerInformations = new ArrayList<>();
        if (isSyncing() || !TogetherForeverConfig.gamestagesSync || !GCTStagesBridge.isAvailable()) return playerInformations;
        String stage = GCTStagesBridge.getStageName(object);
        if (stage == null || stage.isEmpty()) return playerInformations;
        UUID sourceId = object.getEntityPlayer() != null ? object.getEntityPlayer().getUniqueID() : null;
        for (IPlayerInformation information : togetherTeam.getPlayers()) {
            if (sourceId != null && sourceId.equals(information.getUUID())) {
                continue;
            }
            EntityPlayerMP playerMP = information.getPlayer();
            if (playerMP == null) {
                playerInformations.add(information);
            } else if (!GCTStagesBridge.hasStage(playerMP, stage)) {
                stageUnlocks.put(playerMP.getUniqueID(), stage);
            }
        }
        return playerInformations;
    }

    @Override
    public void syncJoinPlayer(IPlayerInformation toBeSynced, IPlayerInformation teamMember) {
        if (!TogetherForeverConfig.gamestagesSync || !GCTStagesBridge.isAvailable()) return;
        EntityPlayerMP target = toBeSynced.getPlayer();
        EntityPlayerMP source = teamMember.getPlayer();
        if (target != null && source != null) {
            unlockPlayerStages(target, GCTStagesBridge.getStages(source));
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || stageUnlocks.isEmpty()) return;
        Map<UUID, List<String>> snapshot = new LinkedHashMap<>();
        for (UUID playerId : stageUnlocks.keySet()) {
            snapshot.put(playerId, new ArrayList<>(stageUnlocks.get(playerId)));
        }
        stageUnlocks.clear();
        for (Map.Entry<UUID, List<String>> entry : snapshot.entrySet()) {
            EntityPlayerMP playerMP = TogetherForeverAPI.getInstance().getPlayer(entry.getKey());
            if (playerMP != null) {
                unlockPlayerStages(playerMP, entry.getValue());
            }
        }
    }

    @Override
    public void onServerStopping() {
        stageUnlocks.clear();
    }
}
