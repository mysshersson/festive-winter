package winter.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import winter.ThorHorn;

@Mixin(AnvilMenu.class)
abstract class HornAnvil {
  @Shadow private String itemName;
  @Unique private boolean winterRename;

  // Shift-click can empty the output stack before onTake. Read the original input instead.
  @Inject(method="onTake",at=@At("HEAD"))
  private void winterCheck(Player player, ItemStack result, CallbackInfo ci) {
    var menu=(AnvilMenu)(Object)this;
    winterRename=ThorHorn.renamed(menu.getSlot(AnvilMenu.INPUT_SLOT).getItem(),itemName);
  }

  @Inject(method="onTake",at=@At("RETURN"))
  private void winterAward(Player player, ItemStack result, CallbackInfo ci) {
    if (winterRename && player instanceof ServerPlayer p) ThorHorn.awardRename(p);
    winterRename=false;
  }
}