package winter;

import static winter.Winter.*;
import eu.pb4.polymer.core.api.item.SimplePolymerItem;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;

public final class ReturnGlobe extends SimplePolymerItem {
  public static final ResourceKey<net.minecraft.world.item.enchantment.Enchantment> STRIDER=HolidayLoot.STRIDER;
  private static final String NAME="return_snowglobe";
  private ReturnGlobe(Properties props){super(props,Items.PRISMARINE_CRYSTALS,true);}

  static void register(){
    var key=ResourceKey.create(Registries.ITEM,id(NAME));
    var props=new Item.Properties().setId(key).stacksTo(1)
        .component(DataComponents.CONSUMABLE,Consumables.defaultDrink().animation(ItemUseAnimation.NONE)
            .consumeSeconds(3.5f).hasConsumeParticles(false).build())
        .component(DataComponents.LORE,new ItemLore(List.of(
            Component.literal("Удерживай ПКМ 3,5 с — вернуться к месту возрождения").withColor(0x87FFF2),
            Component.literal("Только Верхний мир • 4 ока Эндера").withColor(0xBEDDFF),
            Component.literal("Перезарядка 90 секунд").withColor(0xADBACA))));
    items.put(NAME,Registry.register(BuiltInRegistries.ITEM,key,new ReturnGlobe(props)));
  }

  @Override public Component getName(ItemStack stack){
    return Component.translatableWithFallback("item.festive_winter.return_snowglobe","Снежный шар возврата")
        .withStyle(s->s.withColor(0x76FFF4).withItalic(false));
  }

  private static boolean ready(ServerPlayer p,ItemStack globe){
    if(p.level().dimension()!=Level.OVERWORLD){
      p.sendOverlayMessage(Component.literal("Работает только в Верхнем мире"));
      return false;
    }
    if(!p.isAlive() || p.getCooldowns().isOnCooldown(globe))return false;
    if(p.getInventory().countItem(Items.ENDER_EYE)>=4)return true;
    p.sendOverlayMessage(Component.literal("Нужно 4 ока Эндера"));
    return false;
  }

  @Override public InteractionResult use(Level l,Player player,InteractionHand hand){
    if(!(player instanceof ServerPlayer p)||!ready(p,p.getItemInHand(hand)))return InteractionResult.FAIL;
    player.startUsingItem(hand);
    return InteractionResult.CONSUME;
  }
  @Override public void onUseTick(Level level,LivingEntity entity,ItemStack stack,int remaining){
    if(entity instanceof ServerPlayer p && remaining%5==0){
      p.sendOverlayMessage(Component.literal("Возвращение  "+(70-remaining)*100/70+"%").withColor(0x76FFF4));
      if(remaining%10==0 && PerformanceGuard.allow(p.tickCount))
        p.level().sendParticles(ParticleTypes.SNOWFLAKE,p.getX(),p.getY()+1,p.getZ(),3,.4,.6,.4,.02);
    }
  }
  @Override public ItemStack finishUsingItem(ItemStack globe,Level level,LivingEntity entity){
    if(!(entity instanceof ServerPlayer p)||!ready(p,globe))return globe;
    var respawn=p.getRespawnConfig();
    var target=respawn!=null && respawn.respawnData().dimension()!=Level.OVERWORLD
        ?TeleportTransition.missingRespawnBlock(p,TeleportTransition.DO_NOTHING)
        :p.findRespawnPositionAndUseSpawnBlock(true,TeleportTransition.DO_NOTHING);
    var to=target.position();
    if(target.newLevel()!=p.level() || !ready(p,globe))return globe;
    if(!p.teleportTo(p.level(),to.x,to.y,to.z,Set.of(),target.yRot(),target.xRot(),true))return globe;
    int left=4;
    var inv=p.getInventory();
    for(int i=0;i<inv.getContainerSize() && left>0;i++)
      if(inv.getItem(i).is(Items.ENDER_EYE))left-=inv.removeItem(i,left).getCount();
    p.resetFallDistance();
    p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
    p.getCooldowns().addCooldown(globe,1800);
    p.sendOverlayMessage(Component.literal("Возвращение завершено"));
    level.playSound(null,p.blockPosition(),SoundEvents.ENDERMAN_TELEPORT,SoundSource.PLAYERS,.8f,1.3f);
    level.playSound(null,p.blockPosition(),SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,1f,1.6f);
    return globe;
  }
}
