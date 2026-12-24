package winter;

import static winter.Winter.*;
import static net.minecraft.world.item.Items.*;
import static net.minecraft.world.item.enchantment.Enchantments.*;

import it.unimi.dsi.fastutil.ints.IntList;
import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.item.enchantment.*;

// A short-lived roll context. No player polling, scheduled tasks or shared mutable loot.
class HolidayLoot {
  static final ResourceKey<Enchantment> STRIDER=ResourceKey.create(Registries.ENCHANTMENT,id("snow_strider"));
  enum Pool {
    FEAST(30,25,25,20), NORTH(25,20,20,20,15), TROPHY(35,35,30),
    WORKSHOP(30,30,20,20), UTILITY(25,25,20,15,15), COMFORT(20,20,20,15,10,5,10),
    SWEETS(30,25,20,15,10), PANTRY(30,20,20,15,15), CACHE(30,25,20,12,10,3),
    HALL_FILL(25,20,15,15,15,10), CABIN_FILL(25,20,20,15,10,10),
    BAKERY_FILL(25,20,20,15,10,10), ROAD(20,20,20,20,20),
    SLEIGH(22,18,16,14,12,10,8), CABIN(20,18,16,15,13,10,8), RESERVE(30,25,20,15,10),
    HANGING(180,140,100,100,90,90,80,70,50,35,25,15,15,10);
    final int[] weights;
    final int total;
    Pool(int... weights) {
      this.weights=weights;
      total=Arrays.stream(weights).sum();
      if(total!=(name().equals("HANGING")?1000:100)) throw new IllegalArgumentException(name());
    }
    int pick(int n) {
      for(int i=0;i<weights.length;i++) if((n-=weights[i])<0) return i;
      throw new IllegalArgumentException(name());
    }
  }

