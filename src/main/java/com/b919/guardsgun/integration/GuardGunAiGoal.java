package com.b919.guardsgun.integration;

import com.b919.guardsgun.AmmoMode;
import com.b919.guardsgun.Config;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.item.IGun;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import tallestegg.guardvillagers.common.entities.Guard;

import java.util.EnumSet;
import java.util.Objects;
import java.util.UUID;

public class GuardGunAiGoal extends Goal {
    private static final double LEGACY_RANGE = 20.0D;
    private static final double LEGACY_RANGE_SQR = LEGACY_RANGE * LEGACY_RANGE;
    private static final double MELEE_RANGE_SQR = 6.25D;
    private static final double LEASH_DISTANCE_SQR = 32.0D * 32.0D;
    private static final double REPATH_DISTANCE_FACTOR = 1.5D;
    private static final double SQUAD_SPACING_TOGETHER = 1.5D;
    private static final double SQUAD_SPACING_SPREAD = 4.0D;
    private static final double COVER_ARRIVE_SQR = 2.25D;
    private static final double LOW_HEALTH_RATIO = 0.35D;
    private static final int FRIENDLY_CHECK_INTERVAL = 5;
    private static final int STRAFE_FLIP_INTERVAL = 20;
    private static final int REPATH_INTERVAL = 10;
    private static final int SQUAD_REFRESH_INTERVAL = 20;
    private static final int COVER_CHECK_INTERVAL = 20;
    private static final int COVER_HOLD_TICKS = 60;
    private static final int PROFILE_REFRESH_INTERVAL = 100;
    private static final int AMMO_SHARE_INTERVAL = 40;
    private static final double FOCUS_RANGE_MARGIN = 8.0D;
    private static final double FOCUS_MAX_RANGE = 80.0D;
    private static final double STRAFE_FLIP_CHANCE = 0.3D;

    private final Guard guard;
    private final IGunOperator operator;

    private GuardWeaponProfile profile;
    private ResourceLocation profileGunId;
    private long profileUpdateTick;
    private BlockPos anchor;
    private boolean strafeClockwise;
    private int strafeTicks;
    private boolean friendlyBlocked;
    private int friendlyTargetId;
    private long lastFriendlyCheckTick;
    private long lastRepathTick;
    private boolean legacyRangeCleared;
    private int squadIndex;
    private int squadSize = 1;
    private UUID squadLeaderId;
    private LivingEntity squadFocus;
    private long lastSquadTick;
    private int focusAttemptId;
    private long lastFocusAttemptTick;
    private BlockPos coverPos;
    private int coverTargetId;
    private long coverUntilTick;
    private long lastCoverCheckTick;
    private long lastAmmoShareTick;

    public GuardGunAiGoal(Guard guard) {
        this.guard = guard;
        this.operator = IGunOperator.fromLivingEntity(guard);
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!Config.enableGuns) {
            return false;
        }
        LivingEntity target = guard.getTarget();
        if (target == null || !target.isAlive()) {
            return false;
        }
        ItemStack gun = guard.getMainHandItem();
        if (!(gun.getItem() instanceof IGun)) {
            return false;
        }
        if (Config.smartAi) {
            legacyRangeCleared = false;
        } else {
            if (!legacyRangeCleared) {
                GuardGunCombat.clearFollowRange(guard);
                legacyRangeCleared = true;
            }
            return !(guard.distanceToSqr(target) > LEGACY_RANGE_SQR * 2.25D);
        }
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        operator.draw(guard::getMainHandItem);
        GuardGunAccuracy.applyTo(guard);
        refreshProfile(guard.getMainHandItem());
        profileUpdateTick = guard.level().getGameTime();
        if (Config.smartAi) {
            GuardGunCombat.updateFollowRange(guard);
            if (guard.isFollowing()) {
                anchor = null;
            } else {
                BlockPos patrol = guard.getPatrolPos();
                if (patrol != null) {
                    anchor = patrol;
                } else if (anchor == null) {
                    anchor = guard.blockPosition();
                }
            }
        } else {
            anchor = null;
            GuardGunCombat.clearFollowRange(guard);
            legacyRangeCleared = true;
        }
        strafeClockwise = guard.getRandom().nextBoolean();
        strafeTicks = 0;
        friendlyBlocked = false;
        friendlyTargetId = 0;
        lastFriendlyCheckTick = 0L;
        lastRepathTick = 0L;
        squadIndex = 0;
        squadSize = 1;
        squadLeaderId = null;
        squadFocus = null;
        lastSquadTick = 0L;
        focusAttemptId = 0;
        lastFocusAttemptTick = 0L;
        coverPos = null;
        coverTargetId = 0;
        coverUntilTick = 0L;
        lastCoverCheckTick = 0L;
        lastAmmoShareTick = 0L;
    }

    @Override
    public void stop() {
        guard.getNavigation().stop();
        guard.getMoveControl().strafe(0.0F, 0.0F);
    }

    @Override
    public void tick() {
        LivingEntity target = guard.getTarget();
        if (target == null) {
            return;
        }
        ItemStack gun = guard.getMainHandItem();
        IGun iGun = IGun.getIGunOrNull(gun);
        if (iGun == null) {
            return;
        }

        GuardGunAmmo.ensureAmmoMode(guard);
        GuardGunAmmo.refillMagazine(guard);

        if (!Config.smartAi) {
            tickLegacy(target, gun, iGun);
            return;
        }

        updateProfile(gun);
        refreshSquad(target);
        target = applySquadFocus(target);
        if (target == null) {
            return;
        }
        if (target.getId() != coverTargetId) {
            coverPos = null;
        }
        guard.getLookControl().setLookAt(target, 30.0F, 30.0F);

        double distanceSqr = guard.distanceToSqr(target);
        double distance = Math.sqrt(distanceSqr);
        int ammo = iGun.getCurrentAmmoCount(gun);
        ReloadState.StateType reloadState = operator.getSynReloadState().getStateType();
        boolean reloading = reloadState.isReloading();
        boolean overheated = iGun.isOverheatLocked(gun);

        double maxRange = profile.maxRange();
        double maxRangeSqr = maxRange * maxRange;
        if (anchor != null
                && guard.blockPosition().distSqr(anchor) > LEASH_DISTANCE_SQR
                && distanceSqr > maxRangeSqr) {
            navigateToAnchor();
            return;
        }

        if (distanceSqr <= MELEE_RANGE_SQR && (ammo <= 0 || reloading)) {
            guard.getNavigation().stop();
            operator.melee();
            return;
        }

        if (reloading) {
            moveWhileReloading(target, distance);
            return;
        }

        if (ammo <= 0) {
            if (!GuardGunAmmo.hasReserveAmmo(guard, gun) && shareAmmoDue()) {
                GuardGunAmmo.tryShareAmmo(guard);
            }
            if (tryReload(gun)) {
                moveWhileReloading(target, distance);
            } else {
                disengage(target);
            }
            return;
        }

        if (overheated) {
            if (distance < profile.preferredMin()) {
                moveAway(target, profile.preferredMin());
            } else {
                holdPosition();
            }
            return;
        }

        if (guard.getHealth() < guard.getMaxHealth() * LOW_HEALTH_RATIO
                && distanceSqr <= maxRangeSqr
                && GuardGunCombat.isTargetLookingAt(guard, target)
                && moveToCover(target)) {
            return;
        }

        if (profile.shouldReload(ammo) && safeToReload(target, distance) && tryReload(gun)) {
            moveWhileReloading(target, distance);
            return;
        }

        if (!guard.getSensing().hasLineOfSight(target)) {
            moveToTarget(target, distance);
            return;
        }

        if (distanceSqr > maxRangeSqr) {
            moveToTarget(target, distance);
            return;
        }

        if (isFriendlyBlocked(target)) {
            strafe(target, distance, true);
            return;
        }

        Aim aim = aimAt(target);
        ShootResult result = operator.shoot(aim::pitch, aim::yaw);
        if (result == ShootResult.NEED_BOLT) {
            operator.bolt();
        } else if (result == ShootResult.NO_AMMO) {
            tryReload(gun);
        } else if (result == ShootResult.OVERHEATED) {
            holdPosition();
            return;
        }

        strafe(target, distance, false);
    }

    private Aim aimAt(LivingEntity target) {
        double dx = target.getX() - guard.getX();
        double dz = target.getZ() - guard.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        float yaw = Mth.wrapDegrees((float) (Mth.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F);
        float pitch = (float) (-(Mth.atan2(target.getEyeY() - guard.getEyeY(), horizontal) * (180.0D / Math.PI)));
        guard.setYRot(yaw);
        guard.setYBodyRot(yaw);
        guard.setYHeadRot(yaw);
        guard.setXRot(pitch);
        return new Aim(yaw, pitch);
    }

    private record Aim(float yaw, float pitch) {
    }

    private void tickLegacy(LivingEntity target, ItemStack gun, IGun iGun) {
        guard.getLookControl().setLookAt(target, 30.0F, 30.0F);
        if (guard.distanceToSqr(target) > LEGACY_RANGE_SQR) {
            if (GuardGunCombat.canStep(guard, target.getX() - guard.getX(),
                    target.getZ() - guard.getZ(), false)) {
                guard.getNavigation().moveTo(target, 1.0D);
            } else {
                guard.getNavigation().stop();
            }
        } else {
            guard.getNavigation().stop();
        }

        ReloadState.StateType reloadState = operator.getSynReloadState().getStateType();
        if (Config.ammoMode != AmmoMode.INFINITEAMMO
                && reloadState == ReloadState.StateType.NOT_RELOADING
                && iGun.getCurrentAmmoCount(gun) <= 0) {
            ResourceLocation gunAmmoId = GuardGunAmmo.getGunAmmoId(gun);
            if (gunAmmoId != null) {
                GuardGunAmmo.ensureCreativeBoxMatches(guard, gunAmmoId);
            }
            if (GuardGunAmmo.hasReserveAmmo(guard, gun)) {
                operator.reload();
                return;
            }
        }

        if (guard.distanceToSqr(target) <= LEGACY_RANGE_SQR && guard.getSensing().hasLineOfSight(target)) {
            Aim aim = aimAt(target);
            ShootResult result = operator.shoot(aim::pitch, aim::yaw);
            if (result == ShootResult.NEED_BOLT) {
                operator.bolt();
            }
        }
    }

    private void updateProfile(ItemStack gun) {
        IGun iGun = IGun.getIGunOrNull(gun);
        ResourceLocation gunId = iGun == null ? null : iGun.getGunId(gun);
        long gameTime = guard.level().getGameTime();
        if (profile != null
                && Objects.equals(gunId, profileGunId)
                && gameTime - profileUpdateTick < PROFILE_REFRESH_INTERVAL) {
            return;
        }
        refreshProfile(gun);
        profileUpdateTick = gameTime;
    }

    private void refreshProfile(ItemStack gun) {
        profile = GuardWeaponProfile.forGun(gun);
        IGun iGun = IGun.getIGunOrNull(gun);
        profileGunId = iGun == null ? null : iGun.getGunId(gun);
    }

    private boolean tryReload(ItemStack gun) {
        if (operator.getSynReloadState().getStateType() != ReloadState.StateType.NOT_RELOADING) {
            return false;
        }
        ResourceLocation ammoId = GuardGunAmmo.getGunAmmoId(gun);
        if (ammoId != null) {
            GuardGunAmmo.ensureCreativeBoxMatches(guard, ammoId);
        }
        if (!GuardGunAmmo.hasReserveAmmo(guard, gun)) {
            return false;
        }
        operator.reload();
        return true;
    }

    private boolean safeToReload(LivingEntity target, double distance) {
        if (!guard.getSensing().hasLineOfSight(target)) {
            return true;
        }
        if (distance > profile.preferredMax()) {
            return true;
        }
        return !GuardGunCombat.isTargetLookingAt(guard, target);
    }

    private void moveWhileReloading(LivingEntity target, double distance) {
        boolean atCover = atCover();
        if (moveToCover(target)) {
            return;
        }
        if (atCover) {
            holdPosition();
            return;
        }
        if (distance < profile.dangerDistance()) {
            moveAway(target, profile.preferredMin());
        } else {
            holdPosition();
        }
    }

    private void refreshSquad(LivingEntity target) {
        long gameTime = guard.level().getGameTime();
        if (gameTime - lastSquadTick < SQUAD_REFRESH_INTERVAL) {
            return;
        }
        lastSquadTick = gameTime;
        GuardGunCombat.SquadView view = GuardGunCombat.squadView(guard, target);
        squadLeaderId = view.leaderId();
        squadIndex = view.slot();
        squadSize = Math.max(1, view.size());
        squadFocus = view.focusTarget();
    }

    private LivingEntity applySquadFocus(LivingEntity target) {
        LivingEntity focus = squadFocus;
        if (focus == null || !focus.isAlive() || focus == target) {
            return target;
        }
        if (GuardGunEvents.isFriendlyTarget(guard, focus)) {
            return target;
        }
        double range = Math.min(FOCUS_MAX_RANGE, profile.maxRange() + FOCUS_RANGE_MARGIN);
        if (guard.distanceToSqr(focus) > range * range) {
            return target;
        }
        long gameTime = guard.level().getGameTime();
        if (focus.getId() == focusAttemptId && gameTime - lastFocusAttemptTick < SQUAD_REFRESH_INTERVAL) {
            return target;
        }
        focusAttemptId = focus.getId();
        lastFocusAttemptTick = gameTime;
        guard.setTarget(focus);
        return guard.getTarget();
    }

    private boolean shareAmmoDue() {
        long gameTime = guard.level().getGameTime();
        if (gameTime - lastAmmoShareTick < AMMO_SHARE_INTERVAL) {
            return false;
        }
        lastAmmoShareTick = gameTime;
        return true;
    }

    private boolean moveToCover(LivingEntity target) {
        long gameTime = guard.level().getGameTime();
        if (atCover()) {
            coverUntilTick = gameTime + COVER_HOLD_TICKS;
            holdPosition();
            return false;
        }
        boolean needsSearch = coverPos == null
                || coverTargetId != target.getId()
                || gameTime > coverUntilTick;
        if (needsSearch && gameTime - lastCoverCheckTick >= COVER_CHECK_INTERVAL) {
            lastCoverCheckTick = gameTime;
            coverPos = GuardGunCombat.findCover(guard, target);
            coverTargetId = target.getId();
            coverUntilTick = gameTime + COVER_HOLD_TICKS;
        }
        if (coverPos == null) {
            return false;
        }
        double coverDx = coverPos.getX() + 0.5D - guard.getX();
        double coverDz = coverPos.getZ() + 0.5D - guard.getZ();
        if (!GuardGunCombat.canStep(guard, coverDx, coverDz, false)) {
            coverPos = null;
            return false;
        }
        if (repathDue()) {
            guard.getNavigation().moveTo(coverPos.getX() + 0.5D, coverPos.getY(), coverPos.getZ() + 0.5D, 1.0D);
        }
        return true;
    }

    private boolean atCover() {
        return coverPos != null && guard.blockPosition().distSqr(coverPos) <= COVER_ARRIVE_SQR;
    }

    private void disengage(LivingEntity target) {
        coverPos = null;
        if (guard.isFollowing() && guard.getOwner() != null) {
            LivingEntity owner = guard.getOwner();
            if (guard.distanceToSqr(owner) > 16.0D) {
                if (repathDue()) {
                    if (GuardGunCombat.canStep(guard, owner.getX() - guard.getX(),
                            owner.getZ() - guard.getZ(), false)) {
                        guard.getNavigation().moveTo(owner, 1.2D);
                    } else {
                        holdPosition();
                    }
                }
            } else {
                holdPosition();
            }
            return;
        }
        if (anchor != null && guard.blockPosition().distSqr(anchor) > 4.0D) {
            navigateToAnchor();
            return;
        }
        moveAway(target, profile.maxRange() + 4.0D);
    }

    private void moveToTarget(LivingEntity target, double distance) {
        if (anchor != null && guard.blockPosition().distSqr(anchor) > LEASH_DISTANCE_SQR) {
            holdPosition();
            return;
        }
        if (distance > profile.maxRange() * REPATH_DISTANCE_FACTOR) {
            holdPosition();
            return;
        }
        if (!repathDue()) {
            return;
        }
        Vec3 fromTarget = guard.position().subtract(target.position());
        if (fromTarget.lengthSqr() < 1.0E-6D) {
            return;
        }
        Vec3 direction = fromTarget.normalize();
        Vec3 destination = target.position().add(direction.scale(profile.preferredMax()));
        if (squadSize > 1) {
            double spacing = Config.squadMoveTogether ? SQUAD_SPACING_TOGETHER : SQUAD_SPACING_SPREAD;
            double lateral = (squadIndex - (squadSize - 1) * 0.5D) * spacing;
            Vec3 side = new Vec3(-direction.z, 0.0D, direction.x);
            destination = destination.add(side.scale(lateral));
        }
        if (!GuardGunCombat.canStep(guard, destination.x - guard.getX(),
                destination.z - guard.getZ(), false)) {
            holdPosition();
            return;
        }
        guard.getNavigation().moveTo(destination.x, destination.y, destination.z, 1.0D);
    }

    private void navigateToAnchor() {
        if (anchor == null) {
            holdPosition();
            return;
        }
        if (!repathDue()) {
            return;
        }
        if (!GuardGunCombat.canStep(guard, anchor.getX() + 0.5D - guard.getX(),
                anchor.getZ() + 0.5D - guard.getZ(), false)) {
            holdPosition();
            return;
        }
        guard.getNavigation().moveTo(anchor.getX() + 0.5D, anchor.getY(), anchor.getZ() + 0.5D, 1.0D);
    }

    private void moveAway(LivingEntity target, double preferredDistance) {
        if (!repathDue()) {
            return;
        }
        Vec3 fromTarget = guard.position().subtract(target.position());
        if (fromTarget.lengthSqr() < 1.0E-6D) {
            fromTarget = new Vec3(1.0D, 0.0D, 0.0D);
        }
        double distance = Math.max(3.0D, preferredDistance);
        Vec3 destination = target.position().add(fromTarget.normalize().scale(distance));
        if (!GuardGunCombat.canStep(guard, destination.x - guard.getX(),
                destination.z - guard.getZ(), false)) {
            holdPosition();
            return;
        }
        guard.getNavigation().moveTo(destination.x, destination.y, destination.z, 1.0D);
    }

    private boolean repathDue() {
        long gameTime = guard.level().getGameTime();
        if (gameTime - lastRepathTick < REPATH_INTERVAL) {
            return false;
        }
        lastRepathTick = gameTime;
        return true;
    }

    private void strafe(LivingEntity target, double distance, boolean force) {
        if (++strafeTicks >= STRAFE_FLIP_INTERVAL) {
            strafeTicks = 0;
            if (guard.getRandom().nextDouble() < STRAFE_FLIP_CHANCE) {
                strafeClockwise = !strafeClockwise;
            }
        }

        double forward = 0.0D;
        if (distance > profile.preferredMax()) {
            forward = profile.forwardWeight();
        } else if (distance < profile.preferredMin()) {
            forward = -profile.forwardWeight();
        }
        if (forward > 0.0D
                && anchor != null
                && guard.blockPosition().distSqr(anchor) > LEASH_DISTANCE_SQR) {
            forward = 0.0D;
        }

        double side = 0.0D;
        if (force || GuardGunCombat.isTargetLookingAt(guard, target)) {
            boolean clockwise;
            if (Config.squadMoveTogether && squadLeaderId != null) {
                clockwise = (squadLeaderId.hashCode() & 1) == 0;
            } else {
                clockwise = (squadSize > 1 && (squadIndex & 1) == 1) != strafeClockwise;
            }
            side = profile.strafeWeight() * (clockwise ? 1.0D : -1.0D);
        }

        if (Math.abs(forward) < 0.01D && Math.abs(side) < 0.01D) {
            holdPosition();
            return;
        }

        double yaw = Math.toRadians(guard.getYRot());
        double forwardX = -Math.sin(yaw);
        double forwardZ = Math.cos(yaw);
        double sideX = -Math.cos(yaw);
        double sideZ = -Math.sin(yaw);
        double moveX = forwardX * forward + sideX * side;
        double moveZ = forwardZ * forward + sideZ * side;
        if (!GuardGunCombat.canStep(guard, moveX, moveZ)) {
            if (Math.abs(side) > 0.01D && GuardGunCombat.canStep(guard, sideX * side, sideZ * side)) {
                forward = 0.0D;
            } else if (Math.abs(forward) > 0.01D
                    && GuardGunCombat.canStep(guard, forwardX * forward, forwardZ * forward)) {
                side = 0.0D;
            } else {
                holdPosition();
                return;
            }
        }

        guard.getNavigation().stop();
        guard.getMoveControl().strafe((float) forward, (float) side);
    }

    private void holdPosition() {
        guard.getNavigation().stop();
        guard.getMoveControl().strafe(0.0F, 0.0F);
    }

    private boolean isFriendlyBlocked(LivingEntity target) {
        long gameTime = guard.level().getGameTime();
        if (target.getId() == friendlyTargetId
                && gameTime - lastFriendlyCheckTick < FRIENDLY_CHECK_INTERVAL) {
            return friendlyBlocked;
        }
        lastFriendlyCheckTick = gameTime;
        friendlyTargetId = target.getId();
        friendlyBlocked = GuardGunCombat.hasFriendlyInLine(guard, target);
        return friendlyBlocked;
    }
}
