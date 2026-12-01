package com.b919.guardsgun.integration;

import com.b919.guardsgun.Config;
import com.b919.guardsgun.WeaponEntry;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.resource.index.CommonGunIndex;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import tallestegg.guardvillagers.entities.Guard;

import java.util.Optional;

public final class GuardGunEquipment {
    private GuardGunEquipment() {
    }

    public static boolean equipGuard(Guard guard, RandomSource random) {
        if (!Config.enableGuns) {
            return false;
        }

        WeaponEntry weapon = pickWeightedWeapon(random);
        if (weapon == null) {
            return false;
        }

        Optional<CommonGunIndex> index = TimelessAPI.getCommonGunIndex(weapon.id());
        if (index.isEmpty()) {
            return false;
        }

        int magazineSize = index.get().getGunData().getAmmoAmount();
        ResourceLocation ammoId = index.get().getGunData().getAmmoId();

        ItemStack gun = GunItemBuilder.create()
                .setId(weapon.id())
                .setAmmoCount(magazineSize)
                .build();
        if (gun.isEmpty() || IGun.getIGunOrNull(gun) == null) {
            return false;
        }

        forceRightHanded(guard);
        guard.setItemSlot(EquipmentSlot.MAINHAND, gun);
        GuardGunCombat.updateFollowRange(guard);

        if (ammoId != null) {
            ItemStack box = GuardGunAmmo.createAmmoBox(ammoId);
            if (!box.isEmpty()) {
                GuardGunAmmo.setAmmoBox(guard, box);
            }
        }

        return true;
    }

    /**
     * TaCZ only renders a gun held in the third-person right hand; a left-handed mob renders
     * its main-hand item on the left arm, where TaCZ deliberately draws no gun (that arm is
     * reserved for hiding offhand guns). Vanilla makes 5% of every mob spawn left-handed, so
     * those guards would shoot with an invisible gun. Guards always carry guns in the right hand.
     */
    public static void forceRightHanded(Guard guard) {
        if (guard.isLeftHanded()) {
            guard.setLeftHanded(false);
        }
    }

    private static WeaponEntry pickWeightedWeapon(RandomSource random) {
        if (Config.weaponPool.isEmpty()) {
            return null;
        }
        int total = 0;
        for (WeaponEntry entry : Config.weaponPool) {
            total += Math.max(entry.weight(), 0);
        }
        if (total <= 0) {
            return null;
        }
        int roll = random.nextInt(total);
        int cursor = 0;
        for (WeaponEntry entry : Config.weaponPool) {
            cursor += Math.max(entry.weight(), 0);
            if (roll < cursor) {
                return entry;
            }
        }
        return Config.weaponPool.get(Config.weaponPool.size() - 1);
    }
}