  private final ServerLevel level;
  private final Random rng;
  HolidayLoot(ServerLevel level,Random rng) {this.level=level;this.rng=rng;}
  int roll(Pool p) {return p.pick(rng.nextInt(p.total));}
  int count(int min,int max){return min+rng.nextInt(max-min+1);}
  private boolean chance(int percent){return rng.nextInt(100)<percent;}
  private <T> T pick(List<T> set){return set.get(rng.nextInt(set.size()));}
  private ItemStack stack(Item i,int min,int max){return new ItemStack(i,count(min,max));}
  private ItemStack custom(String key,int min,int max){return stack(items.get(key),min,max);}
  private ItemStack paper(int min,int max){return custom(pick(WRAPS),min,max);}
  private ItemStack currency(int min,int max){return stack(EMERALD,min,max);}
  private ItemStack drink(int min,int max){return custom("cocoa",min,max);}
  private ItemStack sweet(int min,int max){return custom(pick(SNACKS),min,max);}
  private ItemStack candles(int min,int max){return stack(pick(DYED_CANDLE.asList()),min,max);}
  private ItemStack disc(){return new ItemStack(Scenery.MUSIC_DISCS[rng.nextInt(Scenery.MUSIC_DISCS.length)]);}
  private ItemStack trim(boolean spire){
    return new ItemStack(switch(rng.nextInt(spire?3:2)){
      case 0 -> SENTRY_ARMOR_TRIM_SMITHING_TEMPLATE;
      case 1 -> WAYFINDER_ARMOR_TRIM_SMITHING_TEMPLATE;
      default -> SPIRE_ARMOR_TRIM_SMITHING_TEMPLATE;
    });
  }
  static final List<String> WRAPS=List.of("red","green","blue","gold");
  private static final List<String> SNACKS=List.of("mandarin","candy","gingerbread");
  private static final List<String> FOOD=List.of("mandarin","candy","gingerbread","cocoa","pudding");
  private static final List<String> WISHES=List.of("С Новым годом!","Пусть сбудется мечта!","Тепла в новом году!","Счастья и снежных чудес!","Удачи в путешествиях!");
  private static final List<Integer> COLORS=List.of(0xE33A48,0xFBD24B,0x77CEEB,0x46CE84,0xD286FF);
  private ItemStack fireworks(int min,int max) {
    var rockets=stack(FIREWORK_ROCKET,min,max);
    var burst=new FireworkExplosion(rng.nextBoolean()?FireworkExplosion.Shape.STAR:FireworkExplosion.Shape.SMALL_BALL,
        IntList.of(pick(COLORS)),IntList.of(0xFFEEBB),true,rng.nextBoolean());
    rockets.set(DataComponents.FIREWORKS,new Fireworks(1,List.of(burst)));
    return rockets;
  }
  private ItemStack enchant(Item i,ResourceKey<Enchantment> key,int rank) {
    var holder=level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
    if(i==ENCHANTED_BOOK) return EnchantmentHelper.createBook(new EnchantmentInstance(holder,rank));
    var gear=new ItemStack(i);
    gear.enchant(holder,rank);
    return gear;
  }
  private ItemStack book(ResourceKey<Enchantment> k,int rank){return enchant(ENCHANTED_BOOK,k,rank);}
  private ItemStack boots(){return rng.nextBoolean()?enchant(LEATHER_BOOTS,FEATHER_FALLING,2):enchant(LEATHER_BOOTS,FROST_WALKER,1);}
  private ItemStack winterBook(){
    return switch(rng.nextInt(4)){
      case 0->book(FEATHER_FALLING,4);
      case 1->book(FROST_WALKER,2);
      case 2->book(UNBREAKING,3);
      default->book(EFFICIENCY,4);
    };
  }
  private ItemStack horn(){
    var key=pick(List.of(Instruments.PONDER_GOAT_HORN,Instruments.SING_GOAT_HORN,
        Instruments.SEEK_GOAT_HORN,Instruments.FEEL_GOAT_HORN,Instruments.ADMIRE_GOAT_HORN,
        Instruments.CALL_GOAT_HORN,Instruments.YEARN_GOAT_HORN,Instruments.DREAM_GOAT_HORN));
    return InstrumentItem.create(GOAT_HORN,level.registryAccess().lookupOrThrow(Registries.INSTRUMENT).getOrThrow(key));
  }

  // One expedition per hall, plus an independent hoard. No rerolls on reopening.
  void expedition(List<ItemStack> out) {
    switch (rng.nextInt(5)) {
      case 0 -> { // fisherman
        out.add(enchant(FISHING_ROD, rng.nextBoolean()?LURE:LUCK_OF_THE_SEA, count(1,3)));
        out.add(stack(NAUTILUS_SHELL,1,3));
        if (chance(60)) out.add(new ItemStack(SPRUCE_BOAT));
      }
      case 1 -> { // raider
        out.add(new ItemStack(IRON_SPEAR));
        out.add(stack(LEATHER,4,8));
        if (chance(65)) out.add(stack(ARROW,8,18));
      }
      case 2 -> { // smith
        out.add(new ItemStack(ANVIL));
        out.add(stack(GOLD_INGOT,3,7));
        if (chance(45)) out.add(stack(DIAMOND,1,3));
      }
      case 3 -> { // navigator
        out.add(new ItemStack(SPRUCE_CHEST_BOAT));
        out.add(stack(MAP,1,3));
        if (chance(50)) out.add(stack(LEAD,1,2));
      }
      default -> { // skald
        out.add(disc());
        out.add(stack(BOOK,2,5));
        if (chance(60)) out.add(stack(EXPERIENCE_BOTTLE,4,10));
      }
    }
    if (chance(2)) {
      var treasure = new ItemStack(DIAMOND_BLOCK);
      treasure.set(DataComponents.CUSTOM_NAME,net.minecraft.network.chat.Component.literal("★ Клад ярла").withColor(0xFFD358));
      out.add(treasure);
      out.add(new ItemStack(ENCHANTED_GOLDEN_APPLE));
    }
  }

