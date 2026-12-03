package com.kirillburnside.awoptimizer.mixin;

import com.kirillburnside.awoptimizer.ShaderFixer;
import com.mojang.blaze3d.shaders.ShaderType;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every core shader source the game compiles passes through here, pack shaders included. */
@Mixin(targets = "net.minecraft.client.renderer.ShaderManager$CompilationCache")
public abstract class ShaderSourceMixin {
    @Inject(method = "getShaderSource", at = @At("RETURN"), cancellable = true)
    private void aw$fixForGles(Identifier id, ShaderType type, CallbackInfoReturnable<String> cir) {
        String source = cir.getReturnValue();
        if (source != null) {
            String fixed = ShaderFixer.fix(id, source);
            if (fixed != source) cir.setReturnValue(fixed);
        }
    }
}
