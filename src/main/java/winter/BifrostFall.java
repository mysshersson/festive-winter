package winter;

import static winter.Winter.*;
import static winter.EndgameConfig.C;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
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
  record Marker(Interaction entity,long expires,int shards){}
  final Map<UUID,Marker> markers=new HashMap<>();
  final NordicRules.Budget budget=new NordicRules.Budget(Math.random()<C.secondShardChance);
  boolean capped(){return C.shardDropMode==EndgameConfig.Mode.PER_EVENT_CAP;}

  int interval(){return ThreadLocalRandom.current().nextInt(C.fallMinSeconds,C.fallMaxSeconds+1);}

  static Item reward(Map<String,Integer> weights){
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
    m.setCustomName(NordicItem.line("✦ Биврёст • ПКМ",0x9FEBFF));m.setCustomNameVisible(true);
    // Mark before addFreshEntity so the synchronous load callback recognizes a new marker.
    long expires=now()+C.markerSeconds;
    markers.put(m.getUUID(),new Marker(m,expires,0));
    if(!l.addFreshEntity(m)){markers.remove(m.getUUID());return false;}
    int shards=capped()?budget.assign(elapsed,duration):
        Math.random()<C.shardChance?(Math.random()<C.secondShardChance?2:1):0;
    markers.put(m.getUUID(),new Marker(m,expires,shards));
    if(shards>0)m.setCustomName(NordicItem.line("✦ Осколок Биврёста • ПКМ",0xC6AEFF));
    l.playSound(null,pos,SoundEvents.BEACON_POWER_SELECT,SoundSource.BLOCKS,5,1);
    beam(l,m,true);
    return true;
  }
  static void beam(ServerLevel l,Interaction m,boolean full){
    for(int y=C.beamHeight;y>0;y-=full?1:3)
      l.sendParticles(y%2==0?ParticleTypes.END_ROD:ParticleTypes.SNOWFLAKE,true,true,
          m.getX(),m.getY()+y,m.getZ(),0,0,-1,0,.32);
    l.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,m.getX(),m.getY()+.6,m.getZ(),12,.25,.35,.25,.02);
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
    l.sendParticles(ParticleTypes.END_ROD,m.getX(),m.getY()+1,m.getZ(),48,.4,.6,.4,.14);
    l.playSound(null,m.blockPosition(),SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,1,1.3f);
    var item=reward(C.fallLoot);
    if(item!=null)give(p,new ItemStack(item));
    if(mark.shards>0)give(p,new ItemStack(items.get("bifrost_shard"),mark.shards));
    return true;
  }
  void update(long t){
    for(var it=markers.values().iterator();it.hasNext();){
      var mark=it.next();var m=mark.entity;
      if(t>=mark.expires){it.remove();if(!m.isRemoved())m.discard();}
      else if(!m.isRemoved())beam((ServerLevel)m.level(),m,false);
    }
  }
  void clear(){
    for(var mark:markers.values())if(!mark.entity.isRemoved())mark.entity.discard();
    markers.clear();
  }
}

