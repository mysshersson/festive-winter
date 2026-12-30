package winter;

import static winter.Winter.*;
import static winter.EndgameConfig.C;
import java.util.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class Frost {
  static final Map<UUID,Frost> cold=new HashMap<>();
  static final Map<UUID,Long> flight=new HashMap<>();
  private static Item cocoaItem, gingerbreadItem, puddingItem;
  int stacks,heat;
  long immuneUntil;
  MobEffectInstance applied;
  static Frost of(ServerPlayer p){return cold.computeIfAbsent(p.getUUID(),k->new Frost());}
  static void protect(ServerPlayer p){flight.put(p.getUUID(),now()+C.fallProtectionSeconds);}
  static void install(){
    cocoaItem=items.get("cocoa");
    gingerbreadItem=items.get("gingerbread");
    puddingItem=items.get("pudding");
    ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity,source,amount)->{
      if(!(entity instanceof ServerPlayer p)||!source.is(DamageTypes.FALL))return true;
      return now()>=flight.getOrDefault(p.getUUID(),0L);
    });
    ServerLivingEntityEvents.AFTER_DAMAGE.register((entity,source,base,taken,blocked)->{
      if(FimbulvetrManager.active==null||blocked||taken<=0||!(entity instanceof ServerPlayer p)
          ||!eligible(p)||!source.is(DamageTypes.MOB_ATTACK)||!Elites.isElite(source.getDirectEntity()))return;
      var f=of(p);
      if(!NordicRules.immune(now(),f.immuneUntil))f.add(p,true);
    });
  }
  static boolean eligible(ServerPlayer p){
    return p.isAlive()&&!p.isCreative()&&!p.isSpectator()&&p.level().dimension()==Level.OVERWORLD;
  }
  static boolean nearHeat(ServerPlayer p){
    var l=p.level();
    var center=p.blockPosition();
    int cx=center.getX(),cy=center.getY(),cz=center.getZ(),r=C.heatRadius,rSq=r*r;
    int minX=cx-r,maxX=cx+r,minZ=cz-r,maxZ=cz+r;
    int minY=Math.max(l.getMinY(),cy-r),maxY=Math.min(l.getMaxY(),cy+r);
    if(minY>maxY)return false;
    var source=l.getChunkSource();
    int minChunkX=minX>>4,maxChunkX=maxX>>4,minChunkZ=minZ>>4,maxChunkZ=maxZ>>4;
    for(int chunkX=minChunkX;chunkX<=maxChunkX;chunkX++){
      int blockX0=Math.max(minX,chunkX<<4),blockX1=Math.min(maxX,(chunkX<<4)+15);
      for(int chunkZ=minChunkZ;chunkZ<=maxChunkZ;chunkZ++){
        var chunk=source.getChunkNow(chunkX,chunkZ);
        if(chunk==null)continue;
        int blockZ0=Math.max(minZ,chunkZ<<4),blockZ1=Math.min(maxZ,(chunkZ<<4)+15);
        int minSec=chunk.getSectionIndex(minY),maxSec=chunk.getSectionIndex(maxY);
        for(int secIdx=minSec;secIdx<=maxSec;secIdx++){
          var section=chunk.getSection(secIdx);
          if(section.hasOnlyAir())continue;
          int secBaseY=chunk.getSectionYFromSectionIndex(secIdx)<<4;
          int y0=Math.max(minY,secBaseY),y1=Math.min(maxY,secBaseY+15);
          for(int y=y0;y<=y1;y++){
            int dy=y-cy,dySq=dy*dy,ly=y&15;
            for(int x=blockX0;x<=blockX1;x++){
              int dx=x-cx,dxySq=dx*dx+dySq;
              if(dxySq>rSq)continue;
              int lx=x&15;
              for(int z=blockZ0;z<=blockZ1;z++){
                int dz=z-cz;
                if(dxySq+dz*dz>rSq)continue;
                var b=section.getBlockState(lx,ly,z&15);
                if(b.isAir())continue;
                if(b.is(Blocks.LAVA)||b.is(Blocks.FIRE)||b.is(Blocks.SOUL_FIRE)||
                    (b.is(Blocks.CAMPFIRE)||b.is(Blocks.SOUL_CAMPFIRE))&&b.getValue(BlockStateProperties.LIT))return true;
              }
            }
          }
        }
      }
    }
    return false;
  }
  static void update(ServerPlayer p,long t,boolean pulse){
    if(!eligible(p)){var old=cold.remove(p.getUUID());if(old!=null)old.thaw(p);return;}
    var f=cold.get(p.getUUID());
    if(f!=null&&NordicRules.immune(t,f.immuneUntil))return;
    boolean sky=p.level().canSeeSky(p.blockPosition().above());
    // Indoors with zero frost stacks/heat: skip all 3D heat scans completely
    if((f==null||(f.stacks==0&&f.heat==0))&&!sky)return;
    if(f==null)f=of(p);
    if(f.stacks>0||pulse||f.heat>0){
      f.heat=nearHeat(p)?Math.min(C.heatSeconds,f.heat+1):0;
      if(f.heat>=C.heatSeconds){f.thaw(p);return;}
    }
    if(!sky)return;
    if(pulse)f.add(p,false);
    if(f.stacks>0)f.overlay(p);
  }
  void overlay(ServerPlayer p){
    p.setTicksFrozen(Math.max(p.getTicksFrozen(),Math.min(p.getTicksRequiredToFreeze()-1,stacks*C.frozenPerStack)));
  }
  void add(ServerPlayer p,boolean melee){
    stacks=NordicRules.stacks(stacks+1);
    var boots=p.getItemBySlot(EquipmentSlot.FEET);
    boolean covered=SnowStrider.active(boots)||boots.is(Items.LEATHER_BOOTS)
        ||p.getItemBySlot(EquipmentSlot.LEGS).is(Items.LEATHER_LEGGINGS)
        ||p.getItemBySlot(EquipmentSlot.CHEST).is(Items.LEATHER_CHESTPLATE)
        ||p.getItemBySlot(EquipmentSlot.HEAD).is(Items.LEATHER_HELMET);
    double scale=NordicRules.multiplier(covered,C.mitigation);
    overlay(p);
    int ticks=(int)Math.round(20*(melee?C.meleeSlowSeconds:C.slowSeconds)*scale);
    var slow=new MobEffectInstance(MobEffects.SLOWNESS,ticks,Math.min(C.maxSlowAmplifier,stacks-1),true,false,true);
    if(!p.hasEffect(MobEffects.SLOWNESS)||p.getEffect(MobEffects.SLOWNESS)==applied){
      p.addEffect(slow);applied=p.getEffect(MobEffects.SLOWNESS);
    }
    p.level().playSound(null,p.blockPosition(),SoundEvents.ICE.breakSound().orElseThrow().value(),SoundSource.PLAYERS,.6F,1.1F);
    p.sendOverlayMessage(NordicItem.line("❄ Стужа Нифльхейма  "+stacks+" / 3",0x91EFFF));
    if(!melee&&(stacks==3||stacks==2&&Math.random()<C.secondStackChance))
      p.hurtServer(p.level(),p.damageSources().freeze(),(float)((stacks==3?C.thirdDamage:C.secondDamage)*scale));
  }
  void thaw(ServerPlayer p){
    if(stacks>0)p.setTicksFrozen(0);
    if(applied!=null&&applied==p.getEffect(MobEffects.SLOWNESS))p.removeEffect(MobEffects.SLOWNESS);
    applied=null;stacks=0;
  }
  static void warm(ServerPlayer p,int seconds){
    var f=of(p);f.thaw(p);
    f.immuneUntil=Math.max(f.immuneUntil,NordicRules.readyAt(now(),seconds));
  }
  public static void consumed(ServerPlayer p,ItemStack food){
    if((cocoaItem!=null&&food.is(cocoaItem))||(gingerbreadItem!=null&&food.is(gingerbreadItem))
        ||(puddingItem!=null&&food.is(puddingItem))){
      warm(p,C.warmthSeconds);
    }else if(food.is(Items.MUSHROOM_STEW)||food.is(Items.RABBIT_STEW)||food.is(Items.BEETROOT_SOUP)||food.is(Items.SUSPICIOUS_STEW)){
      var f=cold.get(p.getUUID());
      if(f!=null&&f.stacks>0){
        int n=f.stacks-1;f.thaw(p);f.stacks=n;if(n>0)f.overlay(p);
      }
    }
  }
  static void forget(ServerPlayer p){
    var f=cold.remove(p.getUUID());if(f!=null)f.thaw(p);
    flight.remove(p.getUUID());
  }
  static void clear(MinecraftServer s){
    for(var p:s.getPlayerList().getPlayers()){var f=cold.get(p.getUUID());if(f!=null)f.thaw(p);}
    cold.clear();
  }
  static void reset(){cold.clear();flight.clear();}
}
