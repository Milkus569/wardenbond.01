package com.example.wardenbond.mixin;

import com.example.wardenbond.BondData;
import com.example.wardenbond.Bonded;
import com.example.wardenbond.WardenBrain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Warden.class)
public abstract class WardenMixin implements Bonded {
    @Unique private final BondData wardenbond$bond = new BondData();
    @Unique private LivingEntity wardenbond$target;

    @Override
    public BondData wardenbond$data() { return wardenbond$bond; }

    @Inject(method = "customServerAiStep", at = @At("HEAD"), cancellable = true)
    private void wardenbond$ai(ServerLevel level, CallbackInfo ci) {
        BondData d = wardenbond$bond;
        if (d.feedCooldown > 0) d.feedCooldown--;
        if (d.attackCooldown > 0) d.attackCooldown--;
        if (d.boomCooldown > 0) d.boomCooldown--;
        if (d.echoCooldown > 0) d.echoCooldown--;
        if (!d.tamed) return;
        wardenbond$target = WardenBrain.tick(level, (Warden) (Object) this, d, wardenbond$target);
        ci.cancel(); // без ванильной ярости, тьмы и закапывания
    }

    @Inject(method = "canTargetEntity", at = @At("HEAD"), cancellable = true)
    private void wardenbond$spareOwner(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        BondData d = wardenbond$bond;
        if (entity != null && d.owner != null && (d.tamed || d.trust >= 30)
                && d.owner.equals(entity.getUUID())) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "hurtServer", at = @At("RETURN"))
    private void wardenbond$betrayal(ServerLevel level, DamageSource source, float amount,
                                     CallbackInfoReturnable<Boolean> cir) {
        BondData d = wardenbond$bond;
        Entity attacker = source.getEntity();
        if (!cir.getReturnValue() || d.owner == null || attacker == null
                || !d.owner.equals(attacker.getUUID())) return;
        d.addTrust(-10);
        if (d.trust == 0) { // связь разорвана, уровень сохраняется
            d.tamed = false;
            d.owner = null;
            wardenbond$target = null;
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void wardenbond$save(ValueOutput output, CallbackInfo ci) {
        wardenbond$bond.save(output);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void wardenbond$load(ValueInput input, CallbackInfo ci) {
        wardenbond$bond.load(input);
    }
}
