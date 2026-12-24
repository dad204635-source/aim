package me.aim.mixin;

import me.aim.AimClient;
import me.aim.Config;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public class EntityMixin {
    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true)
    private void aim$color(CallbackInfoReturnable<Integer> cir) {
        if (Config.INSTANCE.glow && (Object) this == AimClient.target) cir.setReturnValue(0xFF3333);
    }
}
