package winter;

import com.google.gson.GsonBuilder;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.loader.api.FabricLoader;

final class EndgameConfig {
  static final int CURRENT_CONFIG_VERSION=2;
  static EndgameConfig C;
  enum Mode { PER_EVENT_CAP, PER_FALL }
  int configVersion=0;
  Mode shardDropMode=Mode.PER_EVENT_CAP;
  int sackSeconds=5400, lanternSeconds=21600, runeSeconds=10, vesselSeconds=3,
      globalSeconds=86400, confirmSeconds=5, durationSeconds=600;
  int trailLength=13, fallProtectionSeconds=6, fallMinSeconds=30, fallMaxSeconds=40,
      clusterRadius=80, minDistance=40, maxDistance=90, targetAttempts=48, markerSeconds=90,
      beamHeight=36, twilightTicks=13500;
  double launchSpeed=2.1, shardChance=.12, secondShardChance=.5, valuableLootChance=.45,
      eliteChance=.18, skullChance=.08, resourceChance=.25, eliteHealthBonus=.5;
  boolean affectNetherFortresses=true;
  int frostSeconds=10, warmthSeconds=28, heatRadius=4, heatSeconds=2, slowSeconds=10,
      meleeSlowSeconds=3, frozenPerStack=44, maxSlowAmplifier=2;
  double mitigation=.4, secondStackChance=.35, secondDamage=1, thirdDamage=2;
  List<String> allow=new ArrayList<>(), deny=new ArrayList<>();
  Map<String,Integer> fallLoot=defaultFallLoot();
  Map<String,Integer> junkLoot=defaultJunkLoot();
  Map<String,Integer> eliteLoot=new TreeMap<>(Map.of("echo_shard",2,"diamond",1,"blue_ice",6,"lapis_lazuli",8));

  static Map<String,Integer> defaultFallLoot(){
    var m=new TreeMap<String,Integer>();
    m.put("spire_armor_trim_smithing_template",3);
    m.put("music_disc_otherside",2);
    m.put("echo_shard",10);
    m.put("diamond",10);
    m.put("emerald",10);
    m.put("golden_apple",8);
    m.put("experience_bottle",14);
    m.put("amethyst_shard",12);
    m.put("prismarine_crystals",12);
    m.put("gold_ingot",10);
    m.put("iron_ingot",12);
    m.put("glowstone_dust",10);
    return m;
  }

  static Map<String,Integer> defaultJunkLoot(){
    var m=new TreeMap<String,Integer>();
    m.put("snowball",16);
    m.put("ice",12);
    m.put("packed_ice",10);
    m.put("coal",14);
    m.put("copper_ingot",12);
    m.put("iron_nugget",14);
    m.put("gold_nugget",10);
    m.put("sweet_berries",12);
    m.put("glow_berries",10);
    m.put("bone",10);
    m.put("string",10);
    m.put("stick",12);
    m.put("quartz",10);
    m.put("prismarine_shard",10);
    m.put("rotten_flesh",6);
    return m;
  }

  static void load() {
    var path=FabricLoader.getInstance().getConfigDir().resolve("festive_winter_endgame.json");
    var gson=new GsonBuilder().setPrettyPrinting().create();
    try {
      if(!Files.exists(path)){
        var defaults=new EndgameConfig();
        defaults.configVersion=CURRENT_CONFIG_VERSION;
        Files.writeString(path,gson.toJson(defaults),StandardOpenOption.CREATE_NEW);
      }
      C=gson.fromJson(Files.readString(path),EndgameConfig.class);
      if(C==null) C=new EndgameConfig();
      boolean migrated=false;
      if(C.configVersion<CURRENT_CONFIG_VERSION){
        if(C.runeSeconds==150) C.runeSeconds=10;
        C.configVersion=CURRENT_CONFIG_VERSION;
        migrated=true;
      }
      if(C.junkLoot==null){ C.junkLoot=defaultJunkLoot(); migrated=true; }
      if(migrated) Files.writeString(path,gson.toJson(C));
      C.sackSeconds=Math.clamp(C.sackSeconds,3600,7200);
      C.runeSeconds=Math.clamp(C.runeSeconds,1,86400);
      C.fallMinSeconds=Math.clamp(C.fallMinSeconds,1,86400);
      C.fallMaxSeconds=Math.clamp(C.fallMaxSeconds,C.fallMinSeconds,86400);
      C.minDistance=Math.clamp(C.minDistance,1,512);
      C.maxDistance=Math.clamp(C.maxDistance,C.minDistance,512);
      C.heatRadius=Math.clamp(C.heatRadius,1,8);
      C.beamHeight=Math.clamp(C.beamHeight,1,128);
      C.targetAttempts=Math.clamp(C.targetAttempts,1,256);
      C.trailLength=Math.clamp(C.trailLength,1,64);
      C.twilightTicks=Math.floorMod(C.twilightTicks,24000);
      C.maxSlowAmplifier=Math.clamp(C.maxSlowAmplifier,0,255);
      C.frozenPerStack=Math.clamp(C.frozenPerStack,1,140);
      C.secondDamage=Math.clamp(C.secondDamage,0,100);
      C.thirdDamage=Math.clamp(C.thirdDamage,0,100);
      C.eliteHealthBonus=Math.clamp(C.eliteHealthBonus,0,10);
      C.mitigation=Math.clamp(C.mitigation,0,1);
      C.valuableLootChance=Math.clamp(C.valuableLootChance,0,1);
      C.launchSpeed=Math.clamp(C.launchSpeed,.1,3.8);
      if(C.shardDropMode==null || C.allow==null || C.deny==null || C.fallLoot==null || C.eliteLoot==null)
        throw new IllegalArgumentException("Invalid endgame settings");
      for(int n:new int[]{C.durationSeconds,C.markerSeconds,C.clusterRadius,C.frostSeconds,C.confirmSeconds,
          C.heatSeconds,C.warmthSeconds,C.slowSeconds,C.meleeSlowSeconds,C.fallProtectionSeconds})
        if(n<1||n>86400) throw new IllegalArgumentException("Invalid interval or radius");
    } catch(Exception e) {throw new IllegalStateException(path.toString(),e);}
  }
}
