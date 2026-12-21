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
package com.buuz135.togetherforever.action.recovery;

import com.buuz135.togetherforever.api.IOfflineSyncRecovery;
import com.buuz135.togetherforever.api.IPlayerInformation;
import com.buuz135.togetherforever.api.data.TogetherRegistries;
import com.google.common.collect.ArrayListMultimap;
import com.google.common.collect.ListMultimap;
import net.minecraft.nbt.NBTTagCompound;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public abstract class AbstractOfflineRecovery implements IOfflineSyncRecovery {
    protected ListMultimap<IPlayerInformation, NBTTagCompound> offlineRecoveries;

    public AbstractOfflineRecovery() {
        this.offlineRecoveries = ArrayListMultimap.create();
    }

    @Override
    public void storeMissingPlayers(List<IPlayerInformation> playersInformation, NBTTagCompound store) {
        for (IPlayerInformation playerInformation : playersInformation) {
            storeMissingPlayer(playerInformation, store);
        }
    }

    @Override
    public void storeMissingPlayer(IPlayerInformation playerInformation, NBTTagCompound store) {
        if (playerInformation == null || playerInformation.getUUID() == null || store == null) return;
        UUID targetUuid = playerInformation.getUUID();
        for (Map.Entry<IPlayerInformation, NBTTagCompound> entry : offlineRecoveries.entries()) {
            if (targetUuid.equals(entry.getKey().getUUID()) && store.equals(entry.getValue())) {
                return;
            }
        }
        offlineRecoveries.put(playerInformation, store.copy());
    }

    public boolean hasRecoveryFor(UUID uuid) {
        if (uuid == null) return false;
        for (IPlayerInformation info : offlineRecoveries.keySet()) {
            if (uuid.equals(info.getUUID())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public NBTTagCompound writeToNBT() {
        NBTTagCompound tagCompound = new NBTTagCompound();
        Map<UUID, IPlayerInformation> representativeByUuid = new LinkedHashMap<>();
        Map<UUID, List<NBTTagCompound>> entriesByUuid = new LinkedHashMap<>();
        for (Map.Entry<IPlayerInformation, NBTTagCompound> entry : offlineRecoveries.entries()) {
            IPlayerInformation info = entry.getKey();
            if (info == null || info.getUUID() == null || entry.getValue() == null) continue;
            UUID uuid = info.getUUID();
            representativeByUuid.putIfAbsent(uuid, info);
            entriesByUuid.computeIfAbsent(uuid, ignored -> new ArrayList<>()).add(entry.getValue());
        }
        for (Map.Entry<UUID, List<NBTTagCompound>> grouped : entriesByUuid.entrySet()) {
            IPlayerInformation playerInformation = representativeByUuid.get(grouped.getKey());
            String playerId = TogetherRegistries.getPlayerInformationID(playerInformation.getClass());
            if (playerId == null) continue;
            NBTTagCompound recovery = new NBTTagCompound();
            recovery.setTag("ID", playerInformation.getNBTTag());
            recovery.setString("PlayerID", playerId);
            int id = 0;
            for (NBTTagCompound compound : grouped.getValue()) {
                recovery.setTag(Integer.toString(id), compound);
                ++id;
            }
            tagCompound.setTag(grouped.getKey().toString(), recovery);
        }
        return tagCompound;
    }

    @Override
    public void readFromNBT(NBTTagCompound compound) {
        offlineRecoveries.clear();
        for (String uuid : compound.getKeySet()) {
            NBTTagCompound recovery = compound.getCompoundTag(uuid);
            Class<? extends IPlayerInformation> plClass = TogetherRegistries.getPlayerInformationClass(recovery.getString("PlayerID"));
            if (plClass != null) {
                try {
                    IPlayerInformation info = plClass.newInstance();
                    info.readFromNBT(recovery.getCompoundTag("ID"));
                    for (String id : recovery.getKeySet()) {
                        if (!id.equalsIgnoreCase("ID") && !id.equalsIgnoreCase("PlayerID")) {
                            offlineRecoveries.put(info, recovery.getCompoundTag(id));
                        }
                    }
                } catch (InstantiationException | IllegalAccessException e) {
                    e.printStackTrace();
                }
            }
        }
    }
}