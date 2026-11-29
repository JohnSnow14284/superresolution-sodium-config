package dev.srsodium.mixin;

import dev.srsodium.NativePages;
import io.homo.superresolution.neoforge.compat.sodium.SodiumConfigBuilder;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SodiumConfigBuilder.class, remap = false)
abstract class SodiumConfigBuilderMixin {
    @Inject(method = "registerConfigLate", at = @At("HEAD"), cancellable = true)
    private void srSodium$registerNativePages(ConfigBuilder builder, CallbackInfo ci) {
        NativePages.register(builder);
        ci.cancel();
    }
}
