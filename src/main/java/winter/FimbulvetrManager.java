package winter;

import static winter.Winter.*;
import static winter.EndgameConfig.C;
import static net.minecraft.commands.Commands.*;
import static net.minecraft.commands.arguments.IntegerArgument.*;
import java.util.*;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.entity.event.v1.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.*;

public final class FimbulvetrManager {
  private static final String[] LANDMARK_CONTAINERS={"gingerbread","viking"};
  static volatile FimbulvetrManager active;
  static final Map<UUID,Long> confirmations=new HashMap<>();
  final MinecraftServer server;
  final long start,end;
  long nextFall,nextCold;
  int tick;
  final ServerBossEvent bar=new ServerBossEvent(UUID.randomUUID(),NordicItem.line("Фимбульветр",0x91EFFF),
      BossEvent.BossBarColor.BLUE,BossEvent.BossBarOverlay.PROGRESS);
  final BifrostFall falls=new BifrostFall();
  FimbulvetrManager(MinecraftServer s,int seconds){
    server=s; start=now();end=start+seconds;
    nextCold=start+C.frostSeconds;
    nextFall=start+Math.min(falls.interval(),Math.max(1,(seconds+1)/2));
    tick=s.getTickCount();
  }
  public static long remaining(){
    var event=active;
    return event==null?0:NordicRules.remaining(now(),event.end);
  }
  public static void warmth(ServerPlayer p,int seconds){Frost.warm(p,seconds);}
  static InteractionResult confirm(ServerPlayer p){
    var s=p.level().getServer();
    long t=now(),left=NordicRules.remaining(t,WinterState.of(s).ready);
    if(active!=null||left>0){
      say(p,active!=null?"Фимбульветр уже идёт":"До следующей зимы "+left+" с");
      return InteractionResult.FAIL;
    }
    if(confirmations.getOrDefault(p.getUUID(),0L)<=t){
      confirmations.put(p.getUUID(),t+C.confirmSeconds);
      say(p,"Повторите ПКМ в течение "+C.confirmSeconds+" с, чтобы начать Фимбульветр");
    }else begin(s,C.durationSeconds);
    return InteractionResult.SUCCESS;
  }
  static int begin(MinecraftServer s,int seconds){
    if(active!=null)return 0;
    confirmations.clear();
    var state=WinterState.of(s);
    state.capture(s);
    state.ready=NordicRules.readyAt(now(),C.globalSeconds);
    var event=new FimbulvetrManager(s,seconds);
    active=event;
    s.setWeatherParameters(0,seconds*20+40,true,false);
    event.announce(true);event.update();
    return 1;
  }
  void announce(boolean begin){
    server.getPlayerList().broadcastSystemMessage(NordicItem.line(
        begin?"❄ Начался Фимбульветр! Ищите свет Биврёста.":"❄ Фимбульветр окончен",0x9DEFFF),false);
    for(var p:server.getPlayerList().getPlayers())p.level().playSound(null,p.blockPosition(),
        begin?SoundEvents.BEACON_ACTIVATE:SoundEvents.BEACON_DEACTIVATE,SoundSource.MASTER,1,1);
  }
  static int stop(){
    var event=active;
    if(event==null)return 0;
    active=null;
    event.bar.removeAllPlayers();event.falls.clear();
    Frost.clear(event.server);Elites.clear();
    WinterState.of(event.server).restore(event.server);
    event.announce(false);
    return 1;
  }
  void update(){
    long t=now(),left=end-t;
    if(left<=0){stop();return;}
    var l=server.overworld();
    long day=l.getOverworldClockTime();
    if(Math.abs(Math.floorMod(day,24000)-C.twilightTicks)>100)
      WinterState.clock(server,Math.floorDiv(day,24000L)*24000L+C.twilightTicks);
    if(!server.getWeatherData().isRaining())server.setWeatherParameters(0,(int)left*20+40,true,false);
    bar.setProgress(Math.min(1,(float)left/(end-start)));
    bar.setName(NordicItem.line("Фимбульветр  %d:%02d".formatted(left/60,left%60),0x92EBFF));
    boolean coldPulse=t>=nextCold;
    for(var p:server.getPlayerList().getPlayers()){
      bar.addPlayer(p);
      Frost.update(p,t,coldPulse);
    }
    if(coldPulse)nextCold=t+C.frostSeconds;
    if(t>=nextFall || t==end-1 && falls.capped() && falls.budget.assigned<falls.budget.limit){
      falls.spawn(l,t==end-1?end-start:t-start,end-start);
      nextFall=t+falls.interval();
      if(end-start<4L*C.fallMaxSeconds && falls.capped() && falls.budget.assigned<falls.budget.limit)
        nextFall=Math.min(nextFall,Math.max(t+1,end-(end-start)/4));
    }
  }

