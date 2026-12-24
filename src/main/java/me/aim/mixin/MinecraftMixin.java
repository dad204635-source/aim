package me.aim.mixin;

import me.aim.AimClient;
import me.aim.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public class MinecraftMixin {
    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
    private void aim$glow(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (Config.INSTANCE.glow && entity == AimClient.target) cir.setReturnValue(true);
    }
}
