package com.b919.guardsgun.integration;

import com.b919.guardsgun.Config;
import com.b919.guardsgun.GunType;
import com.b919.guardsgun.SquadRole;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.BulletData;
import com.tacz.guns.resource.pojo.data.gun.ExtraDamage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public record GuardWeaponProfile(
        GunType type,
        SquadRole role,
        int magazineSize,
        double maxRange,
        double preferredMin,
        double preferredMax,
        double forwardWeight,
        double strafeWeight,
        double reloadThreshold
) {
    private static final double DAMAGE_RANGE_FACTOR = 1.25D;
    private static final double HARD_RANGE_FACTOR = 0.5D;
    private static final double MIN_ENGAGE_RANGE = 4.0D;
    private static final double MAX_ENGAGE_RANGE = 80.0D;
    private static final double INFINITE_DISTANCE = 10000.0D;

    public static GuardWeaponProfile forGun(ItemStack gun) {
        IGun iGun = IGun.getIGunOrNull(gun);
        if (iGun == null) {
            return forType(GunType.OTHER, null, 0, 0.0D, Config.defaultRangeMultiplier);
        }
        ResourceLocation gunId = iGun.getGunId(gun);
        CommonGunIndex index = TimelessAPI.getCommonGunIndex(gunId).orElse(null);
        if (index == null) {
            return forType(GunType.OTHER, gunId, 0, 0.0D, rangeMultiplier(gunId, GunType.OTHER));
        }
        GunType type = GunType.fromTaCzType(index.getType());
        int magazineSize = index.getGunData().getAmmoAmount();
        return forType(type, gunId, magazineSize, dataRange(index.getGunData().getBulletData()),
                rangeMultiplier(gunId, type));
    }

    public boolean shouldReload(int currentAmmo) {
        int magazine = Math.max(1, this.magazineSize);
        int threshold = Math.max(1, (int) Math.ceil(magazine * this.reloadThreshold));
        return currentAmmo <= threshold;
    }

    public double dangerDistance() {
        return Math.max(3.0D, this.preferredMin * 0.75D);
    }

    private static GuardWeaponProfile forType(GunType type, ResourceLocation gunId, int magazineSize,
                                              double dataRange, double rangeMultiplier) {
        double roleMax = roleMax(type);
        double max = dataRange > 0.0D ? Math.min(roleMax, dataRange) : roleMax;
        max *= rangeMultiplier;
        max = clamp(max);
        return new GuardWeaponProfile(
                type,
                squadRole(type, gunId),
                Math.max(0, magazineSize),
                max,
                max * minRatio(type),
                max * maxRatio(type),
                forwardWeight(type),
                strafeWeight(type),
                reloadThreshold(type)
        );
    }

    public static SquadRole squadRole(GunType type, ResourceLocation gunId) {
        if (!Config.squadRoles) {
            return SquadRole.LINE;
        }
        if (gunId != null) {
            SquadRole perGun = Config.gunSquadRoleOverrides.get(gunId.toString());
            if (perGun != null) {
                return perGun;
            }
        }
        return Config.squadRoleOverrides.getOrDefault(type.getTaCzName(), defaultRole(type));
    }

    private static SquadRole defaultRole(GunType type) {
        return switch (type) {
            case SHOTGUN, SMG, PISTOL -> SquadRole.VANGUARD;
            case SNIPER, MARKSMAN, RPG -> SquadRole.OVERWATCH;
            case RIFLE, MG, OTHER -> SquadRole.LINE;
        };
    }

    private static double rangeMultiplier(ResourceLocation gunId, GunType type) {
        if (gunId != null) {
            Double perGun = Config.gunRangeOverrides.get(gunId.toString());
            if (perGun != null) {
                return perGun;
            }
        }
        return Config.rangeOverrides.getOrDefault(type.getTaCzName(), Config.defaultRangeMultiplier);
    }

    private static double dataRange(BulletData bullet) {
        if (bullet == null) {
            return 0.0D;
        }
        ExtraDamage extraDamage = bullet.getExtraDamage();
        if (extraDamage != null && extraDamage.getDamageAdjust() != null) {
            for (ExtraDamage.DistanceDamagePair pair : extraDamage.getDamageAdjust()) {
                float distance = pair.getDistance();
                if (distance > 0.0F && distance < INFINITE_DISTANCE) {
                    return distance * DAMAGE_RANGE_FACTOR;
                }
            }
        }
        float life = bullet.getLifeSecond();
        float speed = bullet.getSpeed();
        if (life > 0.0F && speed > 0.0F) {
            return life * speed * HARD_RANGE_FACTOR;
        }
        return 0.0D;
    }

    private static double roleMax(GunType type) {
        return switch (type) {
            case RIFLE -> 40.0D;
            case SMG -> 26.0D;
            case PISTOL -> 24.0D;
            case SNIPER -> 64.0D;
            case SHOTGUN -> 12.0D;
            case MG, RPG -> 48.0D;
            case MARKSMAN -> 56.0D;
            case OTHER -> 32.0D;
        };
    }

    private static double minRatio(GunType type) {
        return switch (type) {
            case RIFLE, OTHER -> 0.40D;
            case SMG, PISTOL, SHOTGUN -> 0.30D;
            case SNIPER -> 0.60D;
            case MG, RPG -> 0.45D;
            case MARKSMAN -> 0.50D;
        };
    }

    private static double maxRatio(GunType type) {
        return switch (type) {
            case RIFLE, RPG -> 0.80D;
            case SMG, PISTOL -> 0.70D;
            case SNIPER -> 0.90D;
            case SHOTGUN, OTHER -> 0.75D;
            case MG, MARKSMAN -> 0.85D;
        };
    }

    private static double forwardWeight(GunType type) {
        return switch (type) {
            case RIFLE -> 0.70D;
            case SMG -> 0.85D;
            case PISTOL -> 0.90D;
            case SNIPER -> 0.45D;
            case SHOTGUN -> 0.80D;
            case MG -> 0.50D;
            case RPG, OTHER -> 0.60D;
            case MARKSMAN -> 0.55D;
        };
    }

    private static double strafeWeight(GunType type) {
        return switch (type) {
            case RIFLE, SMG -> 0.55D;
            case PISTOL -> 0.60D;
            case SNIPER, RPG -> 0.20D;
            case SHOTGUN, OTHER -> 0.35D;
            case MG -> 0.25D;
            case MARKSMAN -> 0.30D;
        };
    }

    private static double reloadThreshold(GunType type) {
        return switch (type) {
            case RIFLE, PISTOL, SMG, OTHER -> 0.25D;
            case SNIPER, SHOTGUN, MARKSMAN -> 0.20D;
            case MG -> 0.35D;
            case RPG -> 0.50D;
        };
    }

    private static double clamp(double value) {
        return Math.clamp(GuardWeaponProfile.MAX_ENGAGE_RANGE, GuardWeaponProfile.MIN_ENGAGE_RANGE, value);
    }
}