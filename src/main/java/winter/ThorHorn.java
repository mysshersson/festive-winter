package winter;

import static winter.Winter.*;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import eu.pb4.polymer.core.api.item.SimplePolymerItem;
import eu.pb4.polymer.core.api.other.PolymerComponent;
import java.util.*;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.tags.TagKey;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;
import net.minecraft.world.level.Level;

public final class ThorHorn extends SimplePolymerItem {
  static final int CAPACITY=9;
  static final TagKey<Item> DRINKS=TagKey.create(Registries.ITEM,id("horn_drinks"));
  static final Consumable SIP=Consumables.defaultDrink().consumeSeconds(1f).build();
  static DataComponentType<Fill> FILL;

  // A single portion is a template, never the stack held in the off hand.
  record Fill(ItemStack drink,int charges) {
    static final Codec<Fill> CODEC=RecordCodecBuilder.create(i->i.group(
        ItemStack.CODEC.fieldOf("drink").forGetter(Fill::drink),
        Codec.intRange(1,CAPACITY).fieldOf("charges").forGetter(Fill::charges)).apply(i,Fill::new));
    Fill {
      if(charges<1||charges>CAPACITY||drink.isEmpty())throw new IllegalArgumentException("Invalid horn fill");
      drink=drink.copyWithCount(1);
    }
  }

  private ThorHorn(Properties props){super(props,Items.HONEY_BOTTLE,true);}

