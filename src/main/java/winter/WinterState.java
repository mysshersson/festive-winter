package winter;

import com.mojang.serialization.Codec;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.saveddata.*;

final class WinterState extends SavedData {
  static final SavedDataType<WinterState> TYPE=new SavedDataType<>(Winter.id("fimbulvetr"),
      ()->new WinterState(Map.of()),Codec.unboundedMap(Codec.STRING,Codec.LONG.listOf())
          .xmap(WinterState::new,WinterState::save),null);
  long ready;
  List<Long> snapshot;
  final Set<Long> opened;
  WinterState(Map<String,List<Long>> data){
    ready=data.getOrDefault("ready",List.of(0L)).getFirst();
    snapshot=data.getOrDefault("sky",List.of());
    opened=new HashSet<>(data.getOrDefault("opened",List.of()));
  }
  Map<String,List<Long>> save(){
    return Map.of("ready",List.of(ready),"sky",snapshot,"opened",List.copyOf(opened));
  }
  static WinterState of(MinecraftServer s){return s.overworld().getDataStorage().computeIfAbsent(TYPE);}
  void capture(MinecraftServer s){
    var w=s.getWeatherData();
    snapshot=List.of(s.overworld().getOverworldClockTime(),(long)w.getClearWeatherTime(),
        (long)w.getRainTime(),(long)w.getThunderTime(),w.isRaining()?1L:0L,w.isThundering()?1L:0L);
    setDirty();
  }
  static void clock(MinecraftServer s,long value){
    s.clockManager().setTotalTicks(s.registryAccess().getOrThrow(WorldClocks.OVERWORLD),value);
    s.forceGameTimeSynchronization();
  }
  void restore(MinecraftServer s){
    if(snapshot.isEmpty())return;
    clock(s,snapshot.get(0));
    var w=s.getWeatherData();
    w.setClearWeatherTime(snapshot.get(1).intValue());
    w.setRainTime(snapshot.get(2).intValue());
    w.setThunderTime(snapshot.get(3).intValue());
    w.setRaining(snapshot.get(4)!=0);
    w.setThundering(snapshot.get(5)!=0);
    w.setDirty();
    snapshot=List.of();
    setDirty();
  }
}
