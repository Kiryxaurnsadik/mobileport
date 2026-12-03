package com.kirillburnside.awoptimizer.mixin;

import com.kirillburnside.awoptimizer.AtlasOptimizer;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Set;

/** Swaps in the shrinking sprite loader for every atlas except the GUI-like ones. */
@Mixin(SpriteLoader.class)
public abstract class SpriteLoaderMixin {
    @Shadow @Final private Identifier location;

    @Redirect(method = "loadAndStitch", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/texture/atlas/SpriteResourceLoader;create(Ljava/util/Set;)Lnet/minecraft/client/renderer/texture/atlas/SpriteResourceLoader;"))
    private SpriteResourceLoader aw$shrinkingLoader(Set<MetadataSectionType<?>> sections) {
        SpriteResourceLoader vanilla = SpriteResourceLoader.create(sections);
        return AtlasOptimizer.wrap(this.location, sections, vanilla);
    }
}
