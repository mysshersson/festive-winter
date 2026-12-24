package winter.mixin;

import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.PowderSnowBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PowderSnowBlock.class)
abstract class SnowWalker {
  @Inject(method="canEntityWalkOnPowderSnow",at=@At("RETURN"),cancellable=true)
  private static void winterWalk(Entity entity,CallbackInfoReturnable<Boolean> result){
    if(!result.getReturnValueZ() && entity instanceof net.minecraft.world.entity.player.Player player)
      if(winter.SnowStrider.active(player.getItemBySlot(EquipmentSlot.FEET))) result.setReturnValue(true);
  }
}