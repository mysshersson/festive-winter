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
  enum Pool {
    FEAST(30,25,25,20), NORTH(25,20,20,20,15), TROPHY(40,35,25),
    WORKSHOP(30,30,20,20), UTILITY(25,25,25,15,10), COMFORT(30,25,20,18,7),
    SWEETS(30,25,20,15,10), PANTRY(30,20,20,20,10), WARM(35,25,20,20),
    SLEIGH(22,18,16,14,12,10,8), CABIN(20,18,16,15,13,10,8), RESERVE(30,25,20,15,10),
    HANGING(200,150,100,100,100,90,80,50,40,30,20,15,15,10);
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
      case 0->book(FEATHER_FALLING,3);
      case 1->book(FROST_WALKER,2);
      case 2->book(UNBREAKING,3);
      default->book(EFFICIENCY,3);
    };
  }
  private ItemStack horn(){
    var key=pick(List.of(Instruments.PONDER_GOAT_HORN,Instruments.SING_GOAT_HORN,
        Instruments.SEEK_GOAT_HORN,Instruments.FEEL_GOAT_HORN,Instruments.ADMIRE_GOAT_HORN,
        Instruments.CALL_GOAT_HORN,Instruments.YEARN_GOAT_HORN,Instruments.DREAM_GOAT_HORN));
    return InstrumentItem.create(GOAT_HORN,level.registryAccess().lookupOrThrow(Registries.INSTRUMENT).getOrThrow(key));
  }

  void viking(List<ItemStack> out){
    for(int n=count(2,3);n>0;n--) out.add(switch(roll(Pool.FEAST)){
      case 0->stack(HONEY_BOTTLE,2,4);
      case 1->stack(HONEYCOMB,2,5);
      case 2->stack(SWEET_BERRIES,4,8);
      default->stack(BARREL,1,2);
    });
    for(int n=count(1,2);n>0;n--) out.add(switch(roll(Pool.NORTH)){
      case 0->horn();
      case 1->boots();
      case 2->enchant(SHIELD,UNBREAKING,count(1,2));
      case 3->stack(GOLD_INGOT,3,6);
      default->new ItemStack(rng.nextBoolean()?COMPASS:SPYGLASS);
    });
    if(chance(18)) switch(roll(Pool.TROPHY)){
      case 0->{
        out.add(new ItemStack(CROSSBOW));
        var arrows=PotionContents.createItemStack(TIPPED_ARROW,Potions.SLOWNESS);
        arrows.setCount(count(4,8));
        out.add(arrows);
      }
      case 1->out.add(trim(false));
      default->out.add(rng.nextBoolean()?book(LOYALTY,count(2,3)):book(CHANNELING,1));
    }
  }

  void cabin(List<ItemStack> out){
    for(int n=count(2,3);n>0;n--) out.add(switch(roll(Pool.WORKSHOP)){
      case 0->paper(3,6);
      case 1->currency(4,10);
      case 2->custom("mandarin",3,6);
      default->drink(1,2);
    });
    for(int n=count(1,2);n>0;n--) out.add(switch(roll(Pool.UTILITY)){
      case 0->stack(NAME_TAG,1,2);
      case 1->rng.nextBoolean()?new ItemStack(SADDLE):new ItemStack(LEAD,2);
      case 2->fireworks(4,8);
      case 3->stack(rng.nextBoolean()?LANTERN:SOUL_LANTERN,2,4);
      default->rng.nextBoolean()?disc():new ItemStack(BELL);
    });
    if(chance(25)) out.add(switch(roll(Pool.COMFORT)){
      case 0->book(FROST_WALKER,2);
      case 1->book(EFFICIENCY,3);
      case 2->book(FORTUNE,count(1,2));
      case 3->book(FEATHER_FALLING,3);
      default->book(MENDING,1);
    });
    boxes(out,Pool.CABIN);
  }

  void gingerbread(List<ItemStack> out){
    for(int n=count(2,3);n>0;n--) out.add(switch(roll(Pool.SWEETS)){
      case 0->custom("gingerbread",3,6);
      case 1->custom("candy",2,4);
      case 2->custom("mandarin",2,5);
      case 3->drink(1,2);
      default->custom("pudding",1,1);
    });
    for(int n=count(2,3);n>0;n--) out.add(switch(roll(Pool.PANTRY)){
      case 0->stack(COCOA_BEANS,4,10);
      case 1->stack(SUGAR,4,8);
      case 2->stack(rng.nextBoolean()?HONEY_BOTTLE:HONEYCOMB,2,4);
      case 3->rng.nextBoolean()?stack(COOKIE,4,8):stack(PUMPKIN_PIE,1,2);
      default->new ItemStack(CAKE);
    });
    if(chance(40)) switch(roll(Pool.WARM)){
      case 0->out.add(stack(GOLDEN_CARROT,3,6));
      case 1->out.add(candles(3,6));
      case 2->out.add(new ItemStack(GOLDEN_APPLE));
      default->{out.add(stack(JUNGLE_SAPLING,1,2));out.add(stack(rng.nextBoolean()?BAMBOO:SUGAR_CANE,2,4));}
    }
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
          case 0->Collections.addAll(contents,custom("mandarin",2,4),custom("candy",2,3),custom("gingerbread",2,2));
          case 1->Collections.addAll(contents,drink(1,2),custom("mandarin",2,3));
          case 2->Collections.addAll(contents,currency(4,8),stack(EMERALD,2,4),paper(2,2));
          case 3->Collections.addAll(contents,boots(),drink(1,1),stack(LANTERN,4,6));
          case 4->Collections.addAll(contents,fireworks(6,12),candles(3,4),custom(pick(FOOD),1,2));
          case 5->Collections.addAll(contents,stack(IRON_INGOT,4,8),stack(GOLD_INGOT,3,5),stack(COAL,8,12));
          default->{
            wish="В следующем году веди себя лучше";
            Collections.addAll(contents,stack(COAL,6,8),new ItemStack(STICK));
            if(chance(15)) contents.add(new ItemStack(DIAMOND));
          }
        }
      }
      case CABIN -> {
        switch(roll(pool)){
          case 0->Collections.addAll(contents,stack(DIAMOND,2,4),stack(GOLD_INGOT,4,6),
              chance(15)?new ItemStack(EMERALD_BLOCK):stack(AMETHYST_SHARD,4,8));
          case 1->Collections.addAll(contents,custom("pudding",1,1),drink(2,2),new ItemStack(GOLDEN_APPLE));
          case 2->Collections.addAll(contents,stack(pick(List.of(CHERRY_SAPLING,JUNGLE_SAPLING,ACACIA_SAPLING)),1,2),
              stack(COCOA_BEANS,4,6),stack(rng.nextBoolean()?CACTUS:BAMBOO,2,4));
          case 3->Collections.addAll(contents,new ItemStack(chance(20)?DIAMOND_HORSE_ARMOR:SADDLE),new ItemStack(NAME_TAG),stack(GOLDEN_CARROT,2,4));
          case 4->Collections.addAll(contents,switch(rng.nextInt(4)){
            case 0->book(FROST_WALKER,2);
            case 1->book(EFFICIENCY,3);
            case 2->book(FORTUNE,2);
            default->book(SILK_TOUCH,1);
          },stack(EXPERIENCE_BOTTLE,6,10),drink(1,1));
          case 5->Collections.addAll(contents,currency(10,16),paper(4,6),custom(pick(FOOD),1,2));
          default->Collections.addAll(contents,disc(),trim(true),fireworks(6,6));
        }
      }
      case RESERVE -> {
        switch(roll(pool)){
          case 0->{
            var basket=new ArrayList<>(FOOD);
            Collections.shuffle(basket,rng);
            for(String key:basket.subList(0,3)) contents.add(custom(key,1,1));
          }
          case 1->Collections.addAll(contents,stack(DIAMOND,1,2),stack(GOLDEN_CARROT,4,6),stack(NAME_TAG,1,2));
          case 2->Collections.addAll(contents,new ItemStack(GOLDEN_APPLE),fireworks(6,10),paper(3,3));
          case 3->Collections.addAll(contents,winterBook(),new ItemStack(EXPERIENCE_BOTTLE,6));
          default->Collections.addAll(contents,currency(12,20),drink(1,1),new ItemStack(EMERALD,2));
        }
      }
      default->throw new IllegalArgumentException(pool.name());
    }
    return new Parcel("Санта","",wish,0,List.copyOf(contents),pick(WRAPS));
  }

  List<ItemStack> hanging(){
    return switch(roll(Pool.HANGING)){
      case 0->List.of(sweet(2,4));
      case 1->List.of(currency(2,5),paper(1,2));
      case 2->List.of(fireworks(4,8),candles(2,3));
      case 3->List.of(rng.nextBoolean()?stack(IRON_INGOT,3,6):stack(COAL,6,10));
      case 4->List.of(drink(1,2));
      case 5->List.of(rng.nextBoolean()?stack(GOLD_INGOT,3,6):stack(GOLDEN_CARROT,2,4));
      case 6->List.of(stack(EXPERIENCE_BOTTLE,4,8),rng.nextBoolean()?new ItemStack(NAME_TAG):stack(EMERALD,2,4));
      case 7->List.of(stack(DIAMOND,1,3));
      case 8->List.of(new ItemStack(GOLDEN_APPLE),stack(COCOA_BEANS,3,5));
      case 9->List.of(winterBook());
      case 10->List.of(new ItemStack(EMERALD_BLOCK),currency(6,10));
      case 11->List.of(new ItemStack(NETHERITE_SCRAP));
      case 12->List.of(rng.nextBoolean()?book(MENDING,1):new ItemStack(ENCHANTED_GOLDEN_APPLE));
      case 13->List.of(new ItemStack(NETHERITE_INGOT));
      default->throw new IllegalStateException();
    };
  }
}
