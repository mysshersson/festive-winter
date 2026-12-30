package winter;

import static winter.Winter.*;
import static winter.EndgameConfig.C;
import static net.minecraft.world.InteractionResult.*;
import eu.pb4.polymer.core.api.item.SimplePolymerItem;
import eu.pb4.polymer.core.api.other.PolymerComponent;
import java.util.*;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

final class NordicItem extends SimplePolymerItem {
  static DataComponentType<CustomData> DATA;
  final String key, hint;
  final Item carrier;
  final Component title;
  static Component line(String text,int rgb){
    return Component.literal(text).withStyle(s->s.withColor(rgb).withItalic(false));
  }
  NordicItem(String key,String name,String hint,Item carrier,Properties props){
    super(props,carrier,true);
    this.key=key; this.hint=hint; this.carrier=carrier; title=line(name,0x80EBFF);
  }
  static void add(String key,String name,Item base,String hint){
    var id=ResourceKey.create(Registries.ITEM,Winter.id(key));
    boolean shard=key.equals("bifrost_shard");
    var props=new Item.Properties().setId(id).stacksTo(shard?64:1)
        .component(DataComponents.ITEM_NAME,line(name,0x80EBFF))
        .component(DataComponents.LORE,new ItemLore(List.of(line(hint,0xBAADFF))));
    if(key.equals("mimir_vessel"))props.component(DataComponents.LORE,new ItemLore(List.of(line(hint,0xBAADFF),line("▱".repeat(12)+"  0 / 1395 XP",0x91EAD0))));
    if(shard)props.component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE,true).rarity(Rarity.RARE);
    items.put(key,Registry.register(BuiltInRegistries.ITEM,id,new NordicItem(key,name,hint,base,props)));
  }
  static void register(){
    EndgameConfig.load();
    DATA=Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,id("nordic_data"),
        DataComponentType.<CustomData>builder().persistent(CustomData.CODEC).build());
    PolymerComponent.registerDataComponent(DATA);
    add("bifrost_shard","Осколок Биврёста",Items.PRISMARINE_SHARD,"Часть радужного моста, упавшая во время Фимбульветра");
    add("gleipnir_sack","Мешок Глейпнира",Items.DYED_BUNDLE.cyan(),"ПКМ по существу — забрать, по блоку — выпустить");
    add("heimdall_lantern","Фонарь Хеймдалля",Items.SOUL_LANTERN,"ПКМ — путь к дому • Shift + ПКМ по другу — привязать");
    add("hraesvelgr_rune","Руна Хресвельга",Items.BREEZE_ROD,"ПКМ — взмыть на северном ветру");
    add("mimir_vessel","Сосуд Мимира",Items.EXPERIENCE_BOTTLE,"ПКМ — вложить опыт • Shift + ПКМ — забрать");
    add("fimbulvetr_astrolabe","Астролябия Фимбульветра",Items.CLOCK,"Дважды нажмите ПКМ, чтобы призвать долгую зиму");
    UseEntityCallback.EVENT.register((player,level,hand,target,hit)->{
      if(!(player instanceof ServerPlayer p)||p.isSpectator())return PASS;
      if(target instanceof Interaction marker && BifrostFall.claim(p,marker))return SUCCESS;
      var stack=p.getItemInHand(hand);
      if(!(stack.getItem() instanceof NordicItem item))return PASS;
      var data=data(stack);
      if(item.key.equals("heimdall_lantern") && target instanceof ServerPlayer friend && p.isShiftKeyDown()){
        boolean clear=friend.getUUID().toString().equals(data.getStringOr("friend",""));
        if(clear){data.remove("friend");data.remove("label");}
        else {
          data.putString("friend",friend.getUUID().toString());
          data.putString("label",friend.getGameProfile().name());
        }
        item.write(stack,data);
        say(p,clear?"Привязка снята":"Фонарь запомнил друга");
        return SUCCESS;
      }
      if(item.key.equals("gleipnir_sack") && target instanceof Mob mob)
        return item.capture(p,stack,data,mob);
      return PASS;
    });
  }

  @Override public Component getName(ItemStack stack){
    return title;
  }

  @Override public void modifyBasePolymerItemStack(ItemStack out,ItemStack original,
      net.fabricmc.fabric.api.networking.v1.context.PacketContext ctx,HolderLookup.Provider lookup){
    out.set(DataComponents.ITEM_MODEL,BuiltInRegistries.ITEM.getKey(carrier));
    out.set(DataComponents.ITEM_NAME,title);
    out.set(DataComponents.LORE,original.get(DataComponents.LORE));
    out.remove(DataComponents.CONSUMABLE);
  }
  static CompoundTag data(ItemStack stack){return stack.getOrDefault(DATA,CustomData.EMPTY).copyTag();}
  void write(ItemStack stack,CompoundTag d){
    stack.set(DATA,CustomData.of(d));
    var lines=new ArrayList<Component>();
    lines.add(line(hint,0xBAADFF));
    if(d.contains("label"))lines.add(line(d.getStringOr("label",""),0x9DECEB));
    if(key.equals("mimir_vessel")){
      int xp=d.getIntOr("xp",0),n=xp*12/NordicRules.CAP;
      lines.add(line("▰".repeat(n)+"▱".repeat(12-n)+"  "+xp+" / 1395 XP",0x91EAD0));
    }
    stack.set(DataComponents.LORE,new ItemLore(lines));
  }
  void finish(ItemStack stack,CompoundTag d,int cd){
    d.putLong("ready",NordicRules.readyAt(now(),cd));write(stack,d);
  }
  static boolean ready(ServerPlayer p,CompoundTag d){
    long left=NordicRules.remaining(now(),d.getLongOr("ready",0));
    if(left>0)p.sendOverlayMessage(line("До готовности "+left+" с",0xBDD7FF));
    return left==0;
  }
  InteractionResult capture(ServerPlayer p,ItemStack stack,CompoundTag d,Mob mob){
    String type=BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString();
    if(stack.getCount()!=1||!ready(p,d)||d.contains("mob")||!mob.isAlive()||mob.isRemoved()||mob.isAggressive()
        ||mob instanceof TamableAnimal pet && pet.isTame() && !pet.isOwnedBy(p)
        ||mob instanceof Enemy||mob.getType().getCategory()==MobCategory.MONSTER
        ||mob.getType()==EntityTypes.ENDER_DRAGON||mob.getType()==EntityTypes.WITHER
        ||C.deny.contains(type)||!C.allow.isEmpty()&&!C.allow.contains(type)
        ||!p.mayInteract(p.level(),mob.blockPosition()))return FAIL;
    if(mob.isPassenger()||mob.isVehicle()||mob.isLeashed()||!Leashable.leashableLeashedTo(mob).isEmpty()){
      say(p,"Сначала снимите поводки и высадите пассажиров");return FAIL;
    }
    var out=TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING,p.registryAccess());
    if(!mob.save(out))return FAIL;
    d.put("mob",out.buildResult());
    d.putString("label",mob.getType().getDescription().getString()+
        (mob.hasCustomName()?" • "+mob.getName().getString():"")+" • "+mob.getHealth()+" HP");
    write(stack,d);
    mob.discard();
    return SUCCESS;
  }
  @Override public InteractionResult useOn(UseOnContext ctx){
    if(!key.equals("gleipnir_sack")||!(ctx.getPlayer() instanceof ServerPlayer p)||p.isSpectator())return PASS;
    var l=p.level();var stack=ctx.getItemInHand();var d=data(stack);
    var at=ctx.getClickedPos().relative(ctx.getClickedFace());
    if(!d.contains("mob")||!ready(p,d)||!l.isInWorldBounds(at)||!p.mayInteract(l,at)
        ||!l.getBlockState(at.below()).isFaceSturdy(l,at.below(),Direction.UP))return FAIL;
    var tag=d.getCompoundOrEmpty("mob").copy();
    tag.remove(Entity.TAG_PASSENGERS);
    var entity=EntityType.loadEntityRecursive(tag,l,new EntitySpawnRequest(EntitySpawnReason.LOAD,false),EntityProcessor.NOP);
    if(!(entity instanceof Mob mob))return FAIL;
    mob.setPos(Vec3.atBottomCenterOf(at));mob.setDeltaMovement(Vec3.ZERO);mob.resetFallDistance();
    var box=mob.getBoundingBox();
    if(!l.isInWorldBounds(BlockPos.containing(box.maxX,box.maxY,box.maxZ))||!l.getWorldBorder().isWithinBounds(box)||!l.noCollision(mob)||l.containsAnyLiquid(box)
        ||!l.getEntitiesOfClass(LivingEntity.class,box).isEmpty()||!l.addFreshEntity(mob)){
      say(p,"Недостаточно места для выпуска");return FAIL;
    }
    d.remove("mob");d.remove("label");finish(stack,d,C.sackSeconds);return SUCCESS;
  }

  @Override public InteractionResult use(Level level,Player player,InteractionHand hand){
    if(!(player instanceof ServerPlayer p)||p.isSpectator())return PASS;
    var stack=p.getItemInHand(hand);var d=data(stack);
    if(!ready(p,d))return FAIL;
    return switch(key){
      case "heimdall_lantern" -> guide(p,stack,d);
      case "mimir_vessel" -> vessel(p,stack,d);
      case "fimbulvetr_astrolabe" -> FimbulvetrManager.confirm(p);
      case "hraesvelgr_rune" -> {
        var v=p.getDeltaMovement();
        p.setDeltaMovement(v.x,C.launchSpeed,v.z);p.syncVelocity=true;p.resetFallDistance();
        Frost.protect(p);
        level.playSound(null,p.blockPosition(),SoundEvents.BREEZE_WHIRL,SoundSource.PLAYERS,1,1);
        for(int i=0;i<36;i++)p.level().sendParticles(ParticleTypes.SNOWFLAKE,
            p.getX()+Math.cos(i*.35),p.getY()+i*.08,p.getZ()+Math.sin(i*.35),1,0,0,0,.03);
        finish(stack,d,C.runeSeconds);yield SUCCESS;
      }
      default -> PASS;
    };
  }
  InteractionResult guide(ServerPlayer p,ItemStack stack,CompoundTag d){
    var l=p.level();var s=l.getServer();
    Vec3 dest;
    if(d.contains("friend")){
      var friend=s.getPlayerList().getPlayer(UUID.fromString(d.getStringOr("friend","")));
      if(friend==null||friend.level()!=l){say(p,"Друг сейчас не в этом мире");return FAIL;}
      dest=friend.position();
    }else{
      if(l!=s.overworld())return FAIL;
      var opened=WinterState.of(s).opened;
      var sites=Landmarks.of(l).sites;
      var near=List.of("viking","gingerbread").stream().flatMap(k->sites.get(k).values().stream())
          .filter(pos->!opened.contains(pos.asLong())).min(Comparator.comparingDouble(pos->pos.distSqr(p.blockPosition())));
      if(near.isEmpty()){say(p,"Не найдено неоткрытых домов");return FAIL;}
      dest=Vec3.atCenterOf(near.get());
    }
    var dir=dest.subtract(p.position()).normalize();
    for(int i=1;i<=C.trailLength*3;i++){
      var v=p.getEyePosition().add(dir.scale(i/3.)).add(0,-.4,0);
      l.sendParticles(i%3==0?ParticleTypes.END_ROD:ParticleTypes.SNOWFLAKE,v.x,v.y,v.z,1,.04,.04,.04,0);
    }
    finish(stack,d,C.lanternSeconds);return SUCCESS;
  }
  InteractionResult vessel(ServerPlayer p,ItemStack stack,CompoundTag d){
    int stored=Math.clamp(d.getIntOr("xp",0),0,NordicRules.CAP);
    long xp=NordicRules.xp(p.experienceLevel,Math.round(p.experienceProgress*p.getXpNeededForNextLevel()));
    if(xp>Integer.MAX_VALUE)return FAIL;
    int amount=NordicRules.transfer(stored,xp,p.isShiftKeyDown());
    if(amount==0)return FAIL;
    int left=(int)xp-amount,lo=0,hi=21864;
    while(lo+1<hi){
      int mid=(lo+hi)/2;
      if(NordicRules.xp(mid,0)<=left)lo=mid;else hi=mid;
    }
    p.setExperienceLevels(lo);
    p.setExperiencePoints((int)(left-NordicRules.xp(lo,0)));
    p.totalExperience=left;
    d.putInt("xp",stored+amount);finish(stack,d,C.vesselSeconds);
    return SUCCESS;
  }
}


