package winter;

import static winter.EndgameConfig.C;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;

public final class Elites {
  static final String PENDING="festive_winter.natural", ELITE="festive_winter.elite";
  static final Set<Mob> live=Collections.newSetFromMap(new WeakHashMap<>());
  public static void spawn(Mob mob,EntitySpawnReason reason){
    if(FimbulvetrManager.active!=null&&(reason==EntitySpawnReason.NATURAL||reason==EntitySpawnReason.CHUNK_GENERATION)
        &&mob instanceof Enemy && Math.random()<C.eliteChance)mob.addTag(PENDING);
  }
  static void loaded(Mob m,ServerLevel l){
    if(m.entityTags().contains(ELITE))remove(m);
    if(!m.removeTag(PENDING)||FimbulvetrManager.active==null||m.hasCustomName())return;
    if(l.dimension()==Level.OVERWORLD){
      if(!l.canSeeSky(m.blockPosition().above()))return;
    }else if(l.dimension()!=Level.NETHER||!C.affectNetherFortresses||m.getType()!=EntityTypes.WITHER_SKELETON
        ||l.structureManager().getStructureWithPieceAt(m.blockPosition(),h->h.is(BuiltinStructures.FORTRESS))==null)return;
    m.addTag(ELITE);live.add(m);
    m.getAttribute(Attributes.MAX_HEALTH).addTransientModifier(new AttributeModifier(Winter.id("niflheim"),
        C.eliteHealthBonus,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    m.setHealth(m.getMaxHealth());
    m.setCustomName(NordicItem.line("❄ "+m.getName().getString()+" Нифльхейма",0x82F1FF));
    m.setCustomNameVisible(true);
  }
  public static boolean isElite(Entity e){return e instanceof Mob m && live.contains(m);}
  private static final double PARTICLE_RANGE_SQ=48.0*48.0;
  private static int particlePhase=0;

  private static boolean hasNearbyPlayer(ServerLevel l,double x,double y,double z){
    for(var p:l.players()){
      double dx=p.getX()-x,dy=p.getY()-y,dz=p.getZ()-z;
      if(dx*dx+dy*dy+dz*dz<=PARTICLE_RANGE_SQ)return true;
    }
    return false;
  }

  static void particles(){
    live.removeIf(Entity::isRemoved);
    if(live.isEmpty()||PerformanceGuard.mode==PerformanceGuard.Mode.MINIMAL)return;
    if(!PerformanceGuard.allow(++particlePhase))return;
    for(var m:live){
      if(m.level() instanceof ServerLevel sl&&hasNearbyPlayer(sl,m.getX(),m.getY(),m.getZ()))
        sl.sendParticles(ParticleTypes.SNOWFLAKE,m.getX(),m.getY()+1,m.getZ(),4,.5,.65,.5,.02);
    }
  }
  static void drop(LivingEntity e){
    if(!isElite(e)||!(e.level() instanceof ServerLevel l))return;
    if(Math.random()<C.resourceChance){
      var item=BifrostFall.reward(C.eliteLoot);
      if(item!=null)e.spawnAtLocation(l,item);
    }
    if(Math.random()>=C.skullChance)return;
    var type=e.getType();
    Item head=type==EntityTypes.WITHER_SKELETON?Items.WITHER_SKELETON_SKULL:
        type==EntityTypes.ZOMBIE?Items.ZOMBIE_HEAD:type==EntityTypes.SKELETON?Items.SKELETON_SKULL:
        type==EntityTypes.CREEPER?Items.CREEPER_HEAD:null;
    if(head!=null)e.spawnAtLocation(l,head);
  }
  static void remove(Mob m){
    m.removeTag(ELITE);
    m.getAttribute(Attributes.MAX_HEALTH).removeModifier(Winter.id("niflheim"));
    if(m.getHealth()>m.getMaxHealth())m.setHealth(m.getMaxHealth());
    if(m.hasCustomName()&&m.getName().getString().endsWith(" Нифльхейма")){
      m.setCustomName(null);m.setCustomNameVisible(false);
    }
  }
  static void clear(){live.forEach(Elites::remove);live.clear();}
}