  static void register(){
    FILL=Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,id("horn_fill"),
        DataComponentType.<Fill>builder().persistent(Fill.CODEC).build());
    PolymerComponent.registerDataComponent(FILL);
    var key=ResourceKey.create(Registries.ITEM,id("thor_horn"));
    var props=new Item.Properties().setId(key).stacksTo(1);
    items.put("thor_horn",Registry.register(BuiltInRegistries.ITEM,key,new ThorHorn(props)));
  }

  public static boolean legendaryName(String name){
    return name != null && "Gjallarhorn".equalsIgnoreCase(name.strip());
  }

  public static boolean renamed(ItemStack input, String next){
    if (!input.is(items.get("thor_horn")) || !legendaryName(next)) return false;
    var previous = input.get(DataComponents.CUSTOM_NAME);
    return previous == null || !legendaryName(previous.getString());
  }

  public static boolean isGjallarhorn(ItemStack horn){
    var name=horn.get(DataComponents.CUSTOM_NAME);
    return name!=null && legendaryName(name.getString());
  }

  public static SoundEvent hornSound(ItemStack horn){
    // Default Thor's Horn uses Seek (2); Gjallarhorn uses Call / "Зов" (5).
    return SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(isGjallarhorn(horn)?5:2).value();
  }

  public static void awardRename(ServerPlayer player){
    var adv = player.level().getServer().getAdvancements().get(id("explore/gjallarhorn"));
    if (adv != null) player.getAdvancements().award(adv,"rename");
    player.level().playSound(null,player.blockPosition(),
        SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(5).value(),SoundSource.PLAYERS,.85f,1.0f);
  }

  static int charges(ItemStack horn){
    var fill=horn.get(FILL);
    return fill==null?0:fill.charges();
  }

  @Override public Component getName(ItemStack stack){
    return Component.translatableWithFallback("item.festive_winter.thor_horn","Рог Тора")
        .withStyle(s->s.withColor(0xFFD572).withItalic(false));
  }

  @Override public void modifyBasePolymerItemStack(ItemStack out,ItemStack original,
      PacketContext ctx,HolderLookup.Provider lookup){
    var fill=original.get(FILL);
    out.remove(DataComponents.FOOD);
    out.remove(DataComponents.USE_REMAINDER);
    if(fill==null)out.remove(DataComponents.CONSUMABLE);
    else out.set(DataComponents.CONSUMABLE,SIP);
    var name=original.get(DataComponents.CUSTOM_NAME);
    boolean special=name!=null && legendaryName(name.getString());
    out.set(DataComponents.ITEM_MODEL,id(special ? "gjallarhorn" : "thor_horn"));
    out.set(DataComponents.ITEM_NAME,Component.translatableWithFallback(
        "item.festive_winter.thor_horn","Рог Тора").withColor(0xFFD572));
    if(name==null) out.remove(DataComponents.CUSTOM_NAME);
    else out.set(DataComponents.CUSTOM_NAME,name);
    var label=Component.literal("Содержимое: ");
    if(fill==null)label.append("пусто");
    else if(fill.drink().is(items.get("cocoa")))label.append("Горячее какао");
    else label.append(fill.drink().getHoverName());
    out.set(DataComponents.LORE,new ItemLore(List.of(
        Component.literal("Заряды: "+charges(original)+"/"+CAPACITY).withColor(0x7DE8FF),
        label.withColor(0xE2D9CA),
        Component.literal("Shift + ПКМ — перелить из второй руки").withColor(0xB8B8B8),
        Component.literal("ПКМ — выпить • +15% к длительности усилений").withColor(0x90EEB1))));
  }

  private static boolean accepts(ItemStack stack){
    if(stack.isEmpty() || !stack.is(DRINKS))return false;
    // Allow any tagged bottled drink (including optional TavernBrew drinks); exclude horns and containers.
    if(stack.is(items.get("thor_horn"))
        || stack.has(DataComponents.CONTAINER)
        || stack.has(DataComponents.BUNDLE_CONTENTS))return false;
    var c=stack.get(DataComponents.CONSUMABLE);
    return c!=null && c.animation()==ItemUseAnimation.DRINK;
  }

  static boolean sameDrink(ItemStack stored,ItemStack incoming){
    if(ItemStack.isSameItemSameComponents(stored,incoming))return true;
    if(stored.getItem()!=incoming.getItem())return false;
    // Vanilla potions/drinks keep strict component equality (different potion effects never mix).
    var id=BuiltInRegistries.ITEM.getKey(stored.getItem());
    if("minecraft".equals(id.getNamespace()))return false;
    // Custom bottled drinks (e.g. TavernBrew): allow pouring matching recipe/tier/star bottles
    // even if minor metadata (brewQuality/agedSeconds/brewerUuid) differs between batches.
    return Objects.equals(stored.get(DataComponents.CUSTOM_NAME),incoming.get(DataComponents.CUSTOM_NAME))
        && Objects.equals(stored.get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE),incoming.get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE))
        && Objects.equals(stored.get(DataComponents.POTION_CONTENTS),incoming.get(DataComponents.POTION_CONTENTS))
        && Objects.equals(stored.get(DataComponents.CONSUMABLE),incoming.get(DataComponents.CONSUMABLE));
  }

  static boolean pour(ServerPlayer p,ItemStack horn){
    var drink=p.getOffhandItem();
    if(!horn.is(items.get("thor_horn")) || horn.getCount()!=1 || !accepts(drink))return false;
    var old=horn.get(FILL);
    if(old!=null && (old.charges()>=CAPACITY || !sameDrink(old.drink(),drink)))return false;
    horn.set(FILL,new Fill(drink,charges(horn)+1));
    horn.set(DataComponents.CONSUMABLE,SIP);
    drink.shrink(1);
    var bottle=new ItemStack(Items.GLASS_BOTTLE);
    if(drink.isEmpty())p.setItemInHand(InteractionHand.OFF_HAND,bottle);
    else give(p,bottle);
    return true;
  }

  @Override public InteractionResult use(Level l,Player player,InteractionHand hand){
    if(!(player instanceof ServerPlayer p))return InteractionResult.PASS;
    var horn=p.getItemInHand(hand);
    if(p.isShiftKeyDown() && hand==InteractionHand.MAIN_HAND){
      if(!pour(p,horn)){
        say(p,charges(horn)==CAPACITY?"Рог полон.":"Во второй руке нужен такой же напиток в бутылке.");
        return InteractionResult.FAIL;
      }
      l.playSound(null,p.blockPosition(),SoundEvents.BOTTLE_FILL,SoundSource.PLAYERS,.6f,.85f);
      return InteractionResult.SUCCESS;
    }
    var fill=horn.get(FILL);
    if(fill==null || !accepts(fill.drink()))return InteractionResult.FAIL;
    if(fill.drink().is(items.get("cocoa")) && !on("festive_food"))return InteractionResult.FAIL;
    p.startUsingItem(hand);
    return InteractionResult.CONSUME;
  }

  @Override public ItemStack finishUsingItem(ItemStack horn,Level l,LivingEntity entity){
    var fill=horn.get(FILL);
    if(!(entity instanceof ServerPlayer player) || fill==null || !accepts(fill.drink()))return horn;
    if(fill.drink().is(items.get("cocoa"))&&!on("festive_food"))return horn;
    if(fill.charges()==1){
      horn.remove(FILL);
      horn.remove(DataComponents.CONSUMABLE);
    } else horn.set(FILL,new Fill(fill.drink(),fill.charges()-1));

    var before=new HashMap<Holder<MobEffect>,MobEffectInstance>();
    for(var effect:player.getActiveEffects())if(effect.getEffect().value().isBeneficial())
      before.put(effect.getEffect(),new MobEffectInstance(effect));
    var portion=fill.drink().copyWithCount(1);
    // The container was already returned when filling.
    portion.remove(DataComponents.USE_REMAINDER);
    portion.finishUsingItem(l,player);
    for(var effect:List.copyOf(player.getActiveEffects())){
      var key=effect.getEffect();
      if(!key.value().isBeneficial() || key.value().isInstantaneous() || effect.isInfiniteDuration())continue;
      var old=before.get(key);
      if(old!=null && old.getAmplifier()==effect.getAmplifier() && old.getDuration()==effect.getDuration())continue;
      int duration=(int)Math.min(Integer.MAX_VALUE,Math.round(effect.getDuration()*1.15d));
      player.addEffect(new MobEffectInstance(key,duration,effect.getAmplifier(),effect.isAmbient(),
          effect.isVisible(),effect.showIcon()));
    }
    boolean gjallar=isGjallarhorn(horn);
    l.playSound(null,player.blockPosition(),hornSound(horn),SoundSource.PLAYERS,gjallar?.95f:.65f,gjallar?1.0f:.8f);
    l.playSound(null,player.blockPosition(),SoundEvents.LIGHTNING_BOLT_THUNDER,SoundSource.PLAYERS,.12f,.85f);
    return horn;
  }
}
