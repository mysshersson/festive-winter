package winter;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;

final class Supplies {
  static void bind(BarrelBlockEntity barrel,String kind,long seed) {
    barrel.setLootTable(ResourceKey.create(Registries.LOOT_TABLE,Winter.id("barrels/"+kind)));
    barrel.setLootTableSeed(Scenery.mix(seed^barrel.getBlockPos().asLong()));
    barrel.setChanged();
  }

  private static final List<EquipmentSlot> ARMOR=List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,
      EquipmentSlot.LEGS,EquipmentSlot.FEET);

  static Map<EquipmentSlot,ItemStack> gear(ServerLevel level,Random rng) {
    var registry=level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
    var slots=new ArrayList<>(ARMOR);
    var result=new EnumMap<EquipmentSlot,ItemStack>(EquipmentSlot.class);
    for(int n=rng.nextInt(10)<4?2:1;n>0;n--){
      var slot=slots.remove(rng.nextInt(slots.size()));
      var stack=new ItemStack(switch(slot){
        case HEAD->Items.DIAMOND_HELMET;
        case CHEST->Items.DIAMOND_CHESTPLATE;
        case LEGS->Items.DIAMOND_LEGGINGS;
        case FEET->Items.DIAMOND_BOOTS;
        default->throw new IllegalArgumentException();
      });
      int max=stack.getMaxDamage();
      stack.setDamageValue(max-rng.nextInt((max+3)/4,max*85/100+1));
      if(rng.nextBoolean()){
        var pool=new ArrayList<>(List.of(Enchantments.PROTECTION,Enchantments.UNBREAKING));
        if(slot==EquipmentSlot.HEAD)pool.add(Enchantments.RESPIRATION);
        if(slot==EquipmentSlot.FEET)pool.addAll(List.of(Enchantments.FEATHER_FALLING,Enchantments.FROST_WALKER));
        int count=1+rng.nextInt(2);
        // 60% of enchanted boots (= 30% of all Viking stand boots) roll Snow Strider I-III
        if(slot==EquipmentSlot.FEET && rng.nextInt(100)<60){
          stack.enchant(registry.getOrThrow(HolidayLoot.STRIDER),1+rng.nextInt(3));
          count--;
        }
        for(int i=count;i>0;i--){
          var key=pool.remove(rng.nextInt(pool.size()));
          int low=key.equals(Enchantments.FEATHER_FALLING)?2:1;
          int high=key.equals(Enchantments.RESPIRATION)||key.equals(Enchantments.FROST_WALKER)?2:3;
          stack.enchant(registry.getOrThrow(key),rng.nextInt(low,high+1));
        }
      }
      result.put(slot,stack);
    }
    return result;
  }

  static void trophy(ServerLevel l,BlockPos origin,long seed){
    var p=origin.offset(1,1,3);
    var stand=new ArmorStand(l,p.getX()+.5,p.getY(),p.getZ()+.5);
    stand.setYRot(180);
    stand.setNoGravity(true);
    var equipment=gear(l,new Random(Scenery.mix(seed^0xA83FD2L)));
    equipment.forEach(stand::setItemSlot);
    // Keep every diamond trophy, using one free slot for the former chest bonus.
    for(var slot:ARMOR) if(!equipment.containsKey(slot)){
      stand.setItemSlot(slot,new ItemStack(switch(slot){
        case HEAD->Items.CHAINMAIL_HELMET;
        case CHEST->Items.CHAINMAIL_CHESTPLATE;
        case LEGS->Items.CHAINMAIL_LEGGINGS;
        default->throw new IllegalStateException();
      }));
      break;
    }
    l.addFreshEntity(stand);
  }
}
