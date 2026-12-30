package winter;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import java.util.*;
import net.minecraft.world.item.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.core.registries.Registries;

public class FocusedSmoke {
  @GameTest public void horn(GameTestHelper h){new Smoke().horn(h);}
  @GameTest public void winterTravel(GameTestHelper h){
    var l=h.getLevel();
    var p=h.makeMockServerPlayerInLevel();
    try{
      var globe=new ItemStack(Winter.items.get("return_snowglobe"));
      p.setItemInHand(InteractionHand.MAIN_HAND,globe);
      var inv=p.getInventory();
      inv.setItem(1,new ItemStack(Items.ENDER_EYE,4));
      if(globe.getUseDuration(p)!=70)throw new AssertionError("cast");
      globe.use(l,p,InteractionHand.MAIN_HAND);
      if(!p.isUsingItem())throw new AssertionError("start");
      p.stopUsingItem();
      if(inv.countItem(Items.ENDER_EYE)!=4||p.getCooldowns().isOnCooldown(globe))throw new AssertionError("cancel");
      inv.removeItem(1,1);
      globe.finishUsingItem(l,p);
      if(inv.countItem(Items.ENDER_EYE)!=3||p.getCooldowns().isOnCooldown(globe))throw new AssertionError("fuel");
      inv.setItem(2,new ItemStack(Items.ENDER_EYE,2));
      globe.finishUsingItem(l,p);
      if(inv.countItem(Items.ENDER_EYE)!=1||!p.getCooldowns().isOnCooldown(globe)||globe.isEmpty())throw new AssertionError("return");
      var enchant=l.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(ReturnGlobe.STRIDER);
      if(!enchant.is(net.minecraft.tags.EnchantmentTags.IN_ENCHANTING_TABLE))throw new AssertionError("table");
      var at=h.absolutePos(BlockPos.ZERO).above(29);
      p.setPos(at.getX()+.5,at.getY()+1,at.getZ()+.5);
      double base=p.getAttributeValue(Attributes.MOVEMENT_SPEED);
      for(int n=1;n<=3;n++){
        var boots=new ItemStack(n==3?Items.NETHERITE_BOOTS:Items.IRON_BOOTS);
        boots.enchant(enchant,n);
        var ctx=p.connection.getPacketContext();
        var view=eu.pb4.polymer.core.api.item.PolymerItemUtils.getPolymerItemStack(boots,ctx,l.registryAccess());
        if(!view.is(Items.LEATHER_BOOTS))throw new AssertionError("prediction "+view);
        for(var type:List.of(net.minecraft.core.component.DataComponents.ITEM_MODEL,
            net.minecraft.core.component.DataComponents.EQUIPPABLE,net.minecraft.core.component.DataComponents.MAX_DAMAGE,
            net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS))
          if(!Objects.equals(view.get(type),boots.get(type)))throw new AssertionError("lost "+type);
        var restored=eu.pb4.polymer.core.api.item.PolymerItemUtils.getRealItemStack(view,ctx,l.registryAccess());
        if(!ItemStack.matches(boots,restored))throw new AssertionError("round trip "+restored);
        p.setItemSlot(EquipmentSlot.FEET,boots);
        if(p.canFreeze()||!net.minecraft.world.level.block.PowderSnowBlock.canEntityWalkOnPowderSnow(p))throw new AssertionError("powder");
        for(var block:List.of(Blocks.SNOW_BLOCK,Blocks.ICE,Blocks.PACKED_ICE,Blocks.BLUE_ICE,Blocks.POWDER_SNOW,Blocks.STONE)){
          l.setBlock(at,block.defaultBlockState(),2);
          EnchantmentHelper.runLocationChangedEffects(l,p);
          double speed=p.getAttributeValue(Attributes.MOVEMENT_SPEED);
          if(Math.abs(speed/base-(block==Blocks.STONE?1:1+(.0405+.0105*(n-1))/base))>.001||boots.getDamageValue()!=0)
            throw new AssertionError("speed "+block+" "+n+" "+speed+"/"+base);
        }
      }
      l.setBlock(at.above(),Blocks.SNOW.defaultBlockState(),2);
      EnchantmentHelper.runLocationChangedEffects(l,p);
      if(Math.abs(p.getAttributeValue(Attributes.MOVEMENT_SPEED)-base-.0615)>.001)throw new AssertionError("thin snow");
      var plain=new ItemStack(Items.NETHERITE_BOOTS);
      var visible=eu.pb4.polymer.core.api.item.PolymerItemUtils.getPolymerItemStack(
          plain,p.connection.getPacketContext(),l.registryAccess());
      p.setItemSlot(EquipmentSlot.FEET,plain);
      if(!visible.is(Items.NETHERITE_BOOTS)||!p.canFreeze()
          ||net.minecraft.world.level.block.PowderSnowBlock.canEntityWalkOnPowderSnow(p))
        throw new AssertionError("plain boots got snow protection");
      System.out.println("TRAVEL_OK");
    }finally{l.getServer().getPlayerList().remove(p);}
    h.succeed();
  }
  @GameTest(maxTicks=300) public void rooms(GameTestHelper h) throws Exception {
    new Smoke().architecture(h,1);
  }
  @GameTest public void gifts(GameTestHelper h){
    for(var color:HolidayLoot.WRAPS){
      var gift=(Table.GroundGift)Table.hanging;
      var state=gift.wrapped(color);
      if(!gift.getPolymerBlockState(state,null).is(Blocks.PLAYER_HEAD)
          || gift.getPolymerHeadPacket(state,BlockPos.ZERO,null)==null)throw new AssertionError(color);
    }
    new Smoke().landmarks(h);
  }
  @GameTest public void trophies(GameTestHelper h){
    Random rng=new Random(910);
    var strider=h.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(HolidayLoot.STRIDER);
    int pieces=0,enchanted=0,boots=0,striderBoots=0;
    int[] levels=new int[4];
    for(int i=0;i<1000;i++){
      var gear=Supplies.gear(h.getLevel(),rng);
      if(gear.size()<1 || gear.size()>2)throw new AssertionError();
      for(var s:gear.values()){
        int max=s.getMaxDamage(),left=max-s.getDamageValue();
        if(left*100<25*max||left*100>85*max||s.getEnchantments().size()>2)throw new AssertionError(s);
        pieces++;
        if(s.isEnchanted())enchanted++;
        if(s.is(Items.DIAMOND_BOOTS)){
          boots++;
          int lvl=s.getEnchantments().getLevel(strider);
          if(lvl>0){striderBoots++;levels[lvl]++;}
        }
      }
    }
    System.out.println("TROPHY pieces="+pieces+" enchanted="+enchanted+" boots="+boots+" striderBoots="+striderBoots+" lvls="+Arrays.toString(levels));
    if(Math.abs(pieces-1400)>60 || Math.abs(enchanted*2-pieces)>125)throw new AssertionError();
    if(striderBoots<60 || levels[1]==0 || levels[2]==0 || levels[3]==0)
      throw new AssertionError("viking strider boots missing: "+striderBoots+" "+Arrays.toString(levels));
    h.succeed();
  }
}