  void viking(List<ItemStack> out){
    for(int n=count(2,3);n>0;n--) out.add(switch(roll(Pool.FEAST)){
      case 0->stack(HONEY_BOTTLE,2,5);
      case 1->stack(HONEYCOMB,3,6);
      case 2->stack(SWEET_BERRIES,6,12);
      default->stack(BARREL,1,2);
    });
    for(int n=0;n<2;n++) switch(roll(Pool.NORTH)){
      case 0->out.add(stack(GOLD_INGOT,4,8));
      case 1->out.add(horn());
      case 2->{
        var boots=rng.nextBoolean()?LEATHER_BOOTS:IRON_BOOTS;
        var pair=rng.nextBoolean()?enchant(boots,FROST_WALKER,1):enchant(boots,FEATHER_FALLING,count(2,3));
        if(chance(10))pair.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(STRIDER),count(1,3));
        out.add(pair);
      }
      case 3->out.add(enchant(SHIELD,UNBREAKING,count(2,3)));
      default->{out.add(currency(3,6));out.add(new ItemStack(rng.nextBoolean()?COMPASS:SPYGLASS));}
    }
    if(chance(25)) switch(roll(Pool.TROPHY)){
      case 0->{
        out.add(new ItemStack(CROSSBOW));
        var arrows=PotionContents.createItemStack(TIPPED_ARROW,Potions.SLOWNESS);
        arrows.setCount(count(6,12));
        out.add(arrows);
      }
      case 1->out.add(trim(false));
      default->out.add(switch(rng.nextInt(5)){
        case 3->book(STRIDER,count(1,3));
        case 0->book(LOYALTY,3);
        case 1->book(CHANNELING,1);
        case 2->book(SHARPNESS,4);
        default->book(PROTECTION,3);
      });
    }
    for(int n=count(2,4);n>0;n--) out.add(switch(roll(Pool.HALL_FILL)){
      case 0->stack(BONE,2,5);
      case 1->stack(COAL,3,7);
      case 2->stack(FLINT,2,4);
      case 3->stack(rng.nextBoolean()?STICK:SPRUCE_PLANKS,4,8);
      case 4->stack(rng.nextBoolean()?STRING:FEATHER,2,5);
      default->stack(BOWL,1,3);
    });
  }

  void cabin(List<ItemStack> out){
    for(int n=count(2,3);n>0;n--) out.add(switch(roll(Pool.WORKSHOP)){
      case 0->paper(4,8);
      case 1->currency(6,12);
      case 2->custom("mandarin",4,8);
      default->drink(2,3);
    });
    for(int n=0;n<2;n++) out.add(switch(roll(Pool.UTILITY)){
      case 0->stack(NAME_TAG,1,3);
      case 1->rng.nextBoolean()?new ItemStack(SADDLE):stack(LEAD,2,3);
      case 2->fireworks(6,12);
      case 3->stack(rng.nextBoolean()?LANTERN:SOUL_LANTERN,3,6);
      default->rng.nextBoolean()?disc():new ItemStack(BELL);
    });
    if(chance(32)) out.add(switch(roll(Pool.COMFORT)){
      case 0->book(FROST_WALKER,2);
      case 1->book(EFFICIENCY,4);
      case 2->book(FORTUNE,2);
      case 3->book(FEATHER_FALLING,4);
      case 4->book(MENDING,1);
      case 6->book(STRIDER,count(1,3));
      default->new ItemStack(ENCHANTED_GOLDEN_APPLE);
    });
    for(int n=count(2,4);n>0;n--) out.add(switch(roll(Pool.CABIN_FILL)){
      case 0->stack(PAPER,3,8);
      case 1->stack(STRING,2,6);
      case 2->stack(SNOWBALL,4,10);
      case 3->stack(rng.nextBoolean()?STICK:SPRUCE_PLANKS,4,8);
      case 4->stack(rng.nextBoolean()?Scenery.vanillaBlock("white_wool").asItem():Scenery.RED_WOOL.asItem(),2,4);
      default->stack(GLASS_BOTTLE,2,4);
    });
    boxes(out,Pool.CABIN);
  }

  void gingerbread(List<ItemStack> out){
    if(on("gifts")) out.add(present(Pool.SLEIGH).wrap());
    for(int n=count(1,2);n>0;n--) out.add(switch(roll(Pool.CACHE)){
      case 0->currency(5,10);
      case 1->stack(GOLD_INGOT,5,10);
      case 2->stack(DIAMOND,2,4);
      case 3->stack(GOLDEN_APPLE,1,2);
      case 4->switch(rng.nextInt(4)){
        case 0->book(FORTUNE,2);
        case 1->book(EFFICIENCY,4);
        case 2->book(LOOTING,2);
        default->book(UNBREAKING,3);
      };
      default->new ItemStack(ENCHANTED_GOLDEN_APPLE);
    });
    for(int n=count(2,3);n>0;n--) out.add(switch(roll(Pool.SWEETS)){
      case 0->custom("gingerbread",4,8);
      case 1->custom("candy",3,6);
      case 2->custom("mandarin",3,6);
      case 3->drink(2,3);
      default->custom("pudding",1,2);
    });
    for(int n=count(2,3);n>0;n--) switch(roll(Pool.PANTRY)){
      case 0->out.add(stack(COCOA_BEANS,6,12));
      case 1->out.add(stack(rng.nextBoolean()?HONEY_BOTTLE:HONEYCOMB,3,5));
      case 2->out.add(stack(GOLDEN_CARROT,4,8));
      case 3->{out.add(stack(JUNGLE_SAPLING,1,2));out.add(stack(rng.nextBoolean()?BAMBOO:SUGAR_CANE,3,6));}
      default->out.add(rng.nextBoolean()?stack(PUMPKIN_PIE,2,3):new ItemStack(CAKE));
    }
    for(int n=count(2,4);n>0;n--) out.add(switch(roll(Pool.BAKERY_FILL)){
      case 0->stack(WHEAT,3,8);
      case 1->stack(SUGAR,3,7);
      case 2->stack(EGG,2,5);
      case 3->stack(BOWL,1,3);
      case 4->stack(GLASS_BOTTLE,2,4);
      default->stack(rng.nextBoolean()?PAPER:STICK,3,6);
    });
  }

  void road(List<ItemStack> out){
    for(int n=count(1,2);n>0;n--) out.add(stack(switch(roll(Pool.ROAD)){
      case 0->SNOWBALL;
      case 1->STRING;
      case 2->STICK;
      case 3->PAPER;
      default->COAL;
    },2,5));
  }

  void boxes(List<ItemStack> out,Pool pool){
    if (!on("gifts")) return;
    for(int n=count(1,2);n>0;n--) out.add(present(pool).wrap());
  }

  Parcel present(Pool pool) {
    var contents=new ArrayList<ItemStack>(3);
    String wish=pick(WISHES);
    switch(pool){
      case SLEIGH -> {
        switch(roll(pool)){
          case 0->Collections.addAll(contents,custom("mandarin",3,5),custom("candy",3,4),custom("gingerbread",2,3));
          case 1->Collections.addAll(contents,drink(2,3),custom("mandarin",3,4));
          case 2->Collections.addAll(contents,currency(6,12),paper(2,3),custom("candy",2,3));
          case 3->Collections.addAll(contents,boots(),drink(1,2),stack(LANTERN,5,8));
          case 4->Collections.addAll(contents,fireworks(8,15),candles(4,5),custom(pick(FOOD),1,2));
          case 5->Collections.addAll(contents,stack(IRON_INGOT,6,10),stack(GOLD_INGOT,6,10),stack(COAL,10,15));
          default->{
            wish="В следующем году веди себя лучше";
            Collections.addAll(contents,stack(COAL,8,10),new ItemStack(STICK));
            if(chance(15)) contents.add(new ItemStack(DIAMOND));
          }
        }
      }
      case CABIN -> {
        switch(roll(pool)){
          case 0->Collections.addAll(contents,stack(DIAMOND,3,5),stack(GOLD_INGOT,6,10),
              chance(15)?new ItemStack(EMERALD_BLOCK):stack(AMETHYST_SHARD,5,10));
          case 1->Collections.addAll(contents,custom("pudding",1,2),drink(2,3),new ItemStack(GOLDEN_APPLE));
          case 2->Collections.addAll(contents,stack(pick(List.of(CHERRY_SAPLING,JUNGLE_SAPLING,ACACIA_SAPLING)),1,3),
              stack(COCOA_BEANS,5,8),stack(rng.nextBoolean()?CACTUS:BAMBOO,3,5));
          case 3->Collections.addAll(contents,new ItemStack(chance(20)?DIAMOND_HORSE_ARMOR:SADDLE),new ItemStack(NAME_TAG),stack(GOLDEN_CARROT,3,5));
          case 4->Collections.addAll(contents,switch(rng.nextInt(6)){
            case 0->book(FROST_WALKER,2);
            case 1->book(EFFICIENCY,4);
            case 2->book(FORTUNE,count(2,3));
            case 3->book(PROTECTION,count(3,4));
            case 4->book(FEATHER_FALLING,count(3,4));
            default->book(SILK_TOUCH,1);
          },stack(EXPERIENCE_BOTTLE,8,14),drink(1,1));
          case 5->Collections.addAll(contents,currency(12,20),paper(5,8),custom(pick(FOOD),1,2));
          default->Collections.addAll(contents,disc(),trim(true),fireworks(8,8));
        }
      }
      case RESERVE -> {
        switch(roll(pool)){
          case 0->{
            var basket=new ArrayList<>(FOOD);
            Collections.shuffle(basket,rng);
            for(String key:basket.subList(0,3)) contents.add(custom(key,1,2));
          }
          case 1->Collections.addAll(contents,stack(DIAMOND,2,3),stack(GOLDEN_CARROT,5,8),stack(NAME_TAG,1,3));
          case 2->Collections.addAll(contents,new ItemStack(GOLDEN_APPLE),fireworks(8,13),paper(4,4));
          case 3->Collections.addAll(contents,winterBook(),stack(EXPERIENCE_BOTTLE,8,14));
          default->Collections.addAll(contents,currency(16,25),drink(1,2),paper(2,3));
        }
      }
      default->throw new IllegalArgumentException(pool.name());
    }
    return new Parcel("Санта","",wish,0,List.copyOf(contents),pick(WRAPS));
  }

  List<ItemStack> hanging(){
    return switch(roll(Pool.HANGING)){
      case 0->List.of(sweet(3,6));
      case 1->List.of(currency(4,8),paper(2,3));
      case 2->List.of(drink(2,3),custom("pudding",1,1));
      case 3->List.of(stack(IRON_INGOT,6,10),stack(COAL,4,6));
      case 4->List.of(rng.nextBoolean()?stack(GOLD_INGOT,5,9):stack(GOLDEN_CARROT,4,6));
      case 5->List.of(fireworks(6,12),candles(3,4),stack(PAPER,2,4));
      case 6->List.of(stack(EXPERIENCE_BOTTLE,6,12),stack(NAME_TAG,1,2));
      case 7->List.of(stack(DIAMOND,2,4));
      case 8->List.of(stack(GOLDEN_APPLE,1,2),stack(COCOA_BEANS,4,6));
      case 9->List.of(winterBook());
      case 10->List.of(stack(EMERALD_BLOCK,1,2));
      case 11->List.of(stack(NETHERITE_SCRAP,1,2));
      case 12->List.of(rng.nextBoolean()?book(MENDING,1):new ItemStack(ENCHANTED_GOLDEN_APPLE));
      case 13->List.of(new ItemStack(NETHERITE_INGOT));
      default->throw new IllegalStateException();
    };
  }
}
