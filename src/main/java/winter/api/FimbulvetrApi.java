package winter.api;

import net.minecraft.server.level.ServerPlayer;
import winter.FimbulvetrManager;

/** Call the mutating method on the logical server thread. All durations are seconds. */
public final class FimbulvetrApi {
  private FimbulvetrApi(){}
  public static boolean isActive(){return getRemainingSeconds()>0;}
  public static long getRemainingSeconds(){return FimbulvetrManager.remaining();}
  public static void clearFrostbiteAndGrantWarmth(ServerPlayer player,int immunitySeconds){
    FimbulvetrManager.warmth(player,immunitySeconds);
  }
}
