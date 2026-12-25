package com.example.wardenbond;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Собственный интеллект прирученного Вардена. Заменяет ванильный. */
public final class WardenBrain {
    private WardenBrain() {}

    public static LivingEntity tick(ServerLevel level, Warden warden, BondData d, LivingEntity target) {
        // Варден получил опыт за побеждённую цель
        if (target != null && target.isDeadOrDying()) {
            if (level.getPlayerByUUID(d.owner) instanceof ServerPlayer p) {
                d.addTrust(1);
                if (d.addXp(5 + (int) (target.getMaxHealth() / 2))) levelUp(level, p, warden, d);
            }
            target = null;
        }
        if (!(level.getPlayerByUUID(d.owner) instanceof ServerPlayer owner) || !owner.isAlive()) {
            warden.getNavigation().stop();
            return null;
        }

        // Время рядом с хозяином укрепляет доверие (раз в 2 минуты)
        if (warden.tickCount % 2400 == 0 && warden.distanceToSqr(owner) < 256) d.addTrust(1);

        boolean wounded = warden.getHealth() < warden.getMaxHealth() * 0.25F;
        boolean ownerInDanger = owner.getHealth() < owner.getMaxHealth() * 0.35F;
        if (warden.tickCount % 40 == 0) warden.heal(wounded ? 6.0F : 2.0F);

        // Эхолокация: присядьте, и Варден подсветит монстров вокруг
        if (d.level >= 4 && owner.isShiftKeyDown() && d.echoCooldown == 0
                && warden.distanceToSqr(owner) < 144) {
            for (Monster m : level.getEntitiesOfClass(Monster.class, owner.getBoundingBox().inflate(32),
                    m -> m != warden && !(m instanceof Warden))) {
                m.addEffect(new MobEffectInstance(MobEffects.GLOWING, 160));
            }
            warden.playSound(SoundEvents.WARDEN_LISTENING, 2.0F, 1.0F);
            d.echoCooldown = 400;
        }

        if (warden.tickCount % 10 == 0) target = chooseTarget(level, warden, owner, d, target);
        if (target != null && (!target.isAlive() || target.level() != level
                || target.distanceToSqr(warden) > 1024)) {
            target = null;
        }

        // Раненый Варден отступает к хозяину, если тот сам не в беде
        if (wounded && !ownerInDanger) {
            follow(level, warden, owner, 1.3);
            return null;
        }

        if (target != null) {
            fight(level, warden, target, d, ownerInDanger);
        } else if (d.mode == BondData.Mode.GUARD) {
            Vec3 p = d.guardPos;
            if (warden.position().distanceToSqr(p) > 4) warden.getNavigation().moveTo(p.x, p.y, p.z, 1.0);
        } else {
            follow(level, warden, owner, 1.1);
        }
        return target;
    }

    private static LivingEntity chooseTarget(ServerLevel level, Warden warden, ServerPlayer owner,
                                             BondData d, LivingEntity current) {
        LivingEntity attacker = owner.getLastHurtByMob();
        if (attacker != null && owner.tickCount - owner.getLastHurtByMobTimestamp() < 200
                && allowed(warden, owner, attacker)) return attacker;

        LivingEntity victim = owner.getLastHurtMob();
        if (d.trust >= 40 && victim != null && owner.tickCount - owner.getLastHurtMobTimestamp() < 100
                && allowed(warden, owner, victim)) return victim;

        if (current != null && current.isAlive()) return current;

        // Сам ищет монстров: в охоте и охране всегда, при следовании только при доверии 60+
        if (d.mode == BondData.Mode.FOLLOW && d.trust < 60) return null;
        double radius = d.mode == BondData.Mode.HUNT ? 24 : 12;
        Vec3 center = d.mode == BondData.Mode.GUARD ? d.guardPos : owner.position();
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (Monster m : level.getEntitiesOfClass(Monster.class, warden.getBoundingBox().inflate(32),
                m -> allowed(warden, owner, m))) {
            if (m.position().distanceToSqr(center) > radius * radius) continue;
            // Приоритет: тот, кто нацелен на хозяина, затем ближайший
            double score = m.distanceToSqr(owner) - (m.getTarget() == owner ? 10000 : 0);
            if (score < bestScore) {
                best = m;
                bestScore = score;
            }
        }
        return best;
    }

    private static boolean allowed(Warden warden, Player owner, LivingEntity e) {
        if (e == warden || e == owner || !e.isAlive()) return false;
        if (e instanceof Warden w) {
            BondData other = ((Bonded) w).wardenbond$data();
            return !(other.tamed && owner.getUUID().equals(other.owner));
        }
        return !(e instanceof Player p) || (!p.isCreative() && !p.isSpectator());
    }

    private static void fight(ServerLevel level, Warden warden, LivingEntity target, BondData d,
                              boolean rage) {
        warden.getLookControl().setLookAt(target, 30.0F, 30.0F);
        double dist = warden.distanceToSqr(target);
        double reach = Math.pow(warden.getBbWidth() + target.getBbWidth() + 0.8, 2);

        if (dist <= reach) {
            warden.getNavigation().stop();
            if (d.attackCooldown == 0) {
                warden.doHurtTarget(level, target);
                d.attackCooldown = rage ? 12 : 20;
            }
            return;
        }
        warden.getNavigation().moveTo(target, rage ? 1.5 : 1.2);

        // Звуковой удар: уровень 3+ и доверие 70+
        if (d.level >= 3 && d.trust >= 70 && d.boomCooldown == 0 && dist > 36 && dist < 400
                && warden.hasLineOfSight(target)) {
            Vec3 from = warden.position().add(0, 1.6, 0);
            Vec3 step = target.getEyePosition().subtract(from);
            for (int i = 1; i <= (int) step.length(); i++) {
                Vec3 p = from.add(step.normalize().scale(i));
                level.sendParticles(ParticleTypes.SONIC_BOOM, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            }
            level.broadcastEntityEvent(warden, (byte) 62);
            warden.playSound(SoundEvents.WARDEN_SONIC_BOOM, 3.0F, 1.0F);
            target.hurtServer(level, level.damageSources().sonicBoom(warden), 8.0F + d.level * 2);
            d.boomCooldown = 240 - d.level * 12;
        }
    }

    private static void follow(ServerLevel level, Warden warden, ServerPlayer owner, double speed) {
        double dist = warden.distanceToSqr(owner);
        warden.getLookControl().setLookAt(owner, 10.0F, 10.0F);
        if (dist > 900 && owner.onGround()) {
            Vec3 to = owner.position().add(2, 0, 2);
            if (level.noCollision(warden, warden.getBoundingBox().move(to.subtract(warden.position())))) {
                warden.teleportTo(to.x, to.y, to.z);
            }
        } else if (dist > 25) {
            if (warden.tickCount % 10 == 0) warden.getNavigation().moveTo(owner, speed);
        } else {
            warden.getNavigation().stop();
        }
    }

    public static void levelUp(ServerLevel level, ServerPlayer owner, Warden warden, BondData d) {
        warden.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500 + (d.level - 1) * 30);
        warden.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(30 + (d.level - 1) * 2);
        warden.heal(warden.getMaxHealth());
        warden.playSound(SoundEvents.WARDEN_ROAR, 1.5F, 1.2F);
        WardenBond.say(owner, "Новый уровень Вардена: " + d.level);
    }
}
