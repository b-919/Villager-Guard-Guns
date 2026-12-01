package com.b919.guardsgun.integration;

import com.b919.guardsgun.Config;
import com.b919.guardsgun.Guardsgun;
import com.tacz.guns.api.item.IGun;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import tallestegg.guardvillagers.common.entities.Guard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class GuardGunCombat {
    private static final ResourceLocation FOLLOW_RANGE_MODIFIER =
            ResourceLocation.fromNamespaceAndPath(Guardsgun.MODID, "gun_follow_range");
    private static final double FOLLOW_RANGE_MARGIN = 8.0D;
    private static final double MAX_FOLLOW_RANGE = 80.0D;
    private static final double AIM_DOT_THRESHOLD = 0.55D;
    private static final double LINE_RADIUS_SQR = 1.0D;
    private static final double COVER_RADIUS = 6.0D;
    private static final int COVER_SAMPLES = 12;
    private static final int MAX_SAFE_DROP = 2;
    private static final double STEP_CHECK_DISTANCE = 0.8D;
    private static final int BANNER_MIN_SQUAD_SIZE = 2;

    public record SquadView(Guard leader, int slot, int size, int maxSize, LivingEntity focusTarget) {
        public UUID leaderId() {
            return leader.getUUID();
        }
    }

    private GuardGunCombat() {
    }

    public static void updateFollowRange(Guard guard) {
        AttributeInstance attribute = guard.getAttribute(Attributes.FOLLOW_RANGE);
        if (attribute == null) {
            return;
        }
        if (!Config.smartAi) {
            attribute.removeModifier(FOLLOW_RANGE_MODIFIER);
            return;
        }
        if (!(guard.getMainHandItem().getItem() instanceof IGun)) {
            attribute.removeModifier(FOLLOW_RANGE_MODIFIER);
            return;
        }
        GuardWeaponProfile profile = GuardWeaponProfile.forGun(guard.getMainHandItem());
        double desired = Math.min(MAX_FOLLOW_RANGE, profile.maxRange() + FOLLOW_RANGE_MARGIN);
        double amount = desired - attribute.getBaseValue();
        if (amount <= 0.0D) {
            attribute.removeModifier(FOLLOW_RANGE_MODIFIER);
            return;
        }
        attribute.addOrReplacePermanentModifier(new AttributeModifier(
                FOLLOW_RANGE_MODIFIER,
                amount,
                AttributeModifier.Operation.ADD_VALUE
        ));
    }

    public static void clearFollowRange(Guard guard) {
        AttributeInstance attribute = guard.getAttribute(Attributes.FOLLOW_RANGE);
        if (attribute != null) {
            attribute.removeModifier(FOLLOW_RANGE_MODIFIER);
        }
    }

    public static boolean isTargetLookingAt(Guard guard, LivingEntity target) {
        Vec3 toGuard = guard.position().subtract(target.position());
        if (toGuard.lengthSqr() < 1.0E-6D) {
            return true;
        }
        return target.getViewVector(1.0F).dot(toGuard.normalize()) > AIM_DOT_THRESHOLD;
    }

    public static boolean hasFriendlyInLine(Guard guard, LivingEntity target) {
        if (!Config.avoidFriendlyFire) {
            return false;
        }
        Vec3 from = guard.getEyePosition();
        Vec3 to = target.getEyePosition();
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 1.0D) {
            return false;
        }
        AABB area = new AABB(from, to).inflate(1.0D);
        for (LivingEntity ally : guard.level().getEntitiesOfClass(LivingEntity.class, area)) {
            if (ally == guard || ally == target || !ally.isAlive() || ally.isSpectator()) {
                continue;
            }
            if (!GuardGunEvents.isFriendlyTarget(guard, ally)) {
                continue;
            }
            Vec3 relative = ally.getEyePosition().subtract(from);
            double along = relative.dot(delta) / (length * length);
            if (along <= 0.0D || along >= 1.0D) {
                continue;
            }
            if (relative.subtract(delta.scale(along)).lengthSqr() < LINE_RADIUS_SQR) {
                return true;
            }
        }
        return false;
    }

    public static BlockPos findCover(Guard guard, LivingEntity target) {
        Vec3 origin = guard.position();
        Vec3 targetEye = target.getEyePosition();
        double guardTargetDistSqr = guard.distanceToSqr(target);
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (int i = 0; i < COVER_SAMPLES; i++) {
            double angle = (Math.PI * 2.0D * i) / COVER_SAMPLES;
            double x = origin.x + Math.cos(angle) * COVER_RADIUS;
            double z = origin.z + Math.sin(angle) * COVER_RADIUS;
            for (int yOffset = -3; yOffset <= 2; yOffset++) {
                BlockPos pos = BlockPos.containing(x, origin.y + yOffset, z);
                if (!isStandable(guard, pos)) {
                    continue;
                }
                Vec3 candidate = new Vec3(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D);
                if (target.distanceToSqr(candidate) < guardTargetDistSqr * 0.75D) {
                    continue;
                }
                int blocked = coverPoints(target, targetEye, candidate);
                if (blocked == 0) {
                    continue;
                }
                double score = guard.blockPosition().distSqr(pos)
                        + (2 - blocked) * 8.0D
                        + Math.max(0.0D, target.getY() - candidate.y) * 2.0D;
                if (score < bestScore) {
                    bestScore = score;
                    best = pos;
                }
            }
        }
        return best;
    }

    public static SquadView squadView(Guard guard, LivingEntity currentTarget) {
        List<Guard> nearby = new ArrayList<>();
        for (Guard other : guard.level().getEntitiesOfClass(Guard.class,
                guard.getBoundingBox().inflate(Config.squadRadius))) {
            if (other.isAlive() && other.getMainHandItem().getItem() instanceof IGun) {
                nearby.add(other);
            }
        }
        nearby.sort(Comparator.comparingInt(Guard::getId));
        int guardIndex = nearby.indexOf(guard);
        if (guardIndex >= 0) {
            int start = 0;
            while (start < nearby.size()) {
                Guard leader = nearby.get(start);
                int maxSize = rolledSquadSize(leader);
                int end = Math.min(nearby.size(), start + maxSize);
                if (guardIndex < end) {
                    List<Guard> members = nearby.subList(start, end);
                    return new SquadView(leader, guardIndex - start, members.size(), maxSize,
                            squadFocusTarget(guard, leader, members));
                }
                start = end;
            }
        }
        return new SquadView(guard, 0, 1, 1, currentTarget);
    }

    public static void updateSquadBanner(Guard guard) {
        if (!Config.smartAi || !(guard.getMainHandItem().getItem() instanceof IGun)) {
            GuardSquadBanner.clear(guard);
            return;
        }
        SquadView view = squadView(guard, guard.getTarget());
        if (view.slot() == 0 && view.size() >= BANNER_MIN_SQUAD_SIZE) {
            GuardSquadBanner.apply(guard);
        } else {
            GuardSquadBanner.clear(guard);
        }
    }

    private static int rolledSquadSize(Guard leader) {
        int min = Math.max(1, Config.squadSizeMin);
        int max = Math.max(min, Config.squadSizeMax);
        int span = max - min + 1;
        return min + Math.floorMod(leader.getUUID().hashCode(), span);
    }

    private static LivingEntity squadFocusTarget(Guard viewer, Guard leader, List<Guard> members) {
        LivingEntity leaderTarget = leader.getTarget();
        if (isValidFocus(viewer, leaderTarget)) {
            return leaderTarget;
        }
        Map<UUID, LivingEntity> targets = new HashMap<>();
        Map<UUID, Integer> counts = new HashMap<>();
        for (Guard member : members) {
            LivingEntity target = member.getTarget();
            if (!isValidFocus(viewer, target)) {
                continue;
            }
            UUID id = target.getUUID();
            targets.put(id, target);
            counts.merge(id, 1, Integer::sum);
        }
        LivingEntity best = null;
        int bestCount = 0;
        double bestDistance = Double.MAX_VALUE;
        for (Map.Entry<UUID, LivingEntity> entry : targets.entrySet()) {
            LivingEntity candidate = entry.getValue();
            int count = counts.get(entry.getKey());
            double distance = leader.distanceToSqr(candidate);
            if (count > bestCount || (count == bestCount && distance < bestDistance)) {
                best = candidate;
                bestCount = count;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static boolean isValidFocus(Guard viewer, LivingEntity target) {
        return target != null && target.isAlive() && !GuardGunEvents.isFriendlyTarget(viewer, target);
    }

    public static boolean canStep(Guard guard, double dx, double dz) {
        return canStep(guard, dx, dz, true);
    }

    public static boolean canStep(Guard guard, double dx, double dz, boolean checkCollision) {
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 1.0E-4D) {
            return true;
        }
        double stepX = dx / length * STEP_CHECK_DISTANCE;
        double stepZ = dz / length * STEP_CHECK_DISTANCE;
        AABB moved = guard.getBoundingBox().move(stepX, 0.0D, stepZ);
        if (checkCollision && !guard.level().noCollision(moved)) {
            return false;
        }
        Vec3 center = moved.getCenter();
        BlockPos feet = BlockPos.containing(center.x, moved.minY - 0.1D, center.z);
        for (int drop = 0; drop <= MAX_SAFE_DROP; drop++) {
            BlockPos pos = feet.below(drop);
            if (!guard.level().getBlockState(pos).getCollisionShape(guard.level(), pos).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isStandable(Guard guard, BlockPos pos) {
        if (!guard.level().getBlockState(pos.below()).isSolid()) {
            return false;
        }
        AABB box = new AABB(
                pos.getX() + 0.2D, pos.getY(), pos.getZ() + 0.2D,
                pos.getX() + 0.8D, pos.getY() + 1.8D, pos.getZ() + 0.8D
        );
        return guard.level().noCollision(guard, box);
    }

    private static int coverPoints(LivingEntity viewer, Vec3 from, Vec3 base) {
        int blocked = 0;
        if (isCoveredFrom(viewer, from, base.add(0.0D, 0.9D, 0.0D))) {
            blocked++;
        }
        if (isCoveredFrom(viewer, from, base.add(0.0D, 1.6D, 0.0D))) {
            blocked++;
        }
        return blocked;
    }

    private static boolean isCoveredFrom(LivingEntity viewer, Vec3 from, Vec3 to) {
        BlockHitResult hit = viewer.level().clip(new ClipContext(
                from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, viewer
        ));
        return hit.getType() == HitResult.Type.BLOCK;
    }
}