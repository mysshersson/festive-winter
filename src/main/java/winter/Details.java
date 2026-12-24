package winter;

import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static winter.Scenery.vanillaBlock;

import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

// All offsets are relative to the existing landmark floor. Writes stay in the start chunk.
final class Details extends Landmarks.Builder {
  static final int[] SIDES={-1,1};
  static final BlockState FIR=SPRUCE_LEAVES.defaultBlockState().setValue(PERSISTENT,true);
  Details(ServerLevel l,BlockPos origin){super(l,origin);}

  static boolean ready(LevelChunk c,BlockPos p,int width,int start,int end,int tolerance){
    for(int x=-width;x<=width;x++) for(int z=start;z<=end;z++){
      // The core was already checked by fits/clear. Only check the outer path and edges.
      if(z>=-5 && z<=5 && (width==5 || (Math.abs(x)<=3 && (tolerance==3 || z>=-3)))) continue;
      var ground=Scenery.ground(c,p.getX()+x,p.getZ()+z,true);
      if(ground==null || Math.abs(ground.getY()-p.getY())>tolerance) return false;
    }
    return true;
  }

  static Block stone(int x,int z){
    return switch(Math.floorMod(7*x+3*z,5)){
      case 0->ANDESITE;
      case 1,2->COBBLESTONE;
      default->DEEPSLATE_BRICKS;
    };
  }
  static Block biscuit(int x,int y,int z){
    return switch(Math.floorMod(x+3*y+z*2,7)){
      case 0,1->PACKED_MUD;
      case 2,3->vanillaBlock("brown_terracotta");
      default->MUD_BRICKS;
    };
  }
  void clearWood(int depth){
    var chunk=level.getChunkAt(base);
    for(int x=-5;x<=5;x++) for(int z=-depth;z<=depth;z++){
      var p=base.offset(x,0,z);
      int top=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,p.getX(),p.getZ())-p.getY();
      for(int y=-4;y<=Math.min(48,top);y++){
        var state=chunk.getBlockState(p.above(y));
        if(state.is(BlockTags.LOGS)||state.is(BlockTags.LEAVES))put(x,y,z,AIR);
      }
    }
  }

  void foot(int x,int z,Block material){
    for(int y=-1;y>=-6;y--){
      if(BuildPlan.read(level,base.offset(x,y,z)).isSolidRender())break;
      put(x,y,z,material);
    }
  }

  void entrance(int w,int start,int end,Block material){
    for(int x=-w;x<=w;x++) for(int z=start;z<=end;z++){
      foot(x,z,material);
      put(x,0,z,Math.abs(x)<=1?material:SNOW_BLOCK);
      for(int y=1;y<=5;y++) if(!BuildPlan.read(level,base.offset(x,y,z)).isAir())put(x,y,z,AIR);
    }
  }

  void stair(int x,int y,int z,Block block,Direction facing,boolean upside){
    put(x,y,z,block.defaultBlockState().setValue(StairBlock.FACING,facing)
        .setValue(StairBlock.HALF,upside?Half.TOP:Half.BOTTOM));
  }
  void shutter(int x,int y,int z,Direction dir,boolean open){
    put(x,y,z,SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.FACING,dir)
        .setValue(TrapDoorBlock.OPEN,open).setValue(TrapDoorBlock.HALF,Half.TOP));
  }
  void wax(int x,int y,int z,String color,int n){
    put(x,y,z,vanillaBlock(color+"_candle").defaultBlockState().setValue(CANDLES,n).setValue(LIT,true));
  }
  void brace(int x,int y,int z,Direction side){
    put(x,y,z,SPRUCE_FENCE.defaultBlockState().setValue(side==Direction.WEST?WEST:EAST,true));
  }

  void longhouse(boolean coast){
    if(!coast){
      for(int x=-4;x<=4;x++) for(int z=-6;z<=6;z++){
        if(Math.abs(x)!=4 && Math.abs(z)!=6)continue;
        put(x,-1,z,PACKED_ICE);
        put(x,0,z,stone(x,z));
      }
    }
    for(int s:SIDES){
      Direction inward=s<0?Direction.EAST:Direction.WEST;
      for(int z=-6;z<=6;z++){
        stair(s*4,5,z,DEEPSLATE_TILE_STAIRS,inward,true);
        stair(s*5,5,z,DARK_OAK_STAIRS,inward,false);
        if(z%5==0)put(s*4,7,z,SNOW);
        if(Math.abs(z)==5 || Math.abs(z)==1){
          put(s*4,1,z,stone(s,z));
          for(int y=2;y<=4;y++)put(s*4,y,z,DARK_OAK_LOG);
        }
      }
      for(int end:SIDES){
        for(int d=1;d<=3;d++){
          stair(s*d,8-d,end*6,SPRUCE_STAIRS,inward,true);
          put(s*d,9-d,end*6,STRIPPED_DARK_OAK_LOG);
        }
        put(s,10,end*6,DARK_OAK_LOG);
        put(s*2,10,end*6,DARK_OAK_LOG);
        put(s*2,4,end*6,IRON_CHAIN);
        put(s*2,5,end*6,STRIPPED_SPRUCE_LOG);
        lamp(s*2,3,end*6);
      }
      for(int y=1;y<=4;y++)put(s, y,-6,y==1?COBBLESTONE:DARK_OAK_LOG);
      stair(s,4,-6,SPRUCE_STAIRS,inward,true);
      for(int z:new int[]{-2,2})shutter(s*4,2,z,inward.getOpposite(),true);
      put(s*4,1,-2,BARREL);
      for(int z=2;z<=4;z++)put(s*4,1,z,SPRUCE_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.X));
      put(s*2,1,-4,BARREL);
      shutter(s*2,3,-4,Direction.SOUTH,false);
      put(s*2,4,-4,FLOWER_POT);
      var bed=vanillaBlock("gray_bed").defaultBlockState().setValue(HORIZONTAL_FACING,Direction.SOUTH);
      put(2*s,1,2,bed.setValue(BED_PART,BedPart.FOOT));
      put(2*s,1,3,bed.setValue(BED_PART,BedPart.HEAD));
      put(s,1,4,CHISELED_DEEPSLATE);
      put(s,2,4,LANTERN);
      put(s,1,-3,Scenery.WHITE_CARPET);
      put(s,1,-4,vanillaBlock("gray_carpet"));
    }
    for(int x=-1;x<=1;x++)put(x,5,-6,STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.X));
    for(int z=-5;z<=5;z++) if(z!=0)put(0,10,z,SNOW);
    // Hood jogs towards the back, preserving the original ridge marker at (0,9,0).
    for(int x=-1;x<=1;x++)put(x,4,0,DEEPSLATE_BRICKS);
    for(int y=4;y<=11;y++)put(0,y,1,stone(y,1));
    put(0,12,1,DEEPSLATE_BRICK_SLAB);
    for(int z=-2;z<=1;z++)stair(-1,1,z,DARK_OAK_STAIRS,Direction.WEST,true);
    shutter(-1,1,2,Direction.SOUTH,false);
    wax(-1,2,-2,"white",3);
    put(-1,2,-1,FLOWER_POT);
    put(-1,2,0,CAKE);
    put(-1,2,1,FLOWER_POT);
    put(1,1,2,Scenery.WHITE_CARPET);
    put(1,1,1,vanillaBlock("gray_carpet"));
  }

  void chalet(){
    for(int s:SIDES){
      Direction inward=s<0?Direction.EAST:Direction.WEST;
      for(int z=-4;z<=6;z++){
        stair(5*s,3,z,SPRUCE_STAIRS,inward,true);
        if(z==-3||z==5) {
          for(int y=1;y<=3;y++)put(s*5,y,z,y==1?ANDESITE:SPRUCE_LOG);

        } else if(z==-2||z==3||z==4)put(s*5,2,z,vanillaBlock("light_blue_stained_glass_pane"));
        if(z==-3||z==5)put(s*3,2,z,z==-3?STRIPPED_SPRUCE_LOG:CALCITE);
      }
      for(int z:new int[]{-2,3,4})put(s*4,2,z,z==3?CALCITE:vanillaBlock("red_terracotta"));
      for(int y=1;y<=3;y++)put(s*4,y,-4,y==1?STONE_BRICKS:DARK_OAK_LOG);
      brace(s*3,4,-4,s<0?Direction.WEST:Direction.EAST);
      lamp(s*3,3,-4);
      put(s,0,-6,COARSE_DIRT);
      put(s,1,-6,SNOW);
      for(int z=-3;z<=4;z+=2)put(s,9,z,SNOW_BLOCK);
    }
    // Project the dormer out through the east slope, with a peaked cap and sill.
    for(int z=-1;z<=1;z++){
      put(4,5,z,STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.Z));
      put(4,6,z,z==0?vanillaBlock("yellow_stained_glass"):DARK_OAK_LOG);
      for(int x=2;x<=4;x++)put(x,7,z,z==0?SPRUCE_PLANKS:CALCITE);
      if(z!=0)stair(5,7,z,SPRUCE_STAIRS,z<0?Direction.SOUTH:Direction.NORTH,false);
    }
    put(3,6,0,OCHRE_FROGLIGHT);
    put(5,5,0,SPRUCE_SLAB);
    for(int x=2;x<=5;x++)put(x,8,0,SNOW_BLOCK);
    put(5,7,0,SPRUCE_PLANKS);
    for(int y=1;y<=3;y++)for(int s:SIDES)put(s,y,5,y==1?STONE_BRICKS:BRICKS);
    put(0,3,4,BRICKS);
    put(3,1,2,LOOM);
    put(3,2,2,BOOKSHELF);
    shutter(3,3,2,Direction.WEST,false);
    put(3,4,2,FLOWER_POT);
    stair(1,1,3,DARK_OAK_STAIRS,Direction.SOUTH,false);
    shutter(2,1,3,Direction.EAST,true);
    // Two small trees. Keep the gift anchors and a clear aisle to the front door.
    put(-2,1,-2,SPRUCE_LOG);
    put(-2,2,-2,FIR);
    put(-2,3,-2,FIR);
    put(-2,4,-2,OCHRE_FROGLIGHT);
    put(-3,2,-2,FIR);
    put(-1,2,-2,FIR);
    put(-2,2,-1,Scenery.RED_WOOL);
    put(-3,1,-5,SPRUCE_LOG);
    put(-3,2,-5,FIR);
    put(-3,3,-5,FIR);
    put(-3,4,-5,GLOWSTONE);
    put(-3,5,-5,SNOW);
    put(-4,2,-5,FIR);
    put(-3,2,-6,FIR);
    put(-4,3,-5,SNOW);
    put(-3,3,-6,Scenery.RED_WOOL);
    BuildPlan.submit(() -> Hanging.place(level,base.offset(-4,1,-5)));
    BuildPlan.submit(() -> Hanging.place(level,base.offset(-3,1,-6)));
  }

  void bakery(long seed){
    for(int s:SIDES){
      Direction inward=s<0?Direction.EAST:Direction.WEST;
      for(int z=-5;z<=5;z++){
        stair(5*s,5,z,QUARTZ_STAIRS,inward,false);
        stair(5*s,4,z,QUARTZ_STAIRS,inward,true);
        if(z%3==0)put(5*s,3,z,BIRCH_FENCE);
        if(Math.abs(z)==4)for(int y=1;y<=4;y++)
          put(5*s,y,z,y%2==0?Scenery.WHITE_CONCRETE:Scenery.RED_CONCRETE);
        if(z==0||Math.abs(z)==2)shutter(5*s,2,z,inward.getOpposite(),true);
        if(Math.abs(z)==3){
          put(s*5,1,z,QUARTZ_BLOCK);
          wax(s*5,2,z,"white",2);
        }
      }
      for(int x=1;x<=4;x++){
        int y=ICING[x+5];
        stair(s*x,y-1,-5,QUARTZ_STAIRS,inward,true);
        stair(s*x,y-1,5,QUARTZ_STAIRS,inward,true);
        put(s*x,y+1,-5,x==3?Scenery.RED_CONCRETE:SNOW_BLOCK);
      }
      for(int y=1;y<=4;y++)put(s*4,y,-6,y%2==1?Scenery.RED_CONCRETE:Scenery.WHITE_CONCRETE);
      put(s*3,4,-6,Scenery.RED_CONCRETE);
      put(s*3,3,-6,Scenery.WHITE_CONCRETE);
      put(s*2,1,-6,BIRCH_FENCE.defaultBlockState().setValue(s<0?WEST:EAST,true));
      put(s*3,1,-6,BIRCH_FENCE.defaultBlockState().setValue(EAST,true).setValue(WEST,true));
      put(s*2,2,-6,LANTERN);
      put(s*3,2,1,BARREL);
      shutter(s*3,3,1,inward,false);
      wax(s*3,4,1,"white",3);
      put(s*3,1,1,BOOKSHELF);
      put(s,0,-6,SMOOTH_SANDSTONE);
    }
    put(0,0,-6,CUT_SANDSTONE);
    put(-3,1,-2,SMOKER.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.EAST));
    put(-3,2,-2,BRICKS);
    for(int y=3;y<=8;y++)put(-3,y,-2,MUD_BRICKS);
    for(int z=-2;z<=0;z++)stair(2,1,z,BIRCH_STAIRS,Direction.EAST,true);
    put(2,2,-2,FLOWER_POT);
    put(2,2,-1,CAKE);
    wax(2,2,0,"pink",2);
    put(2,1,2,SMOKER.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.NORTH));
    put(2,2,2,BRICKS);
    BuildPlan.submit(() -> Gifts.santaBox(level,base.offset(-2,1,-2),seed,HolidayLoot.Pool.SLEIGH));
    BuildPlan.submit(() -> Hanging.place(level,base.offset(1,1,2)));
  }

  void prepareSled(){
    for(int s:SIDES){
      for(int z=-5;z<=7;z++){
        foot(2*s,z,SNOW_BLOCK);
        if(z>=6)put(s*2,0,z,PACKED_ICE);
        for(int y=1;y<=3;y++)if(!BuildPlan.read(level,base.offset(s*2,y,z)).isAir())put(s*2,y,z,AIR);
      }
      for(int z=-5;z<=5;z++)for(int x=0;x<=1;x++){
        if(BuildPlan.read(level,base.offset(s*x,1,z)).is(Blocks.SNOW))put(s*x,1,z,AIR);
      }
    }
    for(int z=-7;z<=-5;z++) for(int x=-2;x<=2;x++)for(int y=1;y<=4;y++)put(x,y,z,AIR);
    foot(-4,-1,SNOW_BLOCK);
    foot(-3,-1,SNOW_BLOCK);
  }

  void runners(){
    var gold=vanillaBlock("waxed_cut_copper_stairs");
    for(int s:SIDES){
      for(int z=-4;z<=5;z++){
        if(Math.abs(z)==3)put(s*2,0,z,HONEYCOMB_BLOCK); // keep the copper runner at z=0 for discovery
        if(z!=-1 || s>0)stair(s*2,2,z,MANGROVE_STAIRS,s<0?Direction.EAST:Direction.WEST,true);
        if(z>=0 && z<=3)put(s*2,3,z,z==1?HONEYCOMB_BLOCK:vanillaBlock("red_terracotta"));
        if(z==0||z==2)shutter(s*3,2,z,s<0?Direction.WEST:Direction.EAST,true);
      }
      stair(s*2,0,-5,gold,Direction.NORTH,false);
      stair(s*2,2,-5,gold,Direction.SOUTH,true);
      stair(s*2,1,5,gold,Direction.SOUTH,false);
      for(int z=-7;z<=-4;z++)
        put(s,2,z,DARK_OAK_FENCE.defaultBlockState().setValue(NORTH,z!=-7).setValue(SOUTH,true));
      put(s,2,-3,MANGROVE_PLANKS);
      put(s,3,-7,LANTERN);
      stair(s,3,1,MANGROVE_STAIRS,Direction.SOUTH,false);
      put(s,5,5,MANGROVE_PLANKS);
      stair(s,6,5,gold,s<0?Direction.EAST:Direction.WEST,false);
      put(s,4,3,AIR);
    }
    stair(0,3,1,MANGROVE_STAIRS,Direction.SOUTH,false);
    put(0,4,2,Scenery.RED_WOOL);
    put(0,5,2,HONEYCOMB_BLOCK);
    put(0,6,5,HONEYCOMB_BLOCK);
    BuildPlan.submit(() -> Hanging.place(level,base.offset(0,3,3)));
  }

  void tree(){
    for(int s:SIDES){
      for(int t:SIDES){
        put(2*s,2,2*t,FIR);
        put(2*s,3,2*t,SNOW);
        put(s,3,2*t,FIR);
        put(s,4,2*t,SNOW);
        put(2*s,3,t,FIR);
        put(2*s,4,t,SNOW);
        put(s,5,t,SNOW);
      }
      put(s*2,3,0,SPRUCE_LOG);
      wax(s*2,4,0,s<0?"red":"yellow",2);
      put(0,3,s*2,FIR);
      put(0,4,s*2,SNOW);
      put(s,6,0,SNOW);
      put(0,6,s,SNOW);
    }
    put(0,7,0,GLOWSTONE);
    put(0,8,0,vanillaBlock("yellow_stained_glass"));
    BuildPlan.submit(() -> Hanging.place(level,base.offset(1,1,-1)));
  }
}
