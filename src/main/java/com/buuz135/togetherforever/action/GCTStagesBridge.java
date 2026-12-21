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

import com.buuz135.togetherforever.api.TogetherForeverAPI;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Collections;
import java.util.Set;

/**
 * Reflection bridge for GCT Stages ({@code gctstages}, {@code com.smd.gctstages.*}).
 * Avoids a compile-time jar dependency while resolving mod methods once at initialization.
 */
public final class GCTStagesBridge {

    private static final String STAGES_CLASS_NAME = "com.smd.gctstages.Stages";
    private static final String EVENT_CLASS_NAME = "com.smd.gctstages.event.GameStageEvent";
    private static final String ADD_EVENT_CLASS_NAME = "com.smd.gctstages.event.GameStageEvent$Add";

    private static Class<? extends PlayerEvent> addEventClass;
    private static Method getStageNameMethod;
    private static Method getStagesMethod;
    private static Method hasStageMethod;
    private static Method addStageMethod;
    private static Method updateStagesMethod;
    private static volatile boolean initialized;
    private static volatile boolean available;

    private GCTStagesBridge() {
    }

    private static void ensureInitialized() {
        if (!initialized) {
            init();
        }
    }

    @SuppressWarnings("unchecked")
    private static synchronized void init() {
        if (initialized) return;
        try {
            Class<?> stagesClass = Class.forName(STAGES_CLASS_NAME);
            Class<?> eventClass = Class.forName(EVENT_CLASS_NAME);
            Class<?> rawAddEventClass = Class.forName(ADD_EVENT_CLASS_NAME);
            if (!PlayerEvent.class.isAssignableFrom(rawAddEventClass)) {
                TogetherForeverAPI.LOGGER.error("GCT Stages Add event does not extend PlayerEvent: {}", rawAddEventClass.getName());
                return;
            }
            addEventClass = (Class<? extends PlayerEvent>) rawAddEventClass;
            getStageNameMethod = eventClass.getMethod("getStageName");
            getStagesMethod = stagesClass.getMethod("get", EntityPlayer.class);
            hasStageMethod = stagesClass.getMethod("has", EntityPlayer.class, String.class);
            addStageMethod = stagesClass.getMethod("add", EntityPlayer.class, String.class);
            updateStagesMethod = stagesClass.getMethod("update", EntityPlayer.class, Collection.class, boolean.class);
            available = true;
        } catch (ReflectiveOperationException e) {
            TogetherForeverAPI.LOGGER.error("Failed to initialize GCT Stages integration bridge", e);
        } finally {
            // Write volatile flag last so all resolved Method/Class fields are safely published.
            initialized = true;
        }
    }

    public static boolean isAvailable() {
        ensureInitialized();
        return available;
    }

    @SuppressWarnings("unchecked")
    public static Class<PlayerEvent> requireAddEventClass() {
        ensureInitialized();
        if (!available || addEventClass == null) {
            throw new IllegalStateException("GCT Stages bridge is not available");
        }
        return (Class<PlayerEvent>) addEventClass;
    }

    @Nullable
    public static String getStageName(PlayerEvent event) {
        if (!isAvailable() || event == null) return null;
        try {
            return (String) getStageNameMethod.invoke(event);
        } catch (ReflectiveOperationException e) {
            TogetherForeverAPI.LOGGER.error("Failed to read stage name from GCT Stages event", e);
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    public static Set<String> getStages(EntityPlayer player) {
        if (!isAvailable() || player == null) return Collections.emptySet();
        try {
            Object result = getStagesMethod.invoke(null, player);
            return result instanceof Set ? (Set<String>) result : Collections.emptySet();
        } catch (ReflectiveOperationException e) {
            TogetherForeverAPI.LOGGER.error("Failed to query player stages from GCT Stages", e);
            return Collections.emptySet();
        }
    }

    public static boolean hasStage(EntityPlayer player, String stage) {
        if (!isAvailable() || player == null || stage == null) return false;
        try {
            return Boolean.TRUE.equals(hasStageMethod.invoke(null, player, stage));
        } catch (ReflectiveOperationException e) {
            TogetherForeverAPI.LOGGER.error("Failed to check stage '{}' via GCT Stages", stage, e);
            return false;
        }
    }

    public static void addStage(EntityPlayer player, String stage) {
        if (!isAvailable() || player == null || stage == null || stage.isEmpty()) return;
        try {
            addStageMethod.invoke(null, player, stage);
        } catch (ReflectiveOperationException e) {
            TogetherForeverAPI.LOGGER.error("Failed to add stage '{}' via GCT Stages", stage, e);
        }
    }

    public static void addStages(EntityPlayer player, Collection<String> stages) {
        if (!isAvailable() || player == null || stages == null || stages.isEmpty()) return;
        try {
            updateStagesMethod.invoke(null, player, stages, Boolean.TRUE);
        } catch (ReflectiveOperationException e) {
            TogetherForeverAPI.LOGGER.error("Failed to batch-add stages via GCT Stages", e);
        }
    }
}
