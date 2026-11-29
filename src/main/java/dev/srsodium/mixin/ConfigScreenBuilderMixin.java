package dev.srsodium.mixin;

import io.homo.superresolution.common.gui.ConfigScreenBuilder;
import net.caffeinemc.mods.sodium.client.config.ConfigManager;
import net.caffeinemc.mods.sodium.client.config.structure.OptionPage;
import net.caffeinemc.mods.sodium.client.gui.VideoSettingsScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ConfigScreenBuilder.class, remap = false)
abstract class ConfigScreenBuilderMixin {
    @Inject(method = "buildConfigScreen", at = @At("HEAD"), cancellable = true)
    private void srSodium$openVideoSettings(Screen parent, CallbackInfoReturnable<Screen> cir) {
        if (parent instanceof VideoSettingsScreen) {
            cir.setReturnValue(parent);
            return;
        }
        OptionPage target = null;
        if (ConfigManager.CONFIG != null) {
            for (var mod : ConfigManager.CONFIG.getModOptions()) {
                if (mod.configId().equals("super_resolution") && !mod.pages().isEmpty()
                        && mod.pages().getFirst() instanceof OptionPage page) {
                    target = page;
                    break;
                }
            }
        }
        cir.setReturnValue(VideoSettingsScreen.createScreen(parent, target));
    }
}
