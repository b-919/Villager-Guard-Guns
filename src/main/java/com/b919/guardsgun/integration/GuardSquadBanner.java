package com.b919.guardsgun.integration;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import tallestegg.guardvillagers.entities.Guard;

public final class GuardSquadBanner {
    private static final String SAVED_HEAD_TAG = "guardsgun:saved_leader_head";
    private static final String LEADER_BANNER_TAG = "guardsgun:leader_banner";

    private GuardSquadBanner() {
    }

    public static void apply(Guard guard) {
        CompoundTag data = guard.getPersistentData();
        if (data.getBoolean(LEADER_BANNER_TAG)) {
            return;
        }
        ItemStack current = guard.getItemBySlot(EquipmentSlot.HEAD);
        data.put(SAVED_HEAD_TAG, current.save(new CompoundTag()));
        guard.setItemSlot(EquipmentSlot.HEAD, createBanner());
        data.putBoolean(LEADER_BANNER_TAG, true);
    }

    public static void clear(Guard guard) {
        CompoundTag data = guard.getPersistentData();
        if (!data.getBoolean(LEADER_BANNER_TAG)) {
            return;
        }
        ItemStack saved = data.contains(SAVED_HEAD_TAG)
                ? ItemStack.of(data.getCompound(SAVED_HEAD_TAG))
                : ItemStack.EMPTY;
        guard.setItemSlot(EquipmentSlot.HEAD, saved);
        data.remove(SAVED_HEAD_TAG);
        data.putBoolean(LEADER_BANNER_TAG, false);
    }

    public static boolean isLeader(Guard guard) {
        return guard.getPersistentData().getBoolean(LEADER_BANNER_TAG);
    }

    public static ItemStack getSavedHead(Guard guard) {
        CompoundTag data = guard.getPersistentData();
        return data.contains(SAVED_HEAD_TAG)
                ? ItemStack.of(data.getCompound(SAVED_HEAD_TAG))
                : ItemStack.EMPTY;
    }

    public static ItemStack createBanner() {
        return new ItemStack(Items.BROWN_BANNER);
    }
}
