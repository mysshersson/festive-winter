package winter;

import static org.junit.jupiter.api.Assertions.*;
import static winter.NordicRules.*;
import org.junit.jupiter.api.Test;

class NordicRulesTest {
  @Test void vanillaCurve(){
    assertEquals(352,xp(16,0));assertEquals(394,xp(17,0));
    assertEquals(1395,xp(30,0));assertEquals(1507,xp(31,0));assertEquals(1628,xp(32,0));
    for(int n=0;n<100;n++){
      int cost=n<15?2*n+7:n<30?5*n-38:9*n-158;
      assertEquals(xp(n+1,0),xp(n,cost));
    }
  }
  @Test void exactTransfer(){
    for(int level=0;level<=100;level++)for(int fill:new int[]{0,1,700,1394,1395}){
      long player=xp(level,3);
      int deposited=transfer(fill,player,false);
      assertTrue(deposited<=player&&deposited+fill<=1395);
      assertEquals(-fill-deposited,transfer(fill+deposited,player-deposited,true));
      assertEquals(0,transfer(fill+deposited,player-deposited,false));
    }
    assertEquals(-1,transfer(100,Integer.MAX_VALUE-1L,true));
  }
  @Test void epochSeconds(){
    long start=4_000_000_000L;
    for(int cd:new int[]{3,150,5400,21600,86400}){
      long deadline=readyAt(start,cd);
      assertEquals(cd,remaining(start,deadline));
      assertEquals(1,remaining(deadline-1,deadline));
      assertEquals(0,remaining(deadline,deadline));
      assertEquals(0,remaining(deadline+1,deadline));
    }
  }
  @Test void sharedBudget(){
    for(boolean two:new boolean[]{false,true}){
      var b=new Budget(two);int total=0;
      for(int sec=0;sec<600;sec++)for(int cluster=0;cluster<40;cluster++)total+=b.assign(sec,600);
      assertEquals(two?2:1,total);
      assertEquals(0,b.due(599,600));
    }
    assertEquals(2,new Budget(true).assign(599,600));
  }
  @Test void noShardInEliteLoot(){
    assertFalse(vanillaReward("bifrost_shard"));
    assertFalse(vanillaReward("festive_winter:bifrost_shard"));
    assertTrue(vanillaReward("echo_shard"));
    var cfg=new EndgameConfig();
    assertEquals(10,cfg.runeSeconds);
    assertTrue(cfg.eliteLoot.keySet().stream().allMatch(NordicRules::vanillaReward));
    assertTrue(cfg.fallLoot.keySet().stream().allMatch(NordicRules::vanillaReward));
    assertTrue(cfg.junkLoot.keySet().stream().allMatch(NordicRules::vanillaReward));
    assertFalse(cfg.junkLoot.isEmpty());
  }
  @Test void frostbite(){
    assertEquals(3,stacks(4));assertEquals(0,stacks(-1));assertEquals(2,stacks(2));
    assertTrue(immune(27,28));assertFalse(immune(28,28));assertFalse(immune(29,28));
    assertEquals(.6,multiplier(true,.4),1e-8);assertEquals(1,multiplier(false,.4));
  }
}
