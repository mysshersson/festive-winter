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
      for(var enchant:player.getItemBySlot(EquipmentSlot.FEET).getEnchantments().keySet())
        if(enchant.is(winter.ReturnGlobe.STRIDER)) {result.setReturnValue(true);return;}
  }
}
