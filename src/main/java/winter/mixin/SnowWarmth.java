package winter.mixin;

import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class SnowWarmth {
  @Inject(method="isWearingFreezeImmuneWearables",at=@At("RETURN"),cancellable=true)
  private void winterWarm(CallbackInfoReturnable<Boolean> result) {
    if (!result.getReturnValueZ() && (Object)this instanceof Player p
        && winter.SnowStrider.active(p.getItemBySlot(EquipmentSlot.FEET))) result.setReturnValue(true);
  }
}