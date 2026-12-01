package com.ancientarcana.mixin;

import com.ancientarcana.spell.IFusedSpellInfo;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = AbstractSpell.class, remap = false)
public class AbstractSpellIconMixin {

    @Inject(method = "getSpellIconResource", at = @At("HEAD"), cancellable = true)
    private void ancientArcana$fusedSpellFallbackIcon(CallbackInfoReturnable<ResourceLocation> cir) {
        if ((Object) this instanceof IFusedSpellInfo fused) {
            ResourceLocation icon = fused.getFirstSpellIcon();
            if (icon != null) {
                cir.setReturnValue(icon);
            }
        }
    }
}
