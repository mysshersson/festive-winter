package winter.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.gamerules.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import winter.Winter;

@Mixin(ServerLevel.class)
abstract class SnowLimit {
  @Redirect(
      method = "tickPrecipitation",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/world/level/gamerules/GameRules;get(Lnet/minecraft/world/level/gamerules/GameRule;)Ljava/lang/Object;"))
  private Object cap(GameRules rules, GameRule<?> rule, BlockPos pos) {
    if (rule == GameRules.MAX_SNOW_ACCUMULATION_HEIGHT && Winter.on("winter_world")) {
      int limit = Winter.limit();
      if (limit >= 0) return limit;
    }
    return rules.get(rule);
  }
}
