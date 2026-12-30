package winter;

final class NordicRules {
  static final int CAP=1395;
  static long readyAt(long now,int seconds){return now+Math.max(0,seconds);}
  static long remaining(long now,long deadline){return Math.max(0,deadline-now);}
  static int stacks(int n){return Math.clamp(n,0,3);}
  static boolean immune(long now,long until){return now<until;}
  static double multiplier(boolean covered,double mitigation){return covered?1-mitigation:1;}
  static long xp(int level,int points){
    long n=level;
    return points+(n<=16?n*n+6*n:n<=31?(5*n*n-81*n+720)/2:(9*n*n-325*n+4440)/2);
  }
  // Signed change to the vessel. Player receives the exact inverse.
  static int transfer(int stored,long xp,boolean withdraw){
    return withdraw?-(int)Math.min(stored,Integer.MAX_VALUE-xp):(int)Math.min(CAP-stored,xp);
  }
  static final class Budget {
    final int limit;
    int assigned;
    Budget(boolean two){limit=two?2:1;}
    int due(long elapsed,long duration){
      int expected=elapsed*4>=duration*3?limit:elapsed*2>=duration?1:0;
      return Math.max(0,expected-assigned);
    }
    int assign(long elapsed,long duration){
      int amount=due(elapsed,duration);
      assigned+=amount;
      return amount;
    }
  }
  static boolean vanillaReward(String id){return id!=null && id.matches("[a-z0-9_]+") && !id.equals("bifrost_shard");}
}
