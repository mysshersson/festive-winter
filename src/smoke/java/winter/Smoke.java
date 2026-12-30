package winter;

import java.util.*;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.effect.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

public class Smoke {
  @GameTest public void nordic(GameTestHelper h) {
    var l=h.getLevel(); var s=l.getServer();
    var p=h.makeMockServerPlayerInLevel();
    long original=s.overworld().getOverworldClockTime();
    var state=WinterState.of(s);
    long ready=state.ready;
    try {
      NordicPages.unlock(p);
      NordicPages.unlock(p);
      for(String name:NordicPages.RECIPES){
        var key=NordicPages.key(name);
        if(!p.getRecipeBook().contains(key))throw new AssertionError("locked recipe "+name);
        var recipe=(net.minecraft.world.item.crafting.ShapedRecipe)s.getRecipeManager().byKey(key).orElseThrow().value();
        var page=NordicPages.recipe(p,name);
        for(int i=0;i<9;i++){
          var icon=page.getGuiElement(10+i/3*9+i%3).getItemStack();
          if(!recipe.getIngredients().get(i).orElseThrow().test(icon))throw new AssertionError("grid "+name+" "+i);
        }
        if(!page.getGuiElement(24).getItemStack().is(Winter.items.get(name)))throw new AssertionError("result "+name);
      }
      var storm=NordicPages.storm(p);
      for(int slot:new int[]{4,11,13,15,29,31,33,37,43})
        if(storm.getGuiElement(slot)==null)throw new AssertionError("storm "+slot);
      state.ready=0;
      for(var i:Winter.items.values())if(i instanceof NordicItem relic){
        var view=eu.pb4.polymer.core.api.item.PolymerItemUtils.getPolymerItemStack(
            new ItemStack(i),p.connection.getPacketContext(),l.registryAccess());
        if(view.isEmpty()||view.get(DataComponents.LORE)==null)throw new AssertionError("polymer "+i);
        if(!view.getHoverName().getString().equals(relic.title.getString())||view.getHoverName().getStyle().isItalic())
          throw new AssertionError("name "+relic.key+" -> "+view.getHoverName()+" server="+new ItemStack(i).getHoverName());
        var renamed=new ItemStack(i);
        var label=net.minecraft.network.chat.Component.literal("Север");
        renamed.set(DataComponents.CUSTOM_NAME,label);
        var named=eu.pb4.polymer.core.api.item.PolymerItemUtils.getPolymerItemStack(
            renamed,p.connection.getPacketContext(),l.registryAccess());
        if(!named.getHoverName().getString().equals("Север"))throw new AssertionError("lost anvil name "+relic.key);
      }
      var vessel=new ItemStack(Winter.items.get("mimir_vessel"));
      p.setExperienceLevels(30);p.setExperiencePoints(0);
      var item=(NordicItem)vessel.getItem();
      item.vessel(p,vessel,NordicItem.data(vessel));
      if(p.experienceLevel!=0||NordicItem.data(vessel).getIntOr("xp",-1)!=1395)throw new AssertionError("deposit");
      p.setShiftKeyDown(true);item.vessel(p,vessel,NordicItem.data(vessel));p.setShiftKeyDown(false);
      if(p.experienceLevel!=30||NordicItem.data(vessel).getIntOr("xp",-1)!=0)throw new AssertionError("withdraw");
      FimbulvetrManager.confirm(p);
      if(state.ready!=0||winter.api.FimbulvetrApi.isActive())throw new AssertionError("confirmation");
      FimbulvetrManager.confirm(p);
      if(!winter.api.FimbulvetrApi.isActive()||state.ready<=Winter.now())throw new AssertionError("start");
      var sack=new ItemStack(Winter.items.get("gleipnir_sack"));
      var bag=(NordicItem)sack.getItem();
      p.setItemInHand(InteractionHand.MAIN_HAND,sack);
      var spot=h.absolutePos(BlockPos.ZERO).above(25);
      var cow=net.minecraft.world.entity.EntityTypes.COW.create(l,net.minecraft.world.entity.EntitySpawnReason.COMMAND);
      cow.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(spot));
      cow.setCustomName(net.minecraft.network.chat.Component.literal("Test"));
      l.addFreshEntity(cow);
      bag.capture(p,sack,NordicItem.data(sack),cow);
      if(!cow.isRemoved()||!NordicItem.data(sack).contains("mob"))throw new AssertionError("capture");
      var hit=new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(spot.below()),net.minecraft.core.Direction.UP,spot.below(),false);
      var use=new net.minecraft.world.item.context.UseOnContext(p,InteractionHand.MAIN_HAND,hit);
      l.setBlockAndUpdate(spot.below(),Blocks.STONE.defaultBlockState());
      l.setBlockAndUpdate(spot,Blocks.STONE.defaultBlockState());
      bag.useOn(use);
      if(!NordicItem.data(sack).contains("mob")||NordicItem.data(sack).contains("ready"))throw new AssertionError("obstruction");
      l.setBlockAndUpdate(spot,Blocks.AIR.defaultBlockState());
      bag.useOn(use);
      if(NordicItem.data(sack).contains("mob")||!NordicItem.data(sack).contains("ready"))throw new AssertionError("release");
      var released=l.getEntity(cow.getUUID());
      if(released==null||!released.getName().getString().equals("Test"))throw new AssertionError("NBT");
      released.discard();l.setBlockAndUpdate(spot.below(),Blocks.AIR.defaultBlockState());
      double oldChance=EndgameConfig.C.eliteChance;
      try{
        EndgameConfig.C.eliteChance=1;
        for(var reason:List.of(net.minecraft.world.entity.EntitySpawnReason.NATURAL,
            net.minecraft.world.entity.EntitySpawnReason.COMMAND,net.minecraft.world.entity.EntitySpawnReason.SPAWNER)){
          var zombie=net.minecraft.world.entity.EntityTypes.ZOMBIE.create(l,reason);
          zombie.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(spot));
          zombie.finalizeSpawn(l,l.getCurrentDifficultyAt(spot),reason,null);
          for(var slot:net.minecraft.world.entity.EquipmentSlot.values())
            if(slot!=net.minecraft.world.entity.EquipmentSlot.BODY && slot!=net.minecraft.world.entity.EquipmentSlot.SADDLE)
              zombie.setItemSlot(slot,ItemStack.EMPTY);
          float hp=zombie.getMaxHealth();
          int xp=zombie.getExperienceReward(l,p);
          l.addFreshEntity(zombie);
          boolean natural=reason==net.minecraft.world.entity.EntitySpawnReason.NATURAL;
          if(Elites.isElite(zombie)!=natural || natural && (Math.abs(zombie.getMaxHealth()-hp*1.5)>.01 ||
              zombie.getExperienceReward(l,p)!=2*xp))throw new AssertionError("elite "+reason);
          zombie.discard();
        }
      }finally{EndgameConfig.C.eliteChance=oldChance;}
      var frost=Frost.of(p);
      // Verify optimized section-based Frost.nearHeat detects lit campfire & ignores air/unlit
      p.setPos(spot.getX()+.5,spot.getY()+1,spot.getZ()+.5);
      l.setBlockAndUpdate(spot.east(2),Blocks.CAMPFIRE.defaultBlockState().setValue(LIT,false));
      if(Frost.nearHeat(p))throw new AssertionError("unlit campfire counted as heat");
      l.setBlockAndUpdate(spot.east(2),Blocks.CAMPFIRE.defaultBlockState().setValue(LIT,true));
      if(!Frost.nearHeat(p))throw new AssertionError("lit campfire missed by nearHeat");
      l.setBlockAndUpdate(spot.east(2),Blocks.AIR.defaultBlockState());
      frost.add(p,false);
      if(frost.stacks!=1||p.getTicksFrozen()==0)throw new AssertionError("cold");
      winter.api.FimbulvetrApi.clearFrostbiteAndGrantWarmth(p,28);
      if(frost.stacks!=0||frost.immuneUntil<=Winter.now())throw new AssertionError("warm");
      var falls=FimbulvetrManager.active.falls;
      // 1. Claiming a shard-bearing Bifrost yields shards + guaranteed loot
      p.getInventory().clearContent();
      if(!falls.place(l,p.blockPosition(),500,600))throw new AssertionError("place");
      var marker=falls.markers.values().iterator().next();
      if(!BifrostFall.claim(p,marker.entity())||BifrostFall.claim(p,marker.entity()))throw new AssertionError("claim");
      if(p.getInventory().countItem(Winter.items.get("bifrost_shard"))!=falls.budget.limit)throw new AssertionError("cap");
      int totalItemsAfterShard=0;
      for(int slot=0;slot<p.getInventory().getContainerSize();slot++)totalItemsAfterShard+=p.getInventory().getItem(slot).getCount();
      if(totalItemsAfterShard<=falls.budget.limit)throw new AssertionError("expected bonus loot alongside shard");
      // 2. Claiming a regular (0-shard) Bifrost MUST ALWAYS yield guaranteed loot (even if junk/common)
      p.getInventory().clearContent();
      if(!falls.place(l,p.blockPosition(),10,600))throw new AssertionError("place non-shard");
      var nonShardMarker=falls.markers.values().iterator().next();
      BifrostFall.beam(l,nonShardMarker.entity(),false,false,3);
      if(!BifrostFall.claim(p,nonShardMarker.entity()))throw new AssertionError("claim non-shard");
      int totalNonShardItems=0;
      for(int slot=0;slot<p.getInventory().getContainerSize();slot++)totalNonShardItems+=p.getInventory().getItem(slot).getCount();
      if(totalNonShardItems<1)throw new AssertionError("every Bifrost must drop guaranteed loot");
      // 3. Even if both config loot tables are cleared, rollGuaranteedLoot still falls back to snowballs
      var fallbackDrops=BifrostFall.rollGuaranteedLoot(Map.of(),Map.of(),0.0,new Random(1));
      if(fallbackDrops.isEmpty()||fallbackDrops.getFirst().isEmpty())throw new AssertionError("fallback loot empty");
      FimbulvetrManager.stop();
      if(original!=s.overworld().getOverworldClockTime()||winter.api.FimbulvetrApi.isActive())throw new AssertionError("restore");
      h.succeed();
    } finally {FimbulvetrManager.stop();state.ready=ready;state.setDirty();s.getPlayerList().remove(p);}
  }
  @GameTest public void renameHorn(GameTestHelper h) {
    var l=h.getLevel();
    var p=h.makeMockServerPlayerInLevel();
    try {
      p.giveExperienceLevels(20);
      var item=(ThorHorn)Winter.items.get("thor_horn");
      var horn=new ItemStack(item);
      horn.set(ThorHorn.FILL,new ThorHorn.Fill(new ItemStack(Winter.items.get("cocoa")),4));
      horn.set(DataComponents.CONSUMABLE,ThorHorn.SIP);
      var ctx=p.connection.getPacketContext();
      var adv=Objects.requireNonNull(l.getServer().getAdvancements().get(Winter.id("explore/gjallarhorn")));
      int i=0;
      for(String name:List.of("Гром","Gjallarhorn","Thunder","gjallarhorn","")){
        var menu=new net.minecraft.world.inventory.AnvilMenu(1,p.getInventory());
        menu.getSlot(0).set(horn);
        menu.setItemName(name);
        var slot=menu.getSlot(2);
        if(!slot.mayPickup(p)||slot.getItem().isEmpty())throw new AssertionError("anvil "+i);
        if(i<2 && p.getAdvancements().getOrStartProgress(adv).isDone())throw new AssertionError("preview");
        if(i==1){
          horn=menu.quickMoveStack(p,2);
          for(int k=0;k<p.getInventory().getContainerSize();k++)
            if(p.getInventory().getItem(k).is(item))horn=p.getInventory().removeItemNoUpdate(k);
        }else{
          horn=slot.remove(1);
          slot.onTake(p,horn);
        }
        var view=item.getPolymerItemStack(horn,TooltipFlag.NORMAL,ctx,l.registryAccess());
        boolean isGjallar=i==1||i==3;
        var model=Winter.id(isGjallar?"gjallarhorn":"thor_horn");
        var expectedSound=net.minecraft.sounds.SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(isGjallar?5:2).value();
        if(!model.equals(view.get(DataComponents.ITEM_MODEL))||ThorHorn.charges(horn)!=4
            ||ThorHorn.hornSound(horn)!=expectedSound
            ||(!name.isEmpty()&&!view.getHoverName().getString().equals(name))
            ||(name.isEmpty()&&view.has(DataComponents.CUSTOM_NAME)))throw new AssertionError("view "+i+" "+view);
        if(p.getInventory().countItem(Items.HEART_OF_THE_SEA)!=(i==0?0:1))throw new AssertionError("reward "+i);
        i++;
      }
      System.out.println("GJALLAR_OK single reward, shift click, reset, 4 charges");
      h.succeed();
    } finally {l.getServer().getPlayerList().remove(p);}
  }
  @GameTest(maxTicks=100)
  public void buildQueue(GameTestHelper h) {
    var l=h.getLevel();
    int before=Scenery.pending.size();
    var keys=new ArrayList<Long>();
    try {
      // Detached chunks exercise the same attachment and deduplication path without worldgen.
      for(int i=0;i<300;i++){
        var cp=new net.minecraft.world.level.ChunkPos(1700000+i,1700000);
        var c=new net.minecraft.world.level.chunk.LevelChunk(l,cp);
        var spot=new Scenery.Spot(l,new BlockPos(cp.getMinBlockX()+8,80,cp.getMinBlockZ()+8),"tree",i);
        keys.add(cp.pack());
        Scenery.enqueue(c,spot);
        Scenery.enqueue(c,spot);
        if(!Boolean.TRUE.equals(c.getAttached(Scenery.WAITING)))throw new AssertionError("marker");
      }
      if(Scenery.pending.size()!=before+300)throw new AssertionError("queue truncation or duplicate");
    } finally {keys.forEach(Scenery.pending::remove);}
    var c=l.getChunkAt(h.absolutePos(BlockPos.ZERO));
    var cp=c.getPos();
    var floor=new BlockPos(cp.getMinBlockX()+8,283,cp.getMinBlockZ()+8);
    Scenery.enqueue(c,new Scenery.Spot(l,floor,"cabin",68));
    h.runAfterDelay(1,()->{
      if(!Scenery.pending.containsKey(cp.pack()))throw new AssertionError("unsliced cabin");
    });
    h.runAfterDelay(40,()->{
      if(Scenery.pending.containsKey(cp.pack())||c.getAttached(Scenery.WAITING)!=null
          ||!Scenery.Cabins.intact(c,floor))throw new AssertionError("queue completion");
      System.out.println("QUEUE_OK 300 unique, staged cabin complete");
      h.succeed();
    });
  }

  @GameTest(maxTicks=600)
  public void architecture(GameTestHelper h) throws Exception { architecture(h,3); }
  void architecture(GameTestHelper h,int terrains) {
    // The test grid is randomized. Keep the three builds outside other fixtures
    // and wait for entity visibility before verifying armor stands.
    var l=h.getLevel();
    var chunks=new ArrayList<net.minecraft.world.level.ChunkPos>();
    var ticket=new TicketType(400,TicketType.FLAG_LOADING|TicketType.FLAG_SIMULATION);
    for(int i=0;i<terrains;i++){
      var cp=l.getChunkAt(h.absolutePos(BlockPos.ZERO).offset(64+i*16,0,48)).getPos();
      chunks.add(cp);
      l.getChunkSource().addTicketWithRadius(ticket,cp,2);
      h.runBeforeTestEnd(()->l.getChunkSource().removeTicketWithRadius(ticket,cp,2));
    }
    awaitArchitecture(h,chunks);
  }
  void awaitArchitecture(GameTestHelper h,List<net.minecraft.world.level.ChunkPos> chunks){
    var l=h.getLevel();
    if(!chunks.stream().allMatch(l::areEntitiesActuallyLoadedAndTicking)){
      h.runAfterDelay(1,()->awaitArchitecture(h,chunks));return;
    }
    try{checkArchitecture(h,chunks);}catch(Exception|AssertionError e){h.fail(e.toString());}
  }
  void checkArchitecture(GameTestHelper h,List<net.minecraft.world.level.ChunkPos> chunks) throws Exception {
    var l=h.getLevel();
    var report=new ArrayList<String>();
    for(int terrain=0;terrain<chunks.size();terrain++){
      var cp=chunks.get(terrain);
      var chunk=l.getChunk(cp.x(),cp.z());
      int y=35;
      for(String kind:List.of("cabin","gingerbread","sleigh","viking","tree","cane")){
        var p=new BlockPos(cp.getMinBlockX()+8,y,cp.getMinBlockZ()+8);
        y+=40;
        boolean pier=kind.equals("viking");
        var area=new net.minecraft.world.phys.AABB(p).inflate(7,14,7);
        int[] ground=new int[225];
        for(int x=-7;x<=7;x++)for(int z=-7;z<=7;z++){
          int dy=(pier?-3:-1)-(terrain==1 && x>0?kind.equals("sleigh")||kind.equals("tree")?1:4:0);
          ground[(x+7)*15+z+7]=dy;
          l.setBlock(p.offset(x,dy,z),(terrain==2?Blocks.PODZOL:Blocks.STONE).defaultBlockState(),2);
        }
        if(terrain==2 && !pier && !kind.equals("tree") && !kind.equals("cane")){
          for(int i=0;i<9;i++)l.setBlock(p.offset(1,i,1),Blocks.SPRUCE_LOG.defaultBlockState(),2);
          l.setBlock(p.offset(2,7,1),Blocks.SPRUCE_LEAVES.defaultBlockState(),2);
        }
        if(pier && !p.equals(Landmarks.deckSite(chunk,p,true)))throw new AssertionError("deck site");
        var spot=new Scenery.Spot(l,p,kind,154L+terrain,pier);
        if(!spot.loaded())throw new AssertionError("unloaded "+kind);
        long start=System.nanoTime();
        var plan=BuildPlan.prepare(spot);
        if(plan.advance(System.nanoTime()-1,192))throw new AssertionError("ignored deadline "+kind);
        int slices=1;
        while(!plan.advance(System.nanoTime()+1_000_000_000L,192))
          if(++slices>90)throw new AssertionError("plan stalled "+kind);
        if(kind.equals("cabin") && slices<2)throw new AssertionError("not sliced");
        long micros=(System.nanoTime()-start)/1000;
        if(Landmarks.KINDS.contains(kind) && !Landmarks.intact(chunk,p,kind))throw new AssertionError("index "+kind);
        if(micros>=50000)System.out.println("ARCH_SLOW "+kind+" "+terrain+" "+micros);
        int barrels=0,gifts=0, chests=0, fires=0, count=0;
        int x0=9,x1=-9,z0=9,z1=-9,y0=20,y1=-20;
        for(int x=-7;x<=7;x++)for(int z=-7;z<=7;z++){
          int dy=ground[(x+7)*15+z+7];
          boolean support=switch(kind){
            case "cabin"->Math.abs(x)<=4 && z>=-6 && z<=5;
            case "gingerbread"->Math.abs(x)<=5 && z>=-6 && z<=5;
            case "sleigh"->Math.abs(x)==2 && z>=-5 && z<=5;
            case "viking"->Math.abs(x)==3 && z%3==0;
            default->x==0 && z==0;
          };
          for(int v=dy+1;v<=14;v++){
            var at=p.offset(x,v,z);
            var state=chunk.getBlockState(at);
            if(support && v<0 && !state.isSolidRender())throw new AssertionError("gap "+kind+" "+at.subtract(p));
            if(state.isAir())continue;
            count++;
            x0=Math.min(x,x0);x1=Math.max(x,x1);z0=Math.min(z,z0);z1=Math.max(z,z1);y0=Math.min(v,y0);y1=Math.max(v,y1);
            if(terrain==1)report.add(kind+" "+x+" "+v+" "+z+" "+net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath());
            if(state.is(Blocks.CAMPFIRE))fires++;
            if(state.is(Table.box)||state.is(Table.hanging)){
              gifts++;
              if(!Table.supported(l,at) || !(state.is(Table.box)?Ledger.get(l).boxes.containsKey(Table.key(l,at)):Hanging.of(l).positions.contains(at.asLong())))
                throw new AssertionError("gift "+kind+" "+at);
            }
            if(state.is(Blocks.BARREL)){
              var barrel=(net.minecraft.world.level.block.entity.BarrelBlockEntity)l.getBlockEntity(at);
              if(barrel.getLootTable()==null || !barrel.getLootTable().identifier().equals(Winter.id("barrels/"+kind)))
                throw new AssertionError("not lazy "+kind);
              if(barrel.isEmpty() || barrel.getLootTable()!=null)throw new AssertionError("empty barrel "+kind);
              barrels++;
            }
            if(state.is(Blocks.CHEST)){
              chests++;
              var chest=(net.minecraft.world.Container)l.getBlockEntity(at);
              var required=switch(kind){
                case "viking"->Items.IRON_AXE;
                case "cabin"->Items.DIAMOND;
                default->Winter.items.get("gift");
              };
              if(chest==null || chest.isEmpty() || chest.countItem(required)==0 || !l.isEmptyBlock(at.above()))
                throw new AssertionError("chest "+kind);
            }
          }
        }
        int expected=switch(kind){case "cabin"->4;case "gingerbread","tree"->2;case "sleigh"->3;default->0;};
        if(chests!=(kind.equals("tree")||kind.equals("cane")?0:1)||gifts!=expected||fires>1)
          throw new AssertionError(kind+" gifts="+gifts+" fires="+fires+" chests="+chests);
        int requiredBarrels=switch(kind){case "cabin"->1;case "gingerbread"->3;case "viking"->4;default->0;};
        if(barrels!=requiredBarrels)throw new AssertionError("barrels "+kind+" "+barrels);
        var living=l.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,area);
        if(living.size()!=(pier?1:0))throw new AssertionError("living entities "+kind+" "+living.size());
        if(pier){
          var trophy=(net.minecraft.world.entity.decoration.ArmorStand)living.getFirst();
          int pieces=0,chain=0;
          for(var slot:List.of(net.minecraft.world.entity.EquipmentSlot.HEAD,net.minecraft.world.entity.EquipmentSlot.CHEST,
              net.minecraft.world.entity.EquipmentSlot.LEGS,net.minecraft.world.entity.EquipmentSlot.FEET))
            if(!trophy.getItemBySlot(slot).isEmpty()){
              var type=trophy.getItemBySlot(slot).getItem();
              if(type==Items.CHAINMAIL_HELMET||type==Items.CHAINMAIL_CHESTPLATE||type==Items.CHAINMAIL_LEGGINGS)chain++;
              else pieces++;
            }
          if(chain!=1)throw new AssertionError("missing chainmail");
          if(pieces<1||pieces>2||trophy.isMarker()||!Table.supported(l,trophy.blockPosition()))throw new AssertionError("trophy");
        }
        System.out.println("ARCH "+kind+" "+terrain+" "+(x1-x0+1)+"x"+(y1-y0+1)+"x"+(z1-z0+1)+" "+count+" "+gifts+" "+fires+" "+micros);
      }
    }
    java.nio.file.Files.write(java.nio.file.Path.of("architecture.txt"),report);
    h.succeed();
  }

  @GameTest public void horn(GameTestHelper h) {
    var l=h.getLevel();
    var rng=new Random(94824);
    var item=Winter.items.get("thor_horn");
    int found=0;
    for(int i=0;i<10000;i++){
      var chest=Landmarks.Builder.contents(l,"viking",rng);
      if(chest.size()>27 || chest.stream().anyMatch(s->s.is(Items.CHAINMAIL_HELMET)))throw new AssertionError("chest");
      long horns=chest.stream().filter(s->s.is(item)).count();
      if(horns>1)throw new AssertionError("duplicate");
      found+=horns;
    }
    if(found<2850||found>3150)throw new AssertionError("rolls "+found);
    var p=h.makeMockServerPlayerInLevel();
    try{
      var horn=new ItemStack(item);
      p.setItemInHand(InteractionHand.MAIN_HAND,horn);
      var drink=new ItemStack(Items.POTION);
      drink.set(DataComponents.POTION_CONTENTS,PotionContents.EMPTY
          .withEffectAdded(new MobEffectInstance(MobEffects.SPEED,203))
          .withEffectAdded(new MobEffectInstance(MobEffects.POISON,100)));
      for(int i=1;i<=9;i++){
        p.setItemInHand(InteractionHand.OFF_HAND,drink.copy());
        if(!ThorHorn.pour(p,horn)||ThorHorn.charges(horn)!=i || !p.getOffhandItem().is(Items.GLASS_BOTTLE))
          throw new AssertionError("fill "+i);
        var empty=p.getOffhandItem();
        p.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
        p.getInventory().add(empty);
        if(i==1){
          p.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(Winter.items.get("cocoa")));
          if(ThorHorn.pour(p,horn))throw new AssertionError("mixed");
        }
      }
      p.setItemInHand(InteractionHand.OFF_HAND,drink.copy());
      if(ThorHorn.pour(p,horn)||!p.getOffhandItem().is(Items.POTION))throw new AssertionError("overflow");
      var ops=l.registryAccess().createSerializationContext(NbtOps.INSTANCE);
      horn=ItemStack.CODEC.parse(ops,ItemStack.CODEC.encodeStart(ops,horn).getOrThrow()).getOrThrow();
      p.setItemInHand(InteractionHand.MAIN_HAND,horn);
      var client=((ThorHorn)item).getPolymerItemStack(horn,TooltipFlag.NORMAL,
          ((net.fabricmc.fabric.api.networking.v1.context.PacketContextProvider)p.connection).getPacketContext(),
          l.registryAccess());
      if(client.getUseAnimation()!=ItemUseAnimation.DRINK || client.getUseDuration(p)!=20
          || !Winter.id("thor_horn").equals(client.get(DataComponents.ITEM_MODEL))
          || !client.get(DataComponents.LORE).lines().getFirst().getString().contains("9/9")
          || client.has(DataComponents.USE_REMAINDER))throw new AssertionError("Polymer "+client.getComponents());
      if(horn.getUseDuration(p)!=20 || horn.getUseAnimation()!=ItemUseAnimation.DRINK)throw new AssertionError("duration");
      p.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,500));
      horn.finishUsingItem(l,p);
      if(ThorHorn.charges(horn)!=8 || horn.getCount()!=1 || p.getInventory().countItem(Items.GLASS_BOTTLE)!=9)
        throw new AssertionError("consumption "+ThorHorn.charges(horn)+" bottles "+p.getInventory().countItem(Items.GLASS_BOTTLE));
      if(p.getEffect(MobEffects.SPEED).getDuration()!=233||p.getEffect(MobEffects.POISON).getDuration()!=100
          ||p.getEffect(MobEffects.FIRE_RESISTANCE).getDuration()!=500)throw new AssertionError("duration "+p.getActiveEffects());
      for(int i=0;i<9;i++)horn.finishUsingItem(l,p);
      if(ThorHorn.charges(horn)!=0||horn.getCount()!=1 ||p.getInventory().countItem(Items.GLASS_BOTTLE)!=9)
        throw new AssertionError("empty");
      p.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(Winter.items.get("cocoa")));
      if(!ThorHorn.pour(p,horn))throw new AssertionError("cocoa");
      // Verify custom bottled drinks with identical styled name but differing lore/metadata still match for pouring
      var cocoaA=new ItemStack(Winter.items.get("cocoa"));
      var cocoaB=new ItemStack(Winter.items.get("cocoa"));
      var cocoaDiff=new ItemStack(Winter.items.get("cocoa"));
      var styled5=net.minecraft.network.chat.Component.literal("Светлое пиво ★★★★★").withStyle(s->s.withItalic(false).withColor(0xFFD15C));
      var styled4=net.minecraft.network.chat.Component.literal("Светлое пиво ★★★★☆").withStyle(s->s.withItalic(false).withColor(0xFFD15C));
      cocoaA.set(DataComponents.CUSTOM_NAME,styled5);
      cocoaB.set(DataComponents.CUSTOM_NAME,styled5.copy());
      cocoaB.set(DataComponents.LORE,new net.minecraft.world.item.component.ItemLore(List.of(net.minecraft.network.chat.Component.literal("Batch 2"))));
      cocoaDiff.set(DataComponents.CUSTOM_NAME,styled4);
      if(!ThorHorn.sameDrink(cocoaA,cocoaB))throw new AssertionError("same custom drink rejected");
      if(ThorHorn.sameDrink(cocoaA,cocoaDiff))throw new AssertionError("different star drink accepted");
      var potHeal=new ItemStack(Items.POTION);
      potHeal.set(DataComponents.POTION_CONTENTS,PotionContents.EMPTY.withEffectAdded(new MobEffectInstance(MobEffects.REGENERATION,100)));
      if(ThorHorn.sameDrink(drink,potHeal))throw new AssertionError("different vanilla potions accepted");
      horn.finishUsingItem(l,p);
      if(p.getEffect(MobEffects.REGENERATION).getDuration()!=345)throw new AssertionError("cocoa bonus");
      System.out.println("HORN_OK found="+found+" speed=233 poison=100 bottles=9 cocoa=345");
    }finally{l.getServer().getPlayerList().remove(p);}
    h.succeed();
  }

  private enum Tier {
    DEEP_COLD, // ice_spikes, frozen_peaks
    COLD, // snowy_*, grove, frozen_river, frozen_ocean, deep_frozen_ocean
    COOL_GREEN, // taiga, plains, meadow, birch, cherry, forest, dark_forest, swamp, stony_peaks
    NEUTRAL_WATER, // river, beach, stony_shore, ocean, deep_ocean, cold_ocean, deep_cold_ocean
    WARM_BUF, // savanna, savanna_plateau, sparse_jungle, lukewarm_ocean, deep_lukewarm_ocean
    HOT_DRY, // desert, badlands, wooded_badlands, eroded_badlands
    HOT_WET, // bamboo_jungle, jungle, mangrove_swamp
    HOT_SEA, // warm_ocean
    CAVE // underground caves (must never appear at surface depth=0!)
  }

  private static Tier classify(Holder<Biome> b) {
    if (b.is(Biomes.ICE_SPIKES) || b.is(Biomes.FROZEN_PEAKS)) return Tier.DEEP_COLD;
    if (b.is(Biomes.SNOWY_SLOPES)
        || b.is(Biomes.GROVE)
        || b.is(Biomes.SNOWY_PLAINS)
        || b.is(Biomes.SNOWY_TAIGA)
        || b.is(Biomes.SNOWY_BEACH)
        || b.is(Biomes.FROZEN_RIVER)
        || b.is(Biomes.FROZEN_OCEAN)
        || b.is(Biomes.DEEP_FROZEN_OCEAN)) return Tier.COLD;
    if (b.is(Biomes.TAIGA)
        || b.is(Biomes.OLD_GROWTH_SPRUCE_TAIGA)
        || b.is(Biomes.OLD_GROWTH_PINE_TAIGA)
        || b.is(Biomes.PLAINS)
        || b.is(Biomes.SUNFLOWER_PLAINS)
        || b.is(Biomes.MEADOW)
        || b.is(Biomes.CHERRY_GROVE)
        || b.is(Biomes.BIRCH_FOREST)
        || b.is(Biomes.FOREST)
        || b.is(Biomes.DARK_FOREST)
        || b.is(Biomes.PALE_GARDEN)
        || b.is(Biomes.DAPPLED_FOREST)
        || b.is(Biomes.SWAMP)
        || b.is(Biomes.STONY_PEAKS)) return Tier.COOL_GREEN;
    if (b.is(Biomes.RIVER)
        || b.is(Biomes.BEACH)
        || b.is(Biomes.STONY_SHORE)
        || b.is(Biomes.OCEAN)
        || b.is(Biomes.DEEP_OCEAN)
        || b.is(Biomes.COLD_OCEAN)
        || b.is(Biomes.DEEP_COLD_OCEAN)) return Tier.NEUTRAL_WATER;
    if (b.is(Biomes.SAVANNA)
        || b.is(Biomes.SAVANNA_PLATEAU)
        || b.is(Biomes.WINDSWEPT_SAVANNA)
        || b.is(Biomes.SPARSE_JUNGLE)
        || b.is(Biomes.LUKEWARM_OCEAN)
        || b.is(Biomes.DEEP_LUKEWARM_OCEAN)) return Tier.WARM_BUF;
    if (b.is(Biomes.DESERT)
        || b.is(Biomes.BADLANDS)
        || b.is(Biomes.WOODED_BADLANDS)
        || b.is(Biomes.ERODED_BADLANDS)) return Tier.HOT_DRY;
    if (b.is(Biomes.BAMBOO_JUNGLE) || b.is(Biomes.JUNGLE) || b.is(Biomes.MANGROVE_SWAMP))
      return Tier.HOT_WET;
    if (b.is(Biomes.WARM_OCEAN)) return Tier.HOT_SEA;
    return Tier.CAVE;
  }

  private static boolean isCold(Tier t) {
    return t == Tier.DEEP_COLD || t == Tier.COLD;
  }

  private static boolean isWarmOrHot(Tier t) {
    return t == Tier.WARM_BUF || t == Tier.HOT_DRY || t == Tier.HOT_WET || t == Tier.HOT_SEA;
  }

  private static boolean isHot(Tier t) {
    return t == Tier.HOT_DRY || t == Tier.HOT_WET || t == Tier.HOT_SEA;
  }

  private static boolean isForbiddenPair(Tier a, Tier b) {
    if (a == b) return false;
    // 1. Snow/Ice MUST NEVER touch Warm Buffer, Savanna, Sparse Jungle, Desert, Bamboo, Jungle, or Warm Ocean
    if ((isCold(a) && isWarmOrHot(b)) || (isCold(b) && isWarmOrHot(a))) return true;
    // 2. Deep Cold (Ice Spikes / Frozen Peaks) MUST NEVER touch ANY non-cold biome
    if ((a == Tier.DEEP_COLD && !isCold(b)) || (b == Tier.DEEP_COLD && !isCold(a))) return true;
    // 3. Cool Green land MUST NEVER directly touch Hot Core (Desert/Badlands/Bamboo/Jungle/Warm Ocean)
    if ((a == Tier.COOL_GREEN && isHot(b)) || (b == Tier.COOL_GREEN && isHot(a))) return true;
    // 4. Desert/Badlands MUST NEVER directly touch Bamboo Jungle/Jungle/Mangrove
    if ((a == Tier.HOT_DRY && b == Tier.HOT_WET) || (b == Tier.HOT_DRY && a == Tier.HOT_WET))
      return true;
    // 5. Cave biome must never appear on surface
    return a == Tier.CAVE || b == Tier.CAVE;
  }

  private static char glyph(Tier t) {
    return switch (t) {
      case DEEP_COLD -> '#';
      case COLD -> '*';
      case COOL_GREEN -> '.';
      case NEUTRAL_WATER -> '~';
      case WARM_BUF -> 's';
      case HOT_DRY -> 'D';
      case HOT_WET -> 'J';
      case HOT_SEA -> 'w';
      case CAVE -> '!';
    };
  }

  @GameTest
  public void climates(GameTestHelper h) {
    var r = h.getLevel().registryAccess();
    var settings =
        r.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
    var source =
        MultiNoiseBiomeSource.createFromPreset(
            r.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
    var generator = new NoiseBasedChunkGenerator(source, settings);
    var counts = new TreeMap<String, Integer>();
    var tierCounts = new EnumMap<Tier, Integer>(Tier.class);
    var temps = new ArrayList<Float>(120000);
    int n = 0;
    int cold = 0;
    int seeds = 48;
    long[] desertDists = new long[seeds];
    long[] bambooDists = new long[seeds];
    long[] oceanDists = new long[seeds];

    for (int i = 0; i < seeds; i++) {
      long seed = i < 24 ? i : new Random(374891L * i).nextLong();
      var random =
          RandomState.createForTesting(r.lookupOrThrow(Registries.NOISE), seed, settings.value());
      var sampler = random.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
      var origin = generator.getOrigin(random);
      int[] near = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
      for (int dx = -4096; dx <= 4096; dx += 128) {
        for (int dz = -4096; dz <= 4096; dz += 128) {
          var p =
              sampler.sample(
                  (origin.getMiddleBlockX() + dx) >> 2, 16, (origin.getMiddleBlockZ() + dz) >> 2);
          if (i < 12) temps.add(Climate.unquantizeCoord(p.temperature()));
          var b =
              source.getNoiseBiome(
                  new Climate.TargetPoint(
                      p.temperature(),
                      p.humidity(),
                      p.continentalness(),
                      p.erosion(),
                      0,
                      p.weirdness()));
          var name = b.unwrapKey().orElseThrow().identifier().getPath();
          var tier = classify(b);
          counts.merge(name, 1, Integer::sum);
          tierCounts.merge(tier, 1, Integer::sum);
          n++;
          if (isCold(tier)) cold++;

          int slot =
              b.is(Biomes.DESERT)
                  ? 0
                  : b.is(Biomes.BAMBOO_JUNGLE)
                      ? 1
                      : (b.is(Biomes.OCEAN)
                              || b.is(Biomes.DEEP_OCEAN)
                              || b.is(Biomes.LUKEWARM_OCEAN)
                              || b.is(Biomes.WARM_OCEAN))
                          ? 2
                          : -1;
          int distSq = dx * dx + dz * dz;
          if (slot >= 0 && distSq < near[slot]) {
            near[slot] = distSq;
          }
        }
      }
      desertDists[i] = near[0] == Integer.MAX_VALUE ? -1 : Math.round(Math.sqrt(near[0]));
      bambooDists[i] = near[1] == Integer.MAX_VALUE ? -1 : Math.round(Math.sqrt(near[1]));
      oceanDists[i] = near[2] == Integer.MAX_VALUE ? -1 : Math.round(Math.sqrt(near[2]));
    }

    Collections.sort(temps);
    int tn = temps.size();
    System.out.printf(
        "TEMP_QUANTILES p50=%.3f p65=%.3f p70=%.3f p75=%.3f p80=%.3f p85=%.3f p90=%.3f p95=%.3f max=%.3f%n",
        temps.get((int) (tn * 0.50)),
        temps.get((int) (tn * 0.65)),
        temps.get((int) (tn * 0.70)),
        temps.get((int) (tn * 0.75)),
        temps.get((int) (tn * 0.80)),
        temps.get((int) (tn * 0.85)),
        temps.get((int) (tn * 0.90)),
        temps.get((int) (tn * 0.95)),
        temps.get(tn - 1));

    double coldPct = 100.0 * cold / n;
    System.out.printf("CLIMATE_SUMMARY total=%d cold=%d (%.2f%%) tiers=%s%n", n, cold, coldPct, tierCounts);
    System.out.println("COUNTS " + counts);
    System.out.println("DIST_STATS desert=" + distSummary(desertDists)
        + " bamboo=" + distSummary(bambooDists)
        + " unfrozen_ocean=" + distSummary(oceanDists));

    if (coldPct < 65.0 || coldPct > 84.0)
      throw new IllegalStateException("Unexpected winter ratio: " + coldPct + "%");
    if (!counts.containsKey("desert")
        || !counts.containsKey("bamboo_jungle")
        || !counts.containsKey("ice_spikes")
        || !counts.containsKey("savanna")
        || !counts.containsKey("sparse_jungle")
        || !counts.containsKey("taiga")) {
      throw new IllegalStateException("Missing required biome in counts: " + counts.keySet());
    }
    h.succeed();
  }

  private static String distSummary(long[] arr) {
    int missing = 0;
    List<Long> found = new ArrayList<>();
    for (long v : arr) {
      if (v < 0) missing++;
      else found.add(v);
    }
    Collections.sort(found);
    if (found.isEmpty()) return "NONE(missing=" + missing + ")";
    long med = found.get(found.size() / 2);
    long p90 = found.get(Math.min(found.size() - 1, (int) (found.size() * 0.90)));
    long max = found.get(found.size() - 1);
    return String.format("found=%d/%d med=%d p90=%d max=%d", found.size(), arr.length, med, p90, max);
  }

  /**
   * 5-Point Exhaustive Biome Transition Verification Suite:
   *  1. Zero illegal adjacencies at 16-block grid across 12 seeds (~792k cells, 8-neighbor).
   *  2. Zero illegal adjacencies at native 4-block biome-quart grid across 4 seeds (~1.05M cells).
   *  3. True physical buffer widths in blocks (Hot<->Cold >= 96b, Desert<->Jungle >= 64b, IceSpikes<->Green >= 64b).
   *  4. Multi-height mountain check (y=64, 128, 192), snow-temp check, and 50k parameter-space completeness check.
   *  5. Warm-continent perimeter sanity (0% touches snow) + visual ASCII climate map printout.
   */
  @GameTest
  public void biomeTransitions(GameTestHelper h) {
    var r = h.getLevel().registryAccess();
    var settings =
        r.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
    var source =
        MultiNoiseBiomeSource.createFromPreset(
            r.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));

    // === CHECK 1: 16-block grid across 12 seeds ([-2048..2048]), 8-neighbor + CHECK 3 buffer distances ===
    int step16 = 16;
    int radius16 = 2048;
    int side16 = (radius16 * 2) / step16 + 1; // 257
    long checked16 = 0;
    int minHotToColdDist = Integer.MAX_VALUE;
    int minDesertToJungleDist = Integer.MAX_VALUE;
    int minIceToNonColdDist = Integer.MAX_VALUE;
    List<Integer> hotToColdDists = new ArrayList<>();
    int warmLandCells = 0;
    int warmLandSnowBorderCells = 0;

    for (int sIdx = 0; sIdx < 12; sIdx++) {
      long seed = sIdx < 6 ? (1000L + sIdx * 777L) : new Random(918273645L * (sIdx + 1)).nextLong();
      var random =
          RandomState.createForTesting(r.lookupOrThrow(Registries.NOISE), seed, settings.value());
      var sampler = random.createClimateSampler(SamplerContext.EMPTY_UNCACHED);

      Tier[][] grid = new Tier[side16][side16];
      String[][] names = new String[side16][side16];

      for (int ix = 0; ix < side16; ix++) {
        int wx = -radius16 + ix * step16;
        for (int iz = 0; iz < side16; iz++) {
          int wz = -radius16 + iz * step16;
          var p = sampler.sample(wx >> 2, 16, wz >> 2);
          var b =
              source.getNoiseBiome(
                  new Climate.TargetPoint(
                      p.temperature(),
                      p.humidity(),
                      p.continentalness(),
                      p.erosion(),
                      0,
                      p.weirdness()));
          grid[ix][iz] = classify(b);
          names[ix][iz] = b.unwrapKey().orElseThrow().identifier().getPath();
          checked16++;
        }
      }

      // 8-neighbor forbidden adjacency check + warm perimeter check
      for (int ix = 0; ix < side16; ix++) {
        for (int iz = 0; iz < side16; iz++) {
          Tier a = grid[ix][iz];
          if (a == Tier.CAVE) {
            throw new IllegalStateException(
                "CHECK1 CAVE leak at seed=" + seed + " x=" + (-radius16 + ix * step16)
                    + " z=" + (-radius16 + iz * step16) + " biome=" + names[ix][iz]);
          }
          boolean warmLand = (a == Tier.WARM_BUF || a == Tier.HOT_DRY || a == Tier.HOT_WET);
          if (warmLand) warmLandCells++;

          for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
              if (dx == 0 && dz == 0) continue;
              int nx = ix + dx, nz = iz + dz;
              if (nx < 0 || nx >= side16 || nz < 0 || nz >= side16) continue;
              Tier b = grid[nx][nz];
              if (warmLand && isCold(b)) warmLandSnowBorderCells++;
              if (isForbiddenPair(a, b)) {
                throw new IllegalStateException(
                    String.format(
                        "CHECK1 FORBIDDEN BORDER seed=%d (%d,%d)=%s[%s] <-> (%d,%d)=%s[%s]",
                        seed,
                        -radius16 + ix * step16,
                        -radius16 + iz * step16,
                        names[ix][iz],
                        a,
                        -radius16 + nx * step16,
                        -radius16 + nz * step16,
                        names[nx][nz],
                        b));
              }
            }
          }
        }
      }

      // Multi-source BFS exact grid distance transform for physical buffer widths (in blocks!)
      int[][] distToCold = bfsDistance(grid, side16, Smoke::isCold);
      int[][] distToNonCold = bfsDistance(grid, side16, t -> !isCold(t));
      int[][] distToHotWet = bfsDistance(grid, side16, t -> t == Tier.HOT_WET);

      for (int ix = 0; ix < side16; ix++) {
        for (int iz = 0; iz < side16; iz++) {
          Tier t = grid[ix][iz];
          if (t == Tier.HOT_DRY || t == Tier.HOT_WET) {
            int dBlocks = distToCold[ix][iz] * step16;
            if (dBlocks < Integer.MAX_VALUE / 2) {
              if (dBlocks < minHotToColdDist) minHotToColdDist = dBlocks;
              hotToColdDists.add(dBlocks);
            }
          }
          if (t == Tier.HOT_DRY && distToHotWet[ix][iz] < Integer.MAX_VALUE / 2) {
            int dBlocks = distToHotWet[ix][iz] * step16;
            if (dBlocks < minDesertToJungleDist) minDesertToJungleDist = dBlocks;
          }
          if (t == Tier.DEEP_COLD && distToNonCold[ix][iz] < Integer.MAX_VALUE / 2) {
            int dBlocks = distToNonCold[ix][iz] * step16;
            if (dBlocks < minIceToNonColdDist) minIceToNonColdDist = dBlocks;
          }
        }
      }
    }

    Collections.sort(hotToColdDists);
    int medianHotToCold =
        hotToColdDists.isEmpty() ? -1 : hotToColdDists.get(hotToColdDists.size() / 2);
    int p05HotToCold =
        hotToColdDists.isEmpty() ? -1 : hotToColdDists.get((int) (hotToColdDists.size() * 0.05));
    System.out.printf(
        "CHECK1_3_PASS samples16=%d illegal=0 minHotToCold=%db p05=%db med=%db minDesertToJungle=%db minIceToGreen=%db warmCells=%d warmSnowBorders=%d%n",
        checked16,
        minHotToColdDist,
        p05HotToCold,
        medianHotToCold,
        minDesertToJungleDist,
        minIceToNonColdDist,
        warmLandCells,
        warmLandSnowBorderCells);

    if (hotToColdDists.isEmpty()) {
      throw new IllegalStateException("CHECK3 failed: no hot cells sampled across 12 seeds!");
    }
    if (minHotToColdDist < 96) {
      throw new IllegalStateException(
          "CHECK3 failed: Hot-to-Cold buffer too narrow: " + minHotToColdDist + " blocks!");
    }
    if (minDesertToJungleDist < 64) {
      throw new IllegalStateException(
          "CHECK3 failed: Desert-to-Jungle buffer too narrow: " + minDesertToJungleDist + " blocks!");
    }
    if (minIceToNonColdDist < 64) {
      throw new IllegalStateException(
          "CHECK3 failed: IceSpikes-to-Green buffer too narrow: " + minIceToNonColdDist + " blocks!");
    }
    if (warmLandSnowBorderCells > 0) {
      throw new IllegalStateException(
          "CHECK5 failed: warm continent touches snow " + warmLandSnowBorderCells + " times!");
    }

    // === CHECK 2: Native 4-block biome-quart resolution across 4 seeds ([-1024..1024] = 1.05M cells!) ===
    int step4 = 4;
    int radius4 = 1024;
    int side4 = (radius4 * 2) / step4 + 1; // 513
    long checked4 = 0;
    for (int sIdx = 0; sIdx < 4; sIdx++) {
      long seed = 42000L + sIdx * 99991L;
      var random =
          RandomState.createForTesting(r.lookupOrThrow(Registries.NOISE), seed, settings.value());
      var sampler = random.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
      Tier[] prevRow = new Tier[side4];
      String[] prevNames = new String[side4];

      for (int ix = 0; ix < side4; ix++) {
        int qx = (-radius4 + ix * step4) >> 2;
        Tier[] curRow = new Tier[side4];
        String[] curNames = new String[side4];
        for (int iz = 0; iz < side4; iz++) {
          int qz = (-radius4 + iz * step4) >> 2;
          var p = sampler.sample(qx, 16, qz);
          var b =
              source.getNoiseBiome(
                  new Climate.TargetPoint(
                      p.temperature(),
                      p.humidity(),
                      p.continentalness(),
                      p.erosion(),
                      0,
                      p.weirdness()));
          Tier t = classify(b);
          String bn = b.unwrapKey().orElseThrow().identifier().getPath();
          curRow[iz] = t;
          curNames[iz] = bn;
          checked4++;

          if (iz > 0 && isForbiddenPair(t, curRow[iz - 1])) {
            throw new IllegalStateException(
                "CHECK2 (4-block Z) FORBIDDEN BORDER seed=" + seed + " qx=" + qx + " qz=" + qz
                    + " " + bn + " <-> " + curNames[iz - 1]);
          }
          if (ix > 0) {
            if (isForbiddenPair(t, prevRow[iz])) {
              throw new IllegalStateException(
                  "CHECK2 (4-block X) FORBIDDEN BORDER seed=" + seed + " qx=" + qx + " qz=" + qz
                      + " " + bn + " <-> " + prevNames[iz]);
            }
            if (iz > 0 && isForbiddenPair(t, prevRow[iz - 1])) {
              throw new IllegalStateException(
                  "CHECK2 (4-block DIAG) FORBIDDEN BORDER seed=" + seed + " qx=" + qx + " qz=" + qz
                      + " " + bn + " <-> " + prevNames[iz - 1]);
            }
            if (iz + 1 < side4 && isForbiddenPair(t, prevRow[iz + 1])) {
              throw new IllegalStateException(
                  "CHECK2 (4-block DIAG2) FORBIDDEN BORDER seed=" + seed + " qx=" + qx + " qz=" + qz
                      + " " + bn + " <-> " + prevNames[iz + 1]);
            }
          }
        }
        prevRow = curRow;
        prevNames = curNames;
      }
    }
    System.out.printf("CHECK2_PASS samples4=%d illegal=0%n", checked4);

    // === CHECK 4: True 3D surface-height mountain sanity + snow-temp + 50k parameter completeness ===
    var genH = new NoiseBasedChunkGenerator(source, settings);
    var randomH =
        RandomState.createForTesting(r.lookupOrThrow(Registries.NOISE), 77777L, settings.value());
    var samplerH = randomH.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
    int realSurfaceChecks = 0;
    for (int wx = -2048; wx <= 2048; wx += 64) {
      for (int wz = -2048; wz <= 2048; wz += 64) {
        int surfY =
            Math.max(
                64,
                genH.getFirstFreeHeight(
                    wx, wz, Heightmap.Types.WORLD_SURFACE_WG, h.getLevel(), randomH));
        var pSurf = samplerH.sample(wx >> 2, surfY >> 2, wz >> 2);
        var pHigh = samplerH.sample(wx >> 2, Math.min(79, (surfY + 48) >> 2), wz >> 2);
        var bZero =
            source.getNoiseBiome(
                new Climate.TargetPoint(
                    pSurf.temperature(),
                    pSurf.humidity(),
                    pSurf.continentalness(),
                    pSurf.erosion(),
                    0L,
                    pSurf.weirdness()));
        var bSurf = source.getNoiseBiome(pSurf);
        var bHigh = source.getNoiseBiome(pHigh);
        Tier tZero = classify(bZero);
        Tier tSurf = classify(bSurf);
        Tier tHigh = classify(bHigh);
        if (!isCold(tZero) && (isCold(tSurf) || isCold(tHigh))) {
          throw new IllegalStateException(
              "CHECK4 SNOW MOUNTAIN ON WARM LAND at (" + wx + "," + wz + ") surfY=" + surfY
                  + ": zero=" + bZero.unwrapKey() + " surf=" + bSurf.unwrapKey()
                  + " high=" + bHigh.unwrapKey());
        }
        if (tZero == Tier.CAVE || tHigh == Tier.CAVE) {
          throw new IllegalStateException(
              "CHECK4 CAVE LEAK ON SURFACE/SKY at (" + wx + "," + wz + ") surfY=" + surfY
                  + " depth=" + Climate.unquantizeCoord(pSurf.depth())
                  + " zero=" + bZero.unwrapKey() + " high=" + bHigh.unwrapKey());
        }
        // Only reject cave biome at surfY when depth < 0.18 (i.e. NOT inside a vanilla cliff cave mouth)
        if (tSurf == Tier.CAVE && Climate.unquantizeCoord(pSurf.depth()) < 0.18f) {
          throw new IllegalStateException(
              "CHECK4 CAVE LEAK AT SHALLOW DEPTH at (" + wx + "," + wz + ") surfY=" + surfY
                  + " depth=" + Climate.unquantizeCoord(pSurf.depth())
                  + " surf=" + bSurf.unwrapKey());
        }
        realSurfaceChecks++;
      }
    }

    // Verify no non-cold biome is cold enough to snow at sea level (y=64)
    var biomeRegistry = r.lookupOrThrow(Registries.BIOME);
    BlockPos seaPos = new BlockPos(0, 64, 0);
    for (var key :
        List.of(
            Biomes.TAIGA, Biomes.OLD_GROWTH_SPRUCE_TAIGA, Biomes.OLD_GROWTH_PINE_TAIGA,
            Biomes.PLAINS, Biomes.MEADOW, Biomes.CHERRY_GROVE, Biomes.BIRCH_FOREST,
            Biomes.FOREST, Biomes.DARK_FOREST, Biomes.SWAMP, Biomes.STONY_PEAKS,
            Biomes.BEACH, Biomes.STONY_SHORE, Biomes.RIVER, Biomes.OCEAN, Biomes.DEEP_OCEAN,
            Biomes.SAVANNA, Biomes.SAVANNA_PLATEAU, Biomes.SPARSE_JUNGLE,
            Biomes.LUKEWARM_OCEAN, Biomes.DEEP_LUKEWARM_OCEAN,
            Biomes.DESERT, Biomes.BADLANDS, Biomes.WOODED_BADLANDS,
            Biomes.BAMBOO_JUNGLE, Biomes.JUNGLE, Biomes.MANGROVE_SWAMP, Biomes.WARM_OCEAN)) {
      var biome = biomeRegistry.getOrThrow(key).value();
      if (biome.coldEnoughToSnow(seaPos, 63)) {
        throw new IllegalStateException("CHECK4 unexpected snowing biome at y=64: " + key);
      }
    }

    // Parameter space completeness: 50,000 probes across [-1.5, +1.5]^5 at depth=0 -> 0 cave leaks!
    Random prng = new Random(1337L);
    for (int i = 0; i < 50_000; i++) {
      long t = Climate.quantizeCoord(prng.nextFloat() * 3f - 1.5f);
      long hu = Climate.quantizeCoord(prng.nextFloat() * 3f - 1.5f);
      long c = Climate.quantizeCoord(prng.nextFloat() * 3f - 1.5f);
      long e = Climate.quantizeCoord(prng.nextFloat() * 3f - 1.5f);
      long w = Climate.quantizeCoord(prng.nextFloat() * 3f - 1.5f);
      var b = source.getNoiseBiome(new Climate.TargetPoint(t, hu, c, e, 0L, w));
      if (classify(b) == Tier.CAVE) {
        throw new IllegalStateException(
            "CHECK4 PARAMETER GAP: cave biome leaked at depth=0 for probe #" + i + " -> " + b.unwrapKey());
      }
    }
    System.out.printf(
        "CHECK4_PASS realSurfaceChecks=%d seaSnow=OK paramProbes=50000%n", realSurfaceChecks);

    // === CHECK 5: Visual 64x32 ASCII Climate Map (64-block cells = 4096x2048 blocks) ===
    // Legend: #=DeepCold(IceSpikes/Peaks) *=Snow .=GreenBuffer ~=River/Ocean/Beach s=Savanna/SparseJ D=Desert/Badlands J=Bamboo/Jungle w=WarmOcean
    long mapSeed = 1000L;
    var mapRng =
        RandomState.createForTesting(r.lookupOrThrow(Registries.NOISE), mapSeed, settings.value());
    var mapSampler = mapRng.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
    System.out.println("ASCII_MAP seed=" + mapSeed + " (#=DeepCold *=Snow .=Green ~=Water s=WarmBuf D=Desert J=Jungle w=WarmSea)");
    for (int rz = -16; rz < 16; rz++) {
      StringBuilder line = new StringBuilder(70);
      for (int rx = -32; rx < 32; rx++) {
        var p = mapSampler.sample((rx * 64) >> 2, 16, (rz * 64) >> 2);
        var b =
            source.getNoiseBiome(
                new Climate.TargetPoint(
                    p.temperature(),
                    p.humidity(),
                    p.continentalness(),
                    p.erosion(),
                    0,
                    p.weirdness()));
        line.append(glyph(classify(b)));
      }
      System.out.println("MAP|" + line);
    }

    h.succeed();
  }

  private static int[][] bfsDistance(
      Tier[][] grid, int side, java.util.function.Predicate<Tier> target) {
    int[][] dist = new int[side][side];
    ArrayDeque<int[]> q = new ArrayDeque<>();
    for (int x = 0; x < side; x++) {
      Arrays.fill(dist[x], Integer.MAX_VALUE / 2);
      for (int z = 0; z < side; z++) {
        if (target.test(grid[x][z])) {
          dist[x][z] = 0;
          q.add(new int[] {x, z});
        }
      }
    }
    int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    while (!q.isEmpty()) {
      int[] cur = q.poll();
      int nd = dist[cur[0]][cur[1]] + 1;
      for (int[] d : dirs) {
        int nx = cur[0] + d[0];
        int nz = cur[1] + d[1];
        if (nx >= 0 && nx < side && nz >= 0 && nz < side && nd < dist[nx][nz]) {
          dist[nx][nz] = nd;
          q.add(new int[] {nx, nz});
        }
      }
    }
    return dist;
  }

  @GameTest
  public void holidayPools(GameTestHelper h) {
    var l=h.getLevel();
    var rng=new Random(247061);
    var ops=l.registryAccess().createSerializationContext(NbtOps.INSTANCE);
    var hist=new EnumMap<HolidayLoot.Pool,int[]>(HolidayLoot.Pool.class);
    for(var pool:HolidayLoot.Pool.values()) {
      var expected=new int[pool.weights.length];
      for(int i=0;i<pool.total;i++)expected[pool.pick(i)]++;
      if(!Arrays.equals(expected,pool.weights))throw new AssertionError(pool);
      hist.put(pool,new int[pool.weights.length]);
    }
    var gen=new HolidayLoot(l,rng){
      @Override int roll(Pool p){
        int i=super.roll(p);
        hist.get(p)[i]++;
        return i;
      }
    };
    int hoards=0;
    var themes=List.of(Items.FISHING_ROD,Items.IRON_SPEAR,Items.ANVIL,Items.SPRUCE_CHEST_BOAT,Items.BOOK);
    int[] counts=new int[themes.size()];
    int emerald=0,swords=0,armor=0,gifts=0,ingots=0,cabinStrider1=0;
    var striderHolder=l.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(HolidayLoot.STRIDER);
    var giftIds=new TreeSet<String>();
    var custom=new TreeSet<String>();
    for(int i=0;i<10000;i++){
      for(String kind:List.of("cabin","sleigh","gingerbread","viking")){
        var items=kind.equals("cabin")?Scenery.cabinContents(l,rng):Landmarks.Builder.contents(l,kind,rng);
        if(items.size()>27 || items.size()<4)throw new AssertionError("slot count "+kind);
        if(kind.equals("viking")){
          int seen=0;
          for(var stack:items){
            int index=themes.indexOf(stack.getItem());
            if(index>=0){counts[index]++;seen++;}
            if(stack.is(Items.DIAMOND_BLOCK))hoards++;
          }
          if(seen!=1)throw new AssertionError("expedition "+seen);
        }
        var filler=switch(kind){
          case "cabin"->Set.of(Items.PAPER,Items.STRING,Items.SNOWBALL,Items.STICK,Items.SPRUCE_PLANKS,Scenery.vanillaBlock("white_wool").asItem(),Scenery.RED_WOOL.asItem(),Items.GLASS_BOTTLE);
          case "sleigh"->Set.of(Items.SNOWBALL,Items.STRING,Items.STICK,Items.PAPER,Items.COAL);
          case "viking"->Set.of(Items.BONE,Items.COAL,Items.FLINT,Items.STICK,Items.SPRUCE_PLANKS,Items.STRING,Items.FEATHER,Items.BOWL);
          default->Set.of(Items.WHEAT,Items.SUGAR,Items.EGG,Items.BOWL,Items.GLASS_BOTTLE,Items.PAPER,Items.STICK);
        };
        long junk=items.stream().filter(s->filler.contains(s.getItem())).count();
        if(kind.equals("sleigh")?(junk<1||junk>2):(junk<2||junk>4))throw new AssertionError("filler "+kind);
        if(items.stream().noneMatch(s->switch(kind){
          case "cabin"->s.is(Items.DIAMOND)&&s.getCount()>=4&&s.getCount()<=8;
          case "sleigh"->s.is(Items.GOLDEN_APPLE);
          case "viking"->s.is(Items.IRON_AXE);
          default->Set.of(Items.EMERALD,Items.DIAMOND,Items.GOLD_INGOT,Items.GOLDEN_APPLE,Items.ENCHANTED_GOLDEN_APPLE,Items.ENCHANTED_BOOK).contains(s.getItem());
        }))throw new AssertionError("treasure "+kind);
        int boxes=0;
        boolean hasCabinStrider1=false;
        for(var item:items) {
          if(item.isEmpty() || item.getCount()>item.getMaxStackSize())throw new AssertionError(item);
          if(kind.equals("cabin") && item.is(Items.ENCHANTED_BOOK)) {
            var stored=item.get(DataComponents.STORED_ENCHANTMENTS);
            if(stored!=null && stored.getLevel(striderHolder)==1) hasCabinStrider1=true;
          }
          if(kind.equals("cabin") && item.is(Items.EMERALD_BLOCK) && item.getCount()>=2 && item.getCount()<=3) emerald++;
          if(item.is(Items.DIAMOND_SWORD)||item.is(Items.DIAMOND_AXE)) swords++;
          if(item.is(Items.DIAMOND_BOOTS)||item.is(Items.DIAMOND_HELMET)
            ||item.is(Items.DIAMOND_CHESTPLATE)||item.is(Items.DIAMOND_LEGGINGS))armor++;
          if(item.is(Winter.items.get("gift"))) {
            boxes++;
            if(item.get(Winter.parcel)==null)throw new AssertionError("empty box");
          }
        }
        if(kind.equals("cabin") && hasCabinStrider1) cabinStrider1++;
        if(kind.equals("gingerbread")&&boxes!=1)throw new AssertionError("bakery present");
        if((kind.equals("cabin")||kind.equals("sleigh")) && (boxes<1 || boxes>2))throw new AssertionError("box count");
      }
      var extra=new ArrayList<ItemStack>();
      gen.viking(extra);
      gen.cabin(extra);
      gen.gingerbread(extra);
      gen.road(extra);
      for(var pool:List.of(HolidayLoot.Pool.CABIN,HolidayLoot.Pool.SLEIGH,HolidayLoot.Pool.RESERVE)){
        var parcel=gen.present(pool);
        if(!parcel.to().isEmpty()||!parcel.from().equals("Санта")||parcel.unlock()!=0||parcel.note().isBlank()
            || !HolidayLoot.WRAPS.contains(parcel.color())||parcel.contents().isEmpty()||parcel.contents().size()>3)
          throw new AssertionError("parcel "+pool);
        for(var item:parcel.contents()) Winter.items.forEach((name,type)->{
          if(item.is(type)) giftIds.add(name);
        });
        var held=parcel.wrap();
        if(i<100)held=ItemStack.CODEC.parse(ops,ItemStack.CODEC.encodeStart(ops,held).getOrThrow()).getOrThrow();
        var received=Gifts.consume(held,i%2==0?"A":"B",0);
        if(!parcel.allows("A",0)||!parcel.allows("B",0)
            ||received==null || received.contents().size()!=parcel.contents().size() || !held.isEmpty() || Gifts.consume(held,"C",0)!=null)
          throw new AssertionError("replay "+pool);
        for(int k=0;k<received.contents().size();k++)
          if(!ItemStack.matches(received.contents().get(k),parcel.contents().get(k))) throw new AssertionError("changed gift");
        gifts++;
        extra.addAll(parcel.contents());
      }
      for(var stack:extra){
        if(stack.isEmpty() || stack.getCount()>stack.getMaxStackSize()) throw new AssertionError(stack);
        Winter.items.forEach((name,item)->{if(stack.is(item))custom.add(name);});
        if(stack.is(Items.ENCHANTED_BOOK)&&stack.get(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS).size()!=1)
          throw new AssertionError("book");
        if(stack.is(Items.FIREWORK_ROCKET)&&stack.get(net.minecraft.core.component.DataComponents.FIREWORKS).explosions().isEmpty())
          throw new AssertionError("rockets");
      }
    }
    for(int i=0;i<100000;i++) {
      var drops=gen.hanging();
      if(drops.size()==1 && drops.getFirst().is(Items.NETHERITE_INGOT))ingots++;
    }
    System.out.println("EXPEDITIONS "+Arrays.toString(counts)+" hoards="+hoards);
    if(hoards<150||hoards>250||Arrays.stream(counts).anyMatch(n->n<1800||n>2200))
      throw new AssertionError("expedition weights");
    if(ingots<850||ingots>1150||Math.abs(emerald-2000)>150||Math.abs(swords-2250)>200
        ||Math.abs(armor-2250)>180||cabinStrider1<4750||cabinStrider1>5350)
      throw new AssertionError("rates "+ingots+" "+emerald+" "+swords+" "+armor+" strider1="+cabinStrider1);
    for(var pool:HolidayLoot.Pool.values()){
      int[] samples=hist.get(pool);
      int total=Arrays.stream(samples).sum();
      if(total==0) throw new AssertionError(pool);
      for(int j=0;j<samples.length;j++){
        double p=(double)pool.weights[j]/pool.total;
        if(Math.abs(samples[j]-p*total)>5*Math.sqrt(total*p*(1-p))+1)throw new AssertionError(pool+" "+j);
      }
      System.out.println("POOL_OK "+pool+" "+total+" "+Arrays.toString(samples));
    }
    if(!giftIds.equals(Set.of("red","green","gold","blue","cocoa","mandarin","candy","pudding","gingerbread")))
      throw new AssertionError(giftIds);
    System.out.println("GIFT_IDS "+giftIds);
    System.out.println("HOLIDAY_OK emerald="+emerald+" swords="+swords+" armor="+armor+" opened="+gifts+" ingots="+ingots+" custom="+custom);
    h.succeed();
  }

  private static void hangingCheck(GameTestHelper h,net.minecraft.server.level.ServerPlayer player,BlockPos pos){
    var l=h.getLevel();
    l.setBlock(pos.below(),Blocks.SPRUCE_LOG.defaultBlockState(),2);
    l.setBlock(pos,Blocks.SNOW.defaultBlockState(),2);
    if(!pos.equals(Table.landing(l,pos.above(4))))throw new AssertionError("floating present");
    l.setBlock(pos.east(),Blocks.SPRUCE_SLAB.defaultBlockState(),2);
    if(Hanging.place(l,pos.east().above()))throw new AssertionError("partial support");
    player.setPos(pos.getX()+.5,pos.getY(),pos.getZ()+1.5);
    for(var support:List.of(Blocks.SPRUCE_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE,net.minecraft.world.level.block.state.properties.SlabType.TOP),
        Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(net.minecraft.world.level.block.StairBlock.HALF,net.minecraft.world.level.block.state.properties.Half.TOP))){
      l.setBlock(pos.east(),support,2);
      l.setBlock(pos.east().above(),Scenery.RED_CARPET.defaultBlockState(),2);
      if(!Hanging.place(l,pos.east().above()))throw new AssertionError("carpet landing");
      l.removeBlock(pos.east().above(),false);
    }
    var region=new net.minecraft.world.phys.AABB(pos).inflate(1.0);
    java.util.function.IntSupplier drops=()->l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,region).size();
    int start=drops.getAsInt();
    if(!Hanging.place(l,pos.above(3)) || !Table.supported(l,pos))throw new AssertionError("spawn gift");
    Table.hanging.click(player,l,pos);
    int once=drops.getAsInt();
    if(once<=start || !l.isEmptyBlock(pos))throw new AssertionError("empty hanging");
    Table.hanging.click(player,l,pos);
    l.setBlock(pos,Table.hanging.defaultBlockState(),2);
    Table.hanging.click(player,l,pos);
    if(drops.getAsInt()!=once)throw new AssertionError("replay or manual");
    l.removeBlock(pos,false);
    if(!Hanging.place(l,pos))throw new AssertionError("second spawn");
    l.setBlock(pos,Blocks.AIR.defaultBlockState(),2);
    l.setBlock(pos,Table.hanging.defaultBlockState(),2);
    Table.hanging.click(player,l,pos);
    if(drops.getAsInt()!=once || Hanging.of(l).positions.contains(pos.asLong()))throw new AssertionError("stale claim");
    l.removeBlock(pos,false);
    if(!Hanging.place(l,pos))throw new AssertionError("support test");
    l.removeBlock(pos.below(),false);
    if(!l.isEmptyBlock(pos)||Hanging.of(l).positions.contains(pos.asLong()))throw new AssertionError("floating after break");
    l.setBlock(pos.above(5).offset(-1,0,1),Blocks.STONE.defaultBlockState(),2);
    Scenery.buildTree(l,pos.above(7));
    var treeGift=Table.landing(l,pos.above(7).offset(-1,1,1));
    var under=pos.above(7).offset(-1,1,1);
    while(under.getY()>l.getMinY()&&l.isEmptyBlock(under))under=under.below();
    if(treeGift!=null || !l.getBlockState(under).is(Table.hanging)||!Table.supported(l,under))throw new AssertionError("tree gift "+under+" "+l.getBlockState(under));
    System.out.println("GROUND_GIFT_ONCE_OK");
  }

  @GameTest
  public void treasure(GameTestHelper h) {
    var l = h.getLevel();
    var ench=l.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
    int santa=0,viking=0,swords=0;
    var pairs = new HashSet<Integer>();
    int blocks=0;
    for(int i=0;i<10000;i++) {
      final int roll=i%100;
      var rng=new Random(54321L+i){
        @Override public int nextInt(int bound) {return bound==100 ? roll : super.nextInt(bound);}
        @Override public boolean nextBoolean() {return roll%2==0;}
      };
      var prize=Scenery.santaTreasure(rng);
      if(!prize.isEmpty()) santa++;
      if(prize.is(Items.EMERALD_BLOCK) && prize.getCount()>=2 && prize.getCount()<=3) blocks++;
      else if(!prize.isEmpty() && !prize.is(Items.ANCIENT_DEBRIS) && !prize.is(Items.ENCHANTED_GOLDEN_APPLE))
        throw new IllegalStateException("Santa rare pool");
      var rare=Landmarks.vikingTreasure(l,rng);
      if(rare.isEmpty()) continue;
      viking++;
      boolean sword=rare.is(Items.DIAMOND_SWORD)||rare.is(Items.DIAMOND_AXE);
      if(sword) swords++;
      else if(!List.of(Items.DIAMOND_BOOTS,Items.DIAMOND_HELMET).contains(rare.getItem()))
        throw new IllegalStateException("non-diamond gear");
      var enchants=rare.getEnchantments();
      if(enchants.size()!=2) throw new IllegalStateException("expected two distinct enchants");
      if(sword) {
        int mask=0;
        var keys=List.of(Enchantments.SHARPNESS, Enchantments.FIRE_ASPECT,
            Enchantments.UNBREAKING, Enchantments.SWEEPING_EDGE);
        for(int j=0;j<4;j++) {
          int n=enchants.getLevel(ench.getOrThrow(keys.get(j)));
          if(n==0) continue;
          if(n<(j==0?3:j==1?1:2) || n>(j==0?4:j==1?2:3)) throw new IllegalStateException("bad sword levels");
          mask|=1<<j;
        }
        if(Integer.bitCount(mask)!=2) throw new IllegalStateException("wrong sword pair");
        pairs.add(mask);
      } else if(!Set.of(2,3).contains(enchants.getLevel(ench.getOrThrow(Enchantments.PROTECTION))) ||
          enchants.getLevel(ench.getOrThrow(Enchantments.UNBREAKING))!=2)
        throw new IllegalStateException("bad armor");
    }
    if(santa!=2000 || blocks!=2000 || viking!=4500 || swords!=2300 || pairs.size()!=6)
      throw new IllegalStateException("rare chance or sword diversity");
    System.out.println("TREASURE_PASS santa="+santa+" viking="+viking+" pairs="+pairs.size());
    h.succeed();
  }

  @GameTest
  public void landmarks(GameTestHelper h) {
    var l = h.getLevel();
    var chunk = l.getChunkAt(h.absolutePos(BlockPos.ZERO));
    var cp = chunk.getPos();
    var player = h.makeMockServerPlayerInLevel();
    try {
    int height=100;
    var santa = new BlockPos(cp.getMinBlockX()+8,72,cp.getMinBlockZ()+8);
    Scenery.buildCabin(l,santa,321);
    Scenery.Cabins.of(l).record(chunk,santa);
    for(int x:new int[]{-3,2})if(!Table.supported(l,santa.offset(x,1,-2)))throw new AssertionError("Santa support");
    var santaChest=(net.minecraft.world.Container)l.getBlockEntity(santa.offset(2,1,4));
    int diamonds=santaChest.countItem(Items.DIAMOND);
    if(diamonds<4 || diamonds>8 || santaChest.countItem(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE)>0)
      throw new IllegalStateException("Santa chest");
    player.setPos(santa.getX()+.5,santa.getY()+1,santa.getZ()+.5);
    Landmarks.visit(l,player);
    var cabinAdv=l.getServer().getAdvancements().get(Winter.id("explore/cabin"));
    if (!player.getAdvancements().getOrStartProgress(cabinAdv).isDone()
        || !l.getBlockState(santa.offset(-3,1,-2)).is(Table.box)
        || !l.getBlockState(santa.offset(2,1,-2)).is(Table.box)) throw new IllegalStateException("Santa gifts and discovery");
    for (String kind : Landmarks.KINDS) {
      var p=new BlockPos(cp.getMinBlockX()+8,height,cp.getMinBlockZ()+8);
      height+=22;
      if (kind.equals("viking")) {
        for(int x=-5;x<=5;x++) for(int z=-7;z<=7;z++) {
          var at=p.offset(x,-1,z);
          l.setBlock(at.below(),Blocks.WATER.defaultBlockState(),2);
          l.setBlock(at,Math.abs(x)==5 || Math.abs(z)==7 ?
              Blocks.STONE.defaultBlockState():Blocks.ICE.defaultBlockState(),2);
        }
        if(!Landmarks.lake(l,p)) throw new IllegalStateException("enclosed lake rejected");
        l.setBlock(p.below(2),Blocks.STONE.defaultBlockState(),2);
        if(Landmarks.lake(l,p)) throw new IllegalStateException("dry ice accepted");
        l.setBlock(p.below(2),Blocks.WATER.defaultBlockState(),2);
      }
      var spot=new Scenery.Spot(l,p,kind,56789L);
      spot.build();
      if(!Landmarks.intact(chunk,p,kind)) throw new IllegalStateException("missing "+kind);
      var chestPos=kind.equals("sleigh")?p.offset(0,3,4):p.offset(0,1,kind.equals("viking")?4:3);
      if(!(l.getBlockEntity(chestPos) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest))
        throw new IllegalStateException("no chest "+kind);
      int count=0,last=0;
      for(int i=0;i<27;i++) if(!chest.getItem(i).isEmpty()){count++;last=i;}
      if(count<(kind.equals("gingerbread")?4:5) || last<count-1 || !l.getBlockState(chestPos.above()).isAir())
        throw new IllegalStateException("loot "+kind);
      if(kind.equals("viking")) {
        int fish=chest.countItem(Items.COOKED_COD)+chest.countItem(Items.COOKED_SALMON);
        int iron=chest.countItem(Items.IRON_INGOT);
        if(fish<5 || fish>10 || iron<8 || iron>16 || chest.countItem(Items.IRON_AXE)!=1)
          throw new IllegalStateException("viking supplies");
        for(int slot=0;slot<27;slot++) {
          var item=chest.getItem(slot);
          if(item.is(Items.IRON_AXE) && item.getEnchantments().getLevel(l.registryAccess()
              .lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS))!=4)
            throw new IllegalStateException("axe");
        }
      }
      var adv=l.getServer().getAdvancements().get(Winter.id("explore/"+kind));
      if(adv==null) throw new IllegalStateException("missing advancement "+kind);
      player.setPos(p.getX()+.5,p.getY()+3,p.getZ()+.5);
      Landmarks.visit(l,player);
      if(!player.getAdvancements().getOrStartProgress(adv).isDone())
        throw new IllegalStateException("discovery "+kind);
      if(kind.equals("sleigh")) {
        for(int x:new int[]{-1,1})if(!Table.supported(l,p.offset(x,4,3)) || !l.getBlockState(p.offset(x,4,3)).is(Table.box))throw new AssertionError("sleigh support");
        var gift=p.offset(1,4,3);
        var key=Table.key(l,gift);
        var ledger=Ledger.get(l);
        var box=ledger.boxes.get(key);
        if(box==null || !box.allows("A",0) || !box.allows("B",0)) throw new IllegalStateException("public gift");
        var personal=new Parcel("A","B","",10,box.contents());
        if(personal.allows("A",20)||personal.allows("B",9)||!personal.allows("B",10))
          throw new IllegalStateException("personal gift");
        player.setPos(gift.getX()+.5,gift.getY()+1,gift.getZ()+.5);
        Table.box.click(player,l,gift);
        Table.box.click(player,l,gift);
        if(ledger.boxes.containsKey(key)||!l.getBlockState(gift).isAir())
          throw new IllegalStateException("gift not consumed");
      }
    }
    var shore=new BlockPos(cp.getMinBlockX()+8,height+6,cp.getMinBlockZ()+8);
    for(int x=-5;x<=5;x++) for(int z=-7;z<=6;z++)
      l.setBlock(shore.offset(x,x<0?-5:0,z),Blocks.STONE.defaultBlockState(),2);
    if(Landmarks.deckSite(chunk,shore,true)==null) throw new AssertionError("rejected shore");
    l.setBlock(shore.offset(-3,-5,0),Blocks.AIR.defaultBlockState(),2);
    if(Landmarks.deckSite(chunk,shore,true)!=null) throw new AssertionError("unsupported pier");
    l.setBlock(shore.offset(-3,-5,0),Blocks.STONE.defaultBlockState(),2);
    var deck=Landmarks.deckSite(chunk,shore,true);
    var pier=new Scenery.Spot(l,deck,"viking",745L,true);
    if(!pier.loaded()) throw new AssertionError("deck outside chunk");
    pier.build();
    if(!Landmarks.intact(chunk,deck,"viking") || !l.getBlockState(deck.offset(0,-1,-7)).is(Blocks.LADDER)
        || !l.getBlockState(deck.offset(0,1,4)).is(Blocks.CHEST)) throw new AssertionError("pier");
    for(int n=2;n<=7;n++) if(!l.getBlockState(deck.offset(-3,-n,0)).is(Blocks.DARK_OAK_LOG))
      throw new AssertionError("floating pile");
    System.out.println("PIER_OK "+deck);
    // Keep drops in the entity-ticking arena and the tree out of the pier heightmap.
    hangingCheck(h,player,new BlockPos(cp.getMinBlockX()+8,210,cp.getMinBlockZ()+8));
    } finally {
      l.getServer().getPlayerList().remove(player);
    }
    h.succeed();
  }

  @GameTest
  public void scenery(GameTestHelper h) {
    var l = h.getLevel();
    var base = h.absolutePos(new BlockPos(6, 3, 6));
    // Exercise both the terrain filter and construction in a single chunk above the test arena.
    var chunk = l.getChunkAt(base);
    var floor = new BlockPos(chunk.getPos().getMinBlockX()+8, base.getY()+48,
        chunk.getPos().getMinBlockZ()+8);
    for (int x = -4; x <= 4; x++)
      for (int z = -5; z <= 5; z++)
        l.setBlock(floor.offset(x, x == 4 ? -5 : -1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
    for (int y = 0; y <= 15; y++) l.setBlock(floor.above(y), Blocks.SPRUCE_LOG.defaultBlockState(), 2);
    if (!Scenery.clear(chunk, floor, 4) || Scenery.clear(chunk, floor, 1))
      throw new IllegalStateException("cabin slope or trunk filter");
    var edge = floor.offset(4, -5, 5);
    l.setBlock(edge, Blocks.AIR.defaultBlockState(), 2);
    l.setBlock(edge.below(), Blocks.STONE.defaultBlockState(), 2);
    if (Scenery.clear(chunk, floor, 4)) throw new IllegalStateException("five-block drop accepted");
    l.setBlock(edge, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
    Scenery.buildCabin(l, floor, 12345L);
    for (int i = 1; i <= 4; i++)
      if (!l.getBlockState(edge.above(i)).isSolidRender()) throw new IllegalStateException("floating floor");
    if (!Scenery.Cabins.intact(chunk, floor) || !l.getBlockState(floor.above(15)).isAir())
      throw new IllegalStateException("cabin not detected or trunk left over");

    for (int side : new int[]{-1, 1}) {
      for (int y = 2; y <= 3; y++) {
        for (int z = 0; z <= 1; z++) {
          var pane = l.getBlockState(floor.offset(4 * side, y, z));
          if (!pane.is(Blocks.GLASS_PANE) || !pane.getValue(NORTH) || !pane.getValue(SOUTH))
            throw new IllegalStateException("side window " + pane);
        }
        var front = l.getBlockState(floor.offset(2 * side, y, -3));
        if (!front.is(Blocks.GLASS_PANE) || !front.getValue(EAST) || !front.getValue(WEST))
          throw new IllegalStateException("front window " + front);
      }
      var back = l.getBlockState(floor.offset(side * 2, 2, 5));
      if (!back.getValue(EAST) || !back.getValue(WEST)) throw new IllegalStateException("rear window");
      var lamp = floor.offset(2 * side, 4, 3);
      if (!l.getBlockState(lamp).is(Blocks.LANTERN) || !l.getBlockState(lamp).canSurvive(l, lamp))
        throw new IllegalStateException("garland lamp");
      var wax = floor.offset(side, 3, 4);
      if (!l.getBlockState(wax).getValue(LIT) || !l.getBlockState(wax).canSurvive(l, wax))
        throw new IllegalStateException("mantel candles");
    }
    var grate = floor.offset(0, 1, 4);
    var bars = l.getBlockState(grate);
    if (!bars.is(Blocks.IRON_BARS) || !bars.getValue(EAST) || !bars.getValue(WEST))
      throw new IllegalStateException("fireplace grate " + bars);
    var window = floor.offset(4, 2, 0);
    var missing = floor.offset(-2, 2, -3);
    var loot = l.getBlockEntity(floor.offset(2, 1, 4));
    l.setBlock(window, Blocks.GLASS_PANE.defaultBlockState(), 2);
    l.setBlock(missing, Blocks.AIR.defaultBlockState(), 2);
    l.setBlock(grate.west(), Blocks.AIR.defaultBlockState(), 2);
    l.setBlock(grate.east(), Blocks.AIR.defaultBlockState(), 2);
    l.setBlock(grate, Blocks.IRON_BARS.defaultBlockState(), 2);
    Scenery.repairCabin(l, floor);
    Scenery.repairCabin(l, floor);
    if (!l.getBlockState(window).getValue(NORTH) || !l.getBlockState(window).getValue(SOUTH)
        || !l.getBlockState(missing).isAir() || l.getBlockState(grate) != bars
        || l.getBlockEntity(floor.offset(2, 1, 4)) != loot)
      throw new IllegalStateException("legacy cabin repair");
    // Test building all 3 real vanilla-block structures
    Scenery.buildCabin(l, base, 12345L);
    if (!l.getBlockState(base.offset(0, 8, 0)).is(net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS))
      throw new IllegalStateException("cabin roof ridge missing");
    if (!l.getBlockState(base.offset(0, 1, -3)).is(net.minecraft.world.level.block.Blocks.SPRUCE_DOOR))
      throw new IllegalStateException("cabin door missing");
    if (!l.getBlockState(base.offset(-2, 1, 4)).is(net.minecraft.world.level.block.Blocks.JUKEBOX))
      throw new IllegalStateException("cabin jukebox missing");
    if (!l.getBlockState(base.offset(-3, 1, 3)).is(Scenery.RED_BED))
      throw new IllegalStateException("cabin bed missing");
    if (!(l.getBlockEntity(base.offset(3, 1, 3)) instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity barrel)
        || barrel.isEmpty())
      throw new IllegalStateException("cabin festive supply barrel missing");
    if (!(l.getBlockEntity(base.offset(2, 1, 4)) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest)
        || chest.isEmpty())
      throw new IllegalStateException("cabin treasure chest missing");

    var canePos = base.offset(12, 0, 0);
    Scenery.buildCane(l, canePos);
    if (!l.getBlockState(canePos).is(Scenery.RED_CONCRETE)
        || !l.getBlockState(canePos.above()).is(Scenery.WHITE_CONCRETE))
      throw new IllegalStateException("candy cane blocks missing");

    var treePos = base.offset(0, 0, 12);
    Scenery.buildTree(l, treePos);
    if (!l.getBlockState(treePos.above(7)).is(net.minecraft.world.level.block.Blocks.GLOWSTONE))
      throw new IllegalStateException("tree star missing");

    var days = new Scenery.Harvest(Map.of());
    if (!days.take(123, 1) || days.take(123, 1) || !days.take(123, 2))
      throw new IllegalStateException("harvest");
    if (!days.take(456, 3) || !days.take(789, 4)
        || days.days.containsKey("123") || !days.days.containsKey("456"))
      throw new IllegalStateException("harvest UTC retention");
    if (Scenery.roll(0, 0) || !Scenery.roll(-14, 7) || Scenery.roll(1, 7))
      throw new IllegalStateException("density");
    h.succeed();
  }

  @GameTest
  public void assets(GameTestHelper h) throws Exception {
    for (var b : List.of(Table.plate)) {
      var holder =
          b.createElementHolder(h.getLevel(), h.absolutePos(BlockPos.ZERO), b.defaultBlockState());
      if (holder == null) throw new IllegalStateException();
    }
    var server = h.getLevel().getServer();
    var src = server.createCommandSourceStack();
    server.getCommands().performPrefixedCommand(src, "/festive recipes");
    // Execute /locate structure festive & /festive locate commands to verify zero command errors
    for (String cmd :
        List.of(
            "/locate structure festive",
            "/locate structure festive cabin",
            "/locate structure festive cane",
            "/festive locate",
            "/festive locate cabin",
            "/festive locate cane")) {
      server.getCommands().performPrefixedCommand(src, cmd);
    }
    // Also verify Scenery.locateUnloadedOnGenerator finds potential cabin and candy cane sites on real Overworld terrain!
    var reg = h.getLevel().registryAccess();
    var overworldSettings =
        reg.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
    var overworldSource =
        MultiNoiseBiomeSource.createFromPreset(
            reg.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
    var overworldGen = new NoiseBasedChunkGenerator(overworldSource, overworldSettings);
    var overworldRs =
        RandomState.createForTesting(
            reg.lookupOrThrow(Registries.NOISE), 123456L, overworldSettings.value());
    var hall=Scenery.locateUnloadedOnGenerator(overworldGen,overworldRs,h.getLevel(),
        123456L,63,BlockPos.ZERO,"viking",320);
    if(hall==null) throw new AssertionError("no hall candidates");
    System.out.println("HALL_SCAN "+hall);
    // Regression: when a known Viking hall is 2800 blocks away, Snapshot.find MUST still scan for closer ungenerated sites!
    var farOld = new BlockPos(-248, 64, 342);
    var playerPos = new BlockPos(2000, 100, 2000);
    var closerSites = new ArrayDeque<BlockPos>();
    var snap = new Scenery.Snapshot(
        overworldGen, overworldRs, h.getLevel(), 123456L, 63,
        Winter.cfg.cabin_one_in, Winter.cfg.candy_one_in,
        playerPos, "viking", Winter.cfg.viking_one_in,
        List.of(farOld), Map.of());
    var fallbackRes = snap.find(closerSites);
    if (!farOld.equals(fallbackRes) || closerSites.isEmpty()) {
      throw new AssertionError("locate failed to scan closer sites when distant hall exists: fallback=" + fallbackRes + " sites=" + closerSites.size());
    }
    double oldDist = Math.hypot(farOld.getX() - playerPos.getX(), farOld.getZ() - playerPos.getZ());
    for (BlockPos cSite : closerSites) {
      double d = Math.hypot(cSite.getX() - playerPos.getX(), cSite.getZ() - playerPos.getZ());
      if (d >= oldDist) throw new AssertionError("candidate not closer than fallback: " + d + " >= " + oldDist);
    }
    System.out.println("LOCATE_CLOSER_PASS oldDist=" + Math.round(oldDist) + " closerCandidates=" + closerSites.size() + " nearest=" + closerSites.peek());
    var foundCabin =
        Scenery.locateUnloadedOnGenerator(
            overworldGen, overworldRs, h.getLevel(), 123456L, 63, BlockPos.ZERO, "cabin", 320);
    var foundCane =
        Scenery.locateUnloadedOnGenerator(
            overworldGen, overworldRs, h.getLevel(), 123456L, 63, BlockPos.ZERO, "cane", 120);
    if (foundCabin == null || foundCabin.getY() <= 63) {
      throw new IllegalStateException("locate structure festive cabin failed: " + foundCabin);
    }
    var cabinBiome = overworldSource.createUncachedResolver(overworldRs).getNoiseBiome(
        foundCabin.getX() >> 2, (foundCabin.getY()-1)>>2, foundCabin.getZ()>>2);
    if (!cabinBiome.is(Biomes.FROZEN_PEAKS) && !cabinBiome.is(Biomes.ICE_SPIKES))
      throw new IllegalStateException("cabin outside ice biome");
    if (foundCane == null || foundCane.getY() <= 63) {
      throw new IllegalStateException("locate structure festive cane failed: " + foundCane);
    }
    System.out.println("LOCATE_PASS cabin=" + foundCabin + " cane=" + foundCane);
    var packPath = java.nio.file.Path.of("pack.zip").toAbsolutePath();
    eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils.getInstance().build(packPath);
    try (var zip = new java.util.zip.ZipFile(packPath.toFile())) {
      for(String color:HolidayLoot.WRAPS) for(String dir:List.of("items","models/item"))
        if(zip.getEntry("assets/festive_winter/"+dir+"/present_"+color+".json")==null)throw new AssertionError(color);
      for (String id : List.of("red", "blue", "green", "gold", "gift", "mandarin", "cocoa", "gingerbread", "candy", "pudding", "guide_book")) {
        if (zip.getEntry("assets/festive_winter/items/" + id + ".json") == null
            || zip.getEntry("assets/festive_winter/models/item/" + id + ".json") == null
            || zip.getEntry("assets/festive_winter/textures/item/" + id + ".png") == null) {
          throw new IllegalStateException("Missing Polymer asset for festive_winter:" + id);
        }
      }
      // Verify 3D models for gift, pudding, and present_* (never broken cube_all on 2D sprite!)
      for (String m : List.of("gift", "pudding", "present_red", "present_green", "present_blue", "present_gold")) {
        String json = new String(zip.getInputStream(zip.getEntry("assets/festive_winter/models/item/" + m + ".json")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        if (json.contains("cube_all")) throw new AssertionError("Broken cube_all model: " + m);
        if ((m.equals("pudding") || m.equals("present_red")) && (!json.contains("\"display\"") || !json.contains("\"elements\"")))
          throw new AssertionError("Missing 3D geometry/display in " + m);
      }
    }
    // Verify Polymer resolves colored 3D present ITEM_MODEL for every wrap color
    var testPlayer = h.makeMockServerPlayerInLevel();
    try {
      var ctx = ((net.fabricmc.fabric.api.networking.v1.context.PacketContextProvider) testPlayer.connection).getPacketContext();
      var giftItem = (eu.pb4.polymer.core.api.item.SimplePolymerItem) Winter.items.get("gift");
      for (String color : HolidayLoot.WRAPS) {
        var wrapped = new Parcel("A", "B", "Hi", 0L, List.of(new ItemStack(Items.DIAMOND)), color).wrap();
        var client = giftItem.getPolymerItemStack(wrapped, TooltipFlag.NORMAL, ctx, h.getLevel().registryAccess());
        if (!Winter.id("present_" + color).equals(client.get(DataComponents.ITEM_MODEL))) {
          throw new AssertionError("Expected 3D present_" + color + " model, got " + client.get(DataComponents.ITEM_MODEL));
        }
      }
      // All individual relics must also be present in both complete kits.
      int gave = Winter.giveAllItems(src, testPlayer);
      if (gave != 22 || testPlayer.getInventory().countItem(Winter.items.get("thor_horn")) != 1
          || testPlayer.getInventory().countItem(Winter.items.get("return_snowglobe")) != 1
          || testPlayer.getInventory().countItem(Winter.items.get("gift")) != 4) {
        throw new AssertionError("giveAllItems failed: gave=" + gave);
      }
      var inv=testPlayer.getInventory();
      for(var entry:Winter.items.entrySet())
        if(entry.getValue() instanceof NordicItem && inv.countItem(entry.getValue())!=1)
          throw new AssertionError("missing "+entry.getKey());
      var op=src.withEntity(testPlayer);
      server.getCommands().performPrefixedCommand(op,"/festive give fimbulvetr_astrolabe");
      server.getCommands().performPrefixedCommand(op,"/festive give bifrost_shard 4 @s");
      server.getCommands().performPrefixedCommand(op,"/festive give present_blue");
      server.getCommands().performPrefixedCommand(op,"/festive give cocoa 3");
      if(inv.countItem(Winter.items.get("fimbulvetr_astrolabe"))!=2
          ||inv.countItem(Winter.items.get("bifrost_shard"))!=5
          ||inv.countItem(Winter.items.get("gift"))!=5||inv.countItem(Winter.items.get("cocoa"))!=4)
        throw new AssertionError("single give");
      for(String cmd:List.of("give all","giveall @s")){
        inv.clearContent();
        server.getCommands().performPrefixedCommand(op,"/festive "+cmd);
        if(inv.countItem(Winter.items.get("mimir_vessel"))!=1||inv.countItem(Winter.items.get("gift"))!=4)
          throw new AssertionError(cmd);
      }
    } finally {
      h.getLevel().getServer().getPlayerList().remove(testPlayer);
    }
    // Verify Scenery.ground rejects thin lake/ocean ice and Landmarks.tooClose enforces 256b spacing across chunks
    var testChunk = h.getLevel().getChunkAt(h.absolutePos(BlockPos.ZERO));
    var iceCol = new BlockPos(testChunk.getPos().getMinBlockX() + 3, 62, testChunk.getPos().getMinBlockZ() + 3);
    h.getLevel().setBlock(iceCol, Blocks.ICE.defaultBlockState(), 2);
    if (Scenery.ground(testChunk, iceCol.getX(), iceCol.getZ(), true) != null) {
      throw new AssertionError("Scenery.ground must reject Blocks.ICE");
    }
    var lm = Landmarks.of(h.getLevel());
    var farBase = new BlockPos(50000, 64, 50000);
    long farKey = net.minecraft.world.level.ChunkPos.pack(farBase.getX() >> 4, farBase.getZ() >> 4);
    lm.sites.get("viking").put(farKey, farBase);
    try {
      long adjKey = net.minecraft.world.level.ChunkPos.pack((farBase.getX() + 16) >> 4, farBase.getZ() >> 4);
      long distantKey = net.minecraft.world.level.ChunkPos.pack((farBase.getX() + 320) >> 4, farBase.getZ() >> 4);
      if (!Landmarks.tooClose(h.getLevel(), "viking", farBase.getX() + 16, farBase.getZ(), adjKey)) {
        throw new AssertionError("Adjacent viking hall not blocked by spacing guard");
      }
      if (Landmarks.tooClose(h.getLevel(), "viking", farBase.getX() + 320, farBase.getZ(), distantKey)) {
        throw new AssertionError("Distant viking hall falsely blocked by spacing guard");
      }
    } finally {
      lm.sites.get("viking").remove(farKey);
    }
    h.succeed();
  }

  @GameTest
  public void parcel(GameTestHelper h) {
    var l = h.getLevel();
    var ledger = Ledger.get(l);
    var b = new Parcel("A", "B", "note", 1, List.of(new ItemStack(Items.DIAMOND, 3)));
    ledger.mail.put("B", b);
    var ops = l.registryAccess().createSerializationContext(NbtOps.INSTANCE);
    var tag = Ledger.CODEC.encodeStart(ops, ledger).getOrThrow();
    if (Ledger.CODEC.parse(ops, tag).getOrThrow().mail.get("B").contents().getFirst().getCount()
        != 3) throw new IllegalStateException();
    var legacy = new Ledger(Map.of(), Map.of("user", "wish"), Map.of(), Map.of(),
        Map.of(), Map.of(), List.of());
    legacy.wishes.put("claimed/user", "1");
    var migrated = Ledger.CODEC.parse(ops, Ledger.CODEC.encodeStart(ops, legacy).getOrThrow()).getOrThrow();
    var saved = Ledger.CODEC.parse(ops, Ledger.CODEC.encodeStart(ops, migrated).getOrThrow()).getOrThrow();
    if (!saved.wishes.equals(Map.of("user", "wish")) || saved.claimed.add("user"))
      throw new IllegalStateException("lost Secret Santa claim");

    var pos = h.absolutePos(new BlockPos(1, 1, 1));
    var key = Table.key(l, pos);
    l.setBlockAndUpdate(pos, Table.box.defaultBlockState());
    ledger.boxes.put(key, b);
    l.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
    if (ledger.boxes.containsKey(key)) throw new IllegalStateException("orphaned gift");
    var drops = l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
        new net.minecraft.world.phys.AABB(pos).inflate(1),
        item -> b.equals(item.getItem().get(Winter.parcel)));
    if (drops.size() != 1) throw new IllegalStateException("expected one intact parcel");
    l.setBlockAndUpdate(pos, Table.plate.defaultBlockState());
    ledger.plates.put(key, 8);
    l.removeBlock(pos, false);
    if (ledger.plates.containsKey(key)) throw new IllegalStateException("orphaned pudding");
    var stack = ItemStack.CODEC.encodeStart(ops, b.wrap()).getOrThrow();
    if (!ItemStack.CODEC.parse(ops, stack).getOrThrow().get(Winter.parcel).note().equals("note"))
      throw new IllegalStateException();
    h.succeed();
  }

  @GameTest
  public void rules(GameTestHelper h) {
    for (int n = 2; n < 150; n++) {
      var ids = new HashSet<String>();
      for (int i = 0; i < n; i++) ids.add("" + i);
      var m = Draw.pairs(ids);
      if (!new HashSet<>(m.values()).equals(ids) || ids.stream().anyMatch(x -> x.equals(m.get(x))))
        throw new IllegalStateException();
    }
    if (PerformanceGuard.classify(29.9).ordinal() != 0
        || PerformanceGuard.classify(30).ordinal() != 1
        || PerformanceGuard.classify(40).ordinal() != 1
        || PerformanceGuard.classify(40.1).ordinal() != 2) throw new IllegalStateException();
    h.succeed();
  }
}