  public static void opened(BaseContainerBlockEntity container){
    if(!(container.getLevel() instanceof ServerLevel l)||l!=l.getServer().overworld())return;
    if(!(container instanceof ChestBlockEntity || container instanceof BarrelBlockEntity))return;
    var at=container.getBlockPos();
    long chunkKey=net.minecraft.world.level.ChunkPos.pack(at.getX()>>4,at.getZ()>>4);
    var sites=Landmarks.of(l).sites;
    for(var kind:LANDMARK_CONTAINERS){
      BlockPos base=sites.get(kind).get(chunkKey);
      if(base==null)continue;
      var delta=at.subtract(base);
      int x=Math.abs(delta.getX()),y=delta.getY(),z=delta.getZ();
      boolean hall=kind.equals("viking");
      boolean chest=x==0&&y==1&&z==(hall?4:3);
      boolean barrel=hall ? y==1&&(x==4&&z==-2||x==2&&z==-4)
          : x==3&&(y==2&&z==1||y==1&&z==-2);
      if(!chest&&!barrel)continue;
      var state=WinterState.of(l.getServer());
      if(state.opened.add(base.asLong()))state.setDirty();
    }
  }

  static void install(){
    ServerLifecycleEvents.SERVER_STARTED.register(s->WinterState.of(s).restore(s));
    ServerLifecycleEvents.SERVER_STOPPING.register(s->{stop();confirmations.clear();Frost.reset();});
    ServerTickEvents.END_SERVER_TICK.register(s->{
      var e=active;
      if(e==null)return;
      int delta=s.getTickCount()-e.tick;
      if(delta>=20){
        e.tick=s.getTickCount();
        e.update();
      }else if(delta==7){
        e.falls.update(now());
      }else if(delta==13){
        Elites.particles();
      }
    });
    ServerPlayerEvents.LEAVE.register(FimbulvetrManager::forget);
    ServerLivingEntityEvents.AFTER_DEATH.register((entity,source)->{
      if(entity instanceof ServerPlayer p)forget(p);
      else if(active!=null)Elites.drop(entity);
    });
    ServerEntityEvents.ENTITY_LOAD.register((entity,l)->{
      if(entity instanceof net.minecraft.world.entity.Interaction m && m.entityTags().contains(BifrostFall.TAG))
        BifrostFall.loaded(m);
      if(entity instanceof net.minecraft.world.entity.Mob mob)Elites.loaded(mob,l);
    });
    Frost.install();
    CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
      var give=literal("give");
      items.forEach((name,item)->{
        if(item instanceof NordicItem)give.then(literal(name)
          .executes(c->{give(c.getSource().getPlayerOrException(),new ItemStack(item));return 1;})
          .then(argument("count",integer(1,64)).executes(c->{
            int n=getInteger(c,"count");
            for(int i=0;i<n;i++)give(c.getSource().getPlayerOrException(),new ItemStack(item));
            return n;
          })));
      });
      dispatcher.register(literal("festivedebug").requires(hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS)).then(give)
        .then(literal("fimbulvetr")
          .then(literal("start").executes(c->begin(c.getSource().getServer(),C.durationSeconds))
            .then(argument("seconds",integer(2,86400)).executes(c->begin(c.getSource().getServer(),getInteger(c,"seconds")))))
          .then(literal("stop").executes(c->stop())))
        .then(literal("bifrostfall").then(literal("here").executes(c->{
          var p=c.getSource().getPlayerOrException();
          if(active==null||p.level()!=active.server.overworld()){say(p,"Запустите Фимбульветр в Верхнем мире");return 0;}
          return active.falls.place(p.level(),p.blockPosition(),now()-active.start,active.end-active.start)?1:0;
        })))
        .then(literal("cooldown").then(literal("reset").executes(c->{
          var state=WinterState.of(c.getSource().getServer());state.ready=0;state.setDirty();
          confirmations.clear();
          var p=c.getSource().getPlayer();
          if(p!=null)for(int i=0;i<p.getInventory().getContainerSize();i++){
            var stack=p.getInventory().getItem(i);
            if(stack.getItem() instanceof NordicItem item && stack.has(NordicItem.DATA)){
              var data=NordicItem.data(stack);data.remove("ready");item.write(stack,data);
            }
          }
          return 1;
        }))));
    });
  }
  static void forget(ServerPlayer p){
    confirmations.remove(p.getUUID());Frost.forget(p);
    if(active!=null)active.bar.removePlayer(p);
  }
}





