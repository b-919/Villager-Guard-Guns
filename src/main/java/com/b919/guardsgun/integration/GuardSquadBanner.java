package com.b919.guardsgun.integration;

import com.b919.guardsgun.Guardsgun;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import tallestegg.guardvillagers.common.entities.Guard;

public final class GuardSquadBanner {
    private GuardSquadBanner() {
    }

    public static void apply(Guard guard) {
        if (guard.getData(Guardsgun.LEADER_BANNER.get())) {
            return;
        }
        ItemStack current = guard.getItemBySlot(EquipmentSlot.HEAD);
        guard.setData(Guardsgun.SAVED_LEADER_HEAD.get(), current.copy());
        guard.setItemSlot(EquipmentSlot.HEAD, createBanner());
        guard.setData(Guardsgun.LEADER_BANNER.get(), true);
    }

    public static void clear(Guard guard) {
        if (!guard.getData(Guardsgun.LEADER_BANNER.get())) {
            return;
        }
        ItemStack saved = guard.getData(Guardsgun.SAVED_LEADER_HEAD.get());
        guard.setItemSlot(EquipmentSlot.HEAD, saved.isEmpty() ? ItemStack.EMPTY : saved.copy());
        guard.setData(Guardsgun.SAVED_LEADER_HEAD.get(), ItemStack.EMPTY);
        guard.setData(Guardsgun.LEADER_BANNER.get(), false);
    }

    public static ItemStack createBanner() {
        return new ItemStack(Items.BROWN_BANNER);
    }
}
