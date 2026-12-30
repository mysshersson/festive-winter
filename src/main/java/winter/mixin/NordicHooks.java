package winter.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import winter.*;

@Mixin(Mob.class)
abstract class NordicSpawn {
  @Inject(method="finalizeSpawn",at=@At("RETURN"))
  private void winterSpawn(ServerLevelAccessor level,net.minecraft.world.DifficultyInstance difficulty,EntitySpawnReason reason,
      SpawnGroupData data,CallbackInfoReturnable<SpawnGroupData> ci){
    Elites.spawn((Mob)(Object)this,reason);
  }
}
@Mixin(LivingEntity.class)
abstract class NordicXp {
  @ModifyReturnValue(method="getExperienceReward",at=@At("RETURN"))
  private int winterExperience(int xp){return Elites.isElite((Entity)(Object)this)?xp*2:xp;}
}
@Mixin(ItemStack.class)
abstract class NordicMeals {
  @Inject(method="finishUsingItem",at=@At("HEAD"))
  private void winterEat(Level l,LivingEntity entity,CallbackInfoReturnable<ItemStack> ci){
    if(entity instanceof ServerPlayer p)Frost.consumed(p,(ItemStack)(Object)this);
  }
}
@Mixin(BaseContainerBlockEntity.class)
abstract class NordicLoot {
  @Inject(method="createMenu(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/inventory/AbstractContainerMenu;",at=@At("RETURN"))
  private void winterOpen(CallbackInfoReturnable<AbstractContainerMenu> ci){
    if(ci.getReturnValue()!=null)FimbulvetrManager.opened((BaseContainerBlockEntity)(Object)this);
  }
}

