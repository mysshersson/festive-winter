package winter.mixin;

import net.minecraft.core.*;
import net.minecraft.world.level.biome.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import winter.*;

@Mixin(MultiNoiseBiomeSourceParameterList.class)
abstract class ClimatePreset {
  @Shadow @Final @Mutable private Climate.ParameterList<Holder<Biome>> parameters;

  @Inject(method = "<init>", at = @At("RETURN"))
  private void winter$setup(
      MultiNoiseBiomeSourceParameterList.Preset preset,
      HolderGetter<Biome> lookup,
      CallbackInfo ci) {
    if (preset == MultiNoiseBiomeSourceParameterList.Preset.OVERWORLD && Winter.winterGeneration())
      parameters = WinterMap.build(lookup, parameters);
  }
}
