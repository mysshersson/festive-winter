package winter;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import java.util.*;

public class FocusedSmoke {
  @GameTest public void horn(GameTestHelper h){new Smoke().horn(h);}
  @GameTest public void rooms(GameTestHelper h) throws Exception {
    new Smoke().architecture(h,1);
  }
  @GameTest public void gifts(GameTestHelper h){
    for(var color:HolidayLoot.WRAPS){
      var gift=(Table.GroundGift)Table.hanging;
      var state=gift.wrapped(color);
      if(!gift.getPolymerBlockState(state,null).is(Blocks.PLAYER_HEAD)
          || gift.getPolymerHeadPacket(state,BlockPos.ZERO,null)==null)throw new AssertionError(color);
    }
    new Smoke().landmarks(h);
  }
  @GameTest public void trophies(GameTestHelper h){
    Random rng=new Random(910);
    int pieces=0,enchanted=0;
    for(int i=0;i<1000;i++){
      var gear=Supplies.gear(h.getLevel(),rng);
      if(gear.size()<1 || gear.size()>2)throw new AssertionError();
      for(var s:gear.values()){
        int max=s.getMaxDamage(),left=max-s.getDamageValue();
        if(left*100<25*max||left*100>85*max||s.getEnchantments().size()>2)throw new AssertionError(s);
        pieces++;
        if(s.isEnchanted())enchanted++;
      }
    }
    System.out.println("TROPHY pieces="+pieces+" enchanted="+enchanted);
    if(Math.abs(pieces-1400)>60 || Math.abs(enchanted*2-pieces)>125)throw new AssertionError();
    h.succeed();
  }
}
