package winter;

import static winter.Winter.*;
import static winter.EndgameConfig.C;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.*;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

final class BifrostFall {
  static final String TAG="festive_winter.bifrost";

  // 7-band Norse Rainbow Bridge palette (pre-allocated for zero per-second GC churn)
  static final int[] RAINBOW_RGB={
      0xFF3B5C, // Ruby red
      0xFF8C24, // Amber orange
      0xFFE047, // Solar gold
      0x3BFF8C, // Aurora emerald
      0x2CE6FF, // Bifrost cyan
      0x4D7CFF, // Deep sapphire
      0xC76BFF  // Astral violet
  };
  static final DustParticleOptions[] BEAM_DUST=new DustParticleOptions[RAINBOW_RGB.length];
  static final DustParticleOptions[] RING_DUST=new DustParticleOptions[RAINBOW_RGB.length];
  static final DustColorTransitionOptions[] FLOW_DUST=new DustColorTransitionOptions[RAINBOW_RGB.length];
  static final ColorParticleOption BIFROST_FLASH=ColorParticleOption.create(ParticleTypes.FLASH,0.45f,0.92f,1.0f);
  static final ColorParticleOption SHARD_FLASH=ColorParticleOption.create(ParticleTypes.FLASH,0.85f,0.52f,1.0f);

  static {
    for(int i=0;i<RAINBOW_RGB.length;i++){
      int next=RAINBOW_RGB[(i+1)%RAINBOW_RGB.length];
      BEAM_DUST[i]=new DustParticleOptions(RAINBOW_RGB[i],2.1f);
      RING_DUST[i]=new DustParticleOptions(RAINBOW_RGB[i],1.55f);
      FLOW_DUST[i]=new DustColorTransitionOptions(RAINBOW_RGB[i],next,2.2f);
    }
  }

  record Marker(Interaction entity,long expires,int shards){}
  final Map<UUID,Marker> markers=new HashMap<>();
  final NordicRules.Budget budget=new NordicRules.Budget(Math.random()<C.secondShardChance);
  int pulsePhase=0;

  boolean capped(){return C.shardDropMode==EndgameConfig.Mode.PER_EVENT_CAP;}

  int interval(){return ThreadLocalRandom.current().nextInt(C.fallMinSeconds,C.fallMaxSeconds+1);}

  static Item reward(Map<String,Integer> weights){
    if(weights==null||weights.isEmpty())return null;
    // Strict vanilla namespace, including when a server overrides loot weights.
    long total=0;Item result=null;
    for(var e:weights.entrySet()){
      if(!NordicRules.vanillaReward(e.getKey())||e.getValue()==null||e.getValue()<=0)continue;
      var item=BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(e.getKey()));
      if(item==null||item==Items.AIR)continue;
      total+=e.getValue();
      if(ThreadLocalRandom.current().nextLong(total)<e.getValue())result=item;
    }
    return result;
  }

  /**
   * Computes stack count for a Bifrost reward item so rare treasures drop 1x while
   * resources and common/junk items drop satisfying small stacks.
   */
  static int stackCountFor(Item item){
    var rng=ThreadLocalRandom.current();
    if(item==Items.SNOWBALL||item==Items.STICK||item==Items.IRON_NUGGET||item==Items.GOLD_NUGGET)
      return rng.nextInt(4,9);
    if(item==Items.COAL||item==Items.SWEET_BERRIES||item==Items.QUARTZ||item==Items.BONE||item==Items.STRING
        ||item==Items.ROTTEN_FLESH||item==Items.ICE)
      return rng.nextInt(2,6);
    if(item==Items.EXPERIENCE_BOTTLE||item==Items.AMETHYST_SHARD||item==Items.PRISMARINE_CRYSTALS
        ||item==Items.PRISMARINE_SHARD||item==Items.GLOWSTONE_DUST||item==Items.COPPER_INGOT
        ||item==Items.PACKED_ICE||item==Items.GLOW_BERRIES||item==Items.IRON_INGOT||item==Items.GOLD_INGOT)
      return rng.nextInt(2,5);
    if(item==Items.EMERALD)return rng.nextInt(1,3);
    return 1;
  }

  /**
   * Always returns at least one guaranteed reward stack (valuable or junk/common fallback),
   * so claiming any Bifrost never yields an empty drop even if config tables are modified.
   */
  static List<ItemStack> rollGuaranteedLoot(
      Map<String,Integer> valuablePool,
      Map<String,Integer> junkPool,
      double valuableChance,
      Random rng
  ){
    var drops=new ArrayList<ItemStack>(2);
    boolean rollValuable=rng.nextDouble()<Math.clamp(valuableChance,0.0,1.0);
    Item primary=rollValuable?reward(valuablePool):reward(junkPool);
    if(primary==null)primary=rollValuable?reward(junkPool):reward(valuablePool);
    if(primary==null)primary=Items.SNOWBALL;
    drops.add(new ItemStack(primary,stackCountFor(primary)));

    // On a valuable hit, also toss in a small common winter keepsake 50% of the time for rich loot feel
    if(rollValuable && rng.nextBoolean()){
      Item bonus=reward(junkPool);
      if(bonus!=null && bonus!=primary){
        drops.add(new ItemStack(bonus,Math.max(1,stackCountFor(bonus)/2)));
      }
    }
    return drops;
  }

  static Component rainbowTitle(String text){
    var root=Component.empty();
    int len=text.length();
    for(int i=0;i<len;i++){
      int rgb=RAINBOW_RGB[(i*RAINBOW_RGB.length/Math.max(1,len))%RAINBOW_RGB.length];
      root.append(Component.literal(String.valueOf(text.charAt(i)))
          .withStyle(s->s.withColor(rgb).withItalic(false).withBold(true)));
    }
    return root;
  }

  void spawn(ServerLevel l,long elapsed,long duration){
    var players=new ArrayList<>(l.players().stream().filter(p->p.isAlive()&&!p.isSpectator()
        &&l.canSeeSky(p.blockPosition().above())).toList());
    Collections.shuffle(players);
    var random=ThreadLocalRandom.current();
    while(!players.isEmpty()){
      var first=players.removeLast();
      Vec3 sum=first.position();int count=1;
      for(var it=players.iterator();it.hasNext();){
        var p=it.next();
        if(p.distanceToSqr(first)<=(double)C.clusterRadius*C.clusterRadius){
          sum=sum.add(p.position());count++;it.remove();
        }
      }
      var center=sum.scale(1./count);
      for(int i=0;i<C.targetAttempts;i++){
        double angle=random.nextDouble()*2*Math.PI;
        int r=random.nextInt(C.minDistance,C.maxDistance+1);
        var col=BlockPos.containing(center.x+Math.cos(angle)*r,center.y,center.z+Math.sin(angle)*r);
        if(!l.hasChunkAt(col))continue;
        var pos=l.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,col);
        if(l.getBlockState(pos.below()).is(Blocks.SNOW))pos=pos.below();
        var ground=l.getBlockState(pos.below());
        if(ground.is(Blocks.MAGMA_BLOCK)||ground.is(Blocks.CACTUS)||ground.is(Blocks.CAMPFIRE)
            ||ground.is(Blocks.SOUL_CAMPFIRE)||!l.isInWorldBounds(pos.above())||!l.getWorldBorder().isWithinBounds(pos)
            ||!ground.isFaceSturdy(l,pos.below(),Direction.UP)||!ground.getFluidState().isEmpty()
            ||!l.getFluidState(pos).isEmpty()||!l.getBlockState(pos).getCollisionShape(l,pos).isEmpty()
            ||!l.isEmptyBlock(pos.above())||!l.canSeeSky(pos.above())||!first.mayInteract(l,pos))continue;
        if(place(l,pos,elapsed,duration))break;
      }
    }
  }

  boolean place(ServerLevel l,BlockPos pos,long elapsed,long duration){
    var m=new Interaction(EntityTypes.INTERACTION,l);
    m.setPos(Vec3.atBottomCenterOf(pos));m.addTag(TAG);m.setGlowingTag(true);
    m.setCustomName(rainbowTitle("✦ Биврёст • ПКМ"));m.setCustomNameVisible(true);
    // Mark before addFreshEntity so the synchronous load callback recognizes a new marker.
    long expires=now()+C.markerSeconds;
    markers.put(m.getUUID(),new Marker(m,expires,0));
    if(!l.addFreshEntity(m)){markers.remove(m.getUUID());return false;}
    int shards=capped()?budget.assign(elapsed,duration):
        Math.random()<C.shardChance?(Math.random()<C.secondShardChance?2:1):0;
    markers.put(m.getUUID(),new Marker(m,expires,shards));
    if(shards>0)m.setCustomName(rainbowTitle("✦ Осколок Биврёста • ПКМ"));
    l.playSound(null,pos,SoundEvents.BEACON_POWER_SELECT,SoundSource.BLOCKS,5,1.1f);
    l.playSound(null,pos,SoundEvents.FIREWORK_ROCKET_TWINKLE,SoundSource.BLOCKS,3.5f,1.2f);
    beam(l,m,true,shards>0,0);
    return true;
  }

  static void beam(ServerLevel l,Interaction m,boolean full){
    beam(l,m,full,false,0);
  }

  private static final double BEAM_VIEW_RANGE_SQ=160.0*160.0;

  static boolean hasViewer(ServerLevel l,double x,double z){
    for(var p:l.players()){
      double dx=p.getX()-x,dz=p.getZ()-z;
      if(dx*dx+dz*dz<=BEAM_VIEW_RANGE_SQ)return true;
    }
    return false;
  }

  static void beam(ServerLevel l,Interaction m,boolean full,boolean hasShards,int phase){
    double x=m.getX(),y0=m.getY(),z=m.getZ();
    int colors=RAINBOW_RGB.length;
    var perf=PerformanceGuard.mode;
    int step=full?2:(perf==PerformanceGuard.Mode.NORMAL?3
        :(perf==PerformanceGuard.Mode.REDUCED?4:6));
    int bandCount=full?2:(perf==PerformanceGuard.Mode.NORMAL?2:1);

    // 1. Shimmering rainbow bridge pillar + dual helix ribbons (dense particles, fewer packets)
    for(int y=C.beamHeight;y>0;y-=step){
      int colorIdx=Math.floorMod(y/2+phase,colors);
      double angle=(y*0.42)+(phase*0.55);
      double radius=0.52;
      double ox=Math.cos(angle)*radius;
      double oz=Math.sin(angle)*radius;

      // Primary flowing rainbow band
      l.sendParticles(FLOW_DUST[colorIdx],true,true,x+ox,y0+y,z+oz,bandCount,0.12,0.28,0.12,0.0);
      // Secondary counter-spiral rainbow band (alternating heights on NORMAL/spawn)
      if((full||perf==PerformanceGuard.Mode.NORMAL)&&((y/step)&1)==0){
        int oppIdx=(colorIdx+3)%colors;
        l.sendParticles(BEAM_DUST[oppIdx],true,true,x-ox,y0+y,z-oz,bandCount,0.1,0.24,0.1,0.0);
      }
      // Bright falling starlight core every 6 blocks
      if(y%6==0){
        l.sendParticles((y%12==0)?ParticleTypes.END_ROD:ParticleTypes.SNOWFLAKE,true,true,
            x,y0+y,z,0,0,-1,0,.32);
      }
    }

    // 2. Rotating rainbow rune halo around the base (skipped on MINIMAL except spawn burst)
    if(full||perf!=PerformanceGuard.Mode.MINIMAL){
      int ringPoints=full?7:(perf==PerformanceGuard.Mode.NORMAL?7:5);
      int ringCount=full?2:1;
      double ringRadius=1.15;
      for(int i=0;i<ringPoints;i++){
        double a=(i*2.0*Math.PI/ringPoints)+(phase*0.35);
        int idx=Math.floorMod(i+phase,colors);
        l.sendParticles(RING_DUST[idx],true,false,
            x+Math.cos(a)*ringRadius,y0+0.25,z+Math.sin(a)*ringRadius,ringCount,0.06,0.08,0.06,0.0);
      }
    }

    // 3. Base shimmer + extra brilliance on shard-bearing Bifrosts & initial arrival flash
    if(full||perf!=PerformanceGuard.Mode.MINIMAL){
      l.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,x,y0+0.55,z,full?14:6,0.28,0.3,0.28,0.02);
      l.sendParticles(ParticleTypes.ENCHANT,x,y0+1.1,z,full?18:8,0.45,0.45,0.45,0.12);
    }
    if(hasShards&&(full||perf!=PerformanceGuard.Mode.MINIMAL)){
      l.sendParticles(ParticleTypes.ELECTRIC_SPARK,true,false,x,y0+0.9,z,full?16:8,0.4,0.5,0.4,0.08);
    }
    if(full){
      l.sendParticles(hasShards?SHARD_FLASH:BIFROST_FLASH,true,true,x,y0+1.4,z,1,0,0,0,0);
      l.sendParticles(ParticleTypes.FIREWORK,true,true,x,y0+1.2,z,20,0.45,0.6,0.45,0.12);
    }
  }

  static void loaded(Interaction m){
    var event=FimbulvetrManager.active;
    var old=event==null?null:event.falls.markers.get(m.getUUID());
    if(old==null||old.expires<=now())m.discard();
    else if(old.entity!=m)event.falls.markers.put(m.getUUID(),new Marker(m,old.expires,old.shards));
  }

  static boolean claim(ServerPlayer p,Interaction m){
    var event=FimbulvetrManager.active;
    if(event==null||now()>=event.end||!m.entityTags().contains(TAG)||p.level()!=m.level()||!p.isAlive()
        ||!p.isWithinEntityInteractionRange(m,0))return false;
    var mark=event.falls.markers.remove(m.getUUID());
    if(mark==null)return false;
    m.discard();
    if(mark.expires<=now())return false;
    var l=p.level();
    double x=m.getX(),y=m.getY(),z=m.getZ();

    // Vivid 7-color rainbow fountain + fireworks on claim!
    l.sendParticles(mark.shards>0?SHARD_FLASH:BIFROST_FLASH,true,true,x,y+1.2,z,1,0,0,0,0);
    for(int i=0;i<RAINBOW_RGB.length;i++){
      double a=i*2.0*Math.PI/RAINBOW_RGB.length;
      l.sendParticles(FLOW_DUST[i],true,false,
          x+Math.cos(a)*0.6,y+0.9,z+Math.sin(a)*0.6,6,0.35,0.45,0.35,0.06);
    }
    l.sendParticles(ParticleTypes.END_ROD,true,false,x,y+1.0,z,32,0.45,0.65,0.45,0.16);
    l.sendParticles(ParticleTypes.FIREWORK,true,false,x,y+1.1,z,20,0.4,0.5,0.4,0.14);
    if(mark.shards>0){
      l.sendParticles(ParticleTypes.TOTEM_OF_UNDYING,true,false,x,y+1.2,z,24,0.45,0.6,0.45,0.22);
      l.playSound(null,m.blockPosition(),SoundEvents.PLAYER_LEVELUP,SoundSource.BLOCKS,0.85f,1.35f);
    }
    l.playSound(null,m.blockPosition(),SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,1.0f,1.3f);
    l.playSound(null,m.blockPosition(),SoundEvents.FIREWORK_ROCKET_TWINKLE,SoundSource.BLOCKS,0.9f,1.25f);

    // Guaranteed loot roll for every single Bifrost (valuable or common/junk fallback) + shards if present
    var granted=new ArrayList<ItemStack>();
    if(mark.shards>0){
      granted.add(new ItemStack(items.get("bifrost_shard"),mark.shards));
    }
    granted.addAll(rollGuaranteedLoot(C.fallLoot,C.junkLoot,C.valuableLootChance,ThreadLocalRandom.current()));
    for(var stack:granted){
      give(p,stack.copy());
    }

    // Clear colorful loot feedback to the player
    var summary=Component.empty().append(rainbowTitle("✦ Биврёст: "));
    for(int i=0;i<granted.size();i++){
      if(i>0)summary.append(NordicItem.line(", ",0x9FB7D0));
      var stack=granted.get(i);
      int rgb=stack.is(items.get("bifrost_shard"))?0xD0A8FF:0x9DF3D4;
      summary.append(stack.getHoverName().copy().withStyle(s->s.withItalic(false).withColor(rgb)));
      if(stack.getCount()>1){
        summary.append(NordicItem.line(" ×"+stack.getCount(),0xFFE082));
      }
    }
    p.sendOverlayMessage(summary);
    p.sendSystemMessage(summary);
    return true;
  }

  void update(long t){
    pulsePhase++;
    boolean emitParticles=PerformanceGuard.mode!=PerformanceGuard.Mode.MINIMAL||(pulsePhase&1)==0;
    for(var it=markers.values().iterator();it.hasNext();){
      var mark=it.next();var m=mark.entity;
      if(t>=mark.expires){it.remove();if(!m.isRemoved())m.discard();}
      else if(emitParticles&&!m.isRemoved()&&m.level() instanceof ServerLevel sl&&hasViewer(sl,m.getX(),m.getZ()))
        beam(sl,m,false,mark.shards>0,pulsePhase);
    }
  }
  void clear(){
    for(var mark:markers.values())if(!mark.entity.isRemoved())mark.entity.discard();
    markers.clear();
  }
}
