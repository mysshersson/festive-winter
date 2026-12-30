package winter;

import static net.minecraft.commands.Commands.*;
import static winter.Winter.*;

import com.mojang.brigadier.arguments.*;
import com.mojang.serialization.*;
import eu.pb4.polymer.virtualentity.api.*;
import eu.pb4.polymer.virtualentity.api.elements.*;
import java.time.*;
import java.util.*;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.*;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.predicates.*;
import net.minecraft.world.phys.*;

public class Table extends Block
    implements eu.pb4.polymer.core.api.block.PolymerBlock {
  static Table box, plate, hanging;
  final String name, module;

  Table(Properties props, String name, String module) {
    super(props);
    this.name = name;
    this.module = module;
  }

  static Table make(String name, String mod) {
    var k = ResourceKey.create(Registries.BLOCK, id(name));
    var props=Properties.of().setId(k).strength(.8f,.8f).noLootTable().noOcclusion()
        .pushReaction(net.minecraft.world.level.material.PushReaction.IMMOVEABLE);
    Table block = name.equals("pudding") ? new Plate(props,name,mod)
        : new GroundGift(props,name,mod);
    return Registry.register(BuiltInRegistries.BLOCK,k,block);
  }

  private static final net.minecraft.world.level.block.state.properties.IntegerProperty WRAP =
      net.minecraft.world.level.block.state.properties.IntegerProperty.create("wrap",0,3);
  static final class Plate extends Table implements BlockWithElementHolder {
    Plate(Properties props,String name,String mod){super(props,name,mod);}
  }

  static final class GroundGift extends Table implements eu.pb4.polymer.core.api.block.PolymerHeadBlock {
    // Red, green, blue and gold, in HolidayLoot.WRAPS order. No HTTP work on the server.
    private static final String[] SKINS={
      skin("a03bd00421729cd635cd3b48243430ad47cf707018a5916ff59549d5ecd6f879"), // https://mc-heads.com/skulls/04af0cdc-16ee-4b93-9dc0-f8ece534ac0b
      skin("4fea36a9e73ab3b08d6479cd1e0004495ef29212fa7cff56b556fd46b0dda71"), // https://mc-heads.com/skulls/19e49343-9406-4b98-b09d-b002063cbb51
      skin("20f42e9e5ce161d1d7a6857759ea1cf2806e91d3bb9f44cae2268c38e9c87ade"), // https://mc-heads.com/skulls/0ee43424-c074-4494-8c6a-95eb0a76d76b
      skin("bcaad86c708eb27773a64f93479e39f0442a5ce086b63296c7b7d1cf51160956"), // https://mc-heads.com/skulls/440831d1-6cf6-4928-8e43-9416afc23d21
    };
    private static String skin(String hash){
      var json="{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/"+hash+"\"}}}";
      return Base64.getEncoder().encodeToString(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    @Override public String getPolymerSkinValue(BlockState state,BlockPos pos,PacketContext ctx){
      return SKINS[state.getValue(WRAP)];
    }
    static final net.minecraft.world.phys.shapes.VoxelShape SHAPE=Block.box(4,0,4,12,8,12);
    GroundGift(Properties props,String name,String mod){super(props,name,mod);}
    @Override protected void createBlockStateDefinition(
        net.minecraft.world.level.block.state.StateDefinition.Builder<Block,BlockState> builder){
      builder.add(WRAP,SkullBlock.ROTATION);
    }
    @Override public BlockState getPolymerBlockState(BlockState state, PacketContext ctx){
      return Blocks.PLAYER_HEAD.defaultBlockState().setValue(SkullBlock.ROTATION,state.getValue(SkullBlock.ROTATION));
    }
    @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state,
        BlockGetter world, BlockPos pos, net.minecraft.world.phys.shapes.CollisionContext ctx){
      return SHAPE;
    }
    @Override protected BlockState updateShape(BlockState state,LevelReader world,ScheduledTickAccess ticks,
        BlockPos pos,Direction dir,BlockPos neighbor,BlockState adjacent,net.minecraft.util.RandomSource rng){
      if(dir==Direction.DOWN && !supported(world,pos)) return Blocks.AIR.defaultBlockState();
      return state;
    }
  }

  static boolean supported(BlockGetter world,BlockPos p) {
    var below=p.below();
    var base=world.getBlockState(below);
    return base.isFaceSturdy(world,below,Direction.UP) && base.getFluidState().isEmpty();
  }

  static BlockPos landing(ServerLevel l,BlockPos p) {
    if(!l.isLoaded(p)||!l.isInsideBuildHeight(p)) return null;
    // Never tunnel through a ceiling, fluid or container looking for a floor.
    for(;p.getY()>l.getMinY();p=p.below()){
      var state=l.getBlockState(p);
      if(!state.isAir() && !state.is(Blocks.SNOW) && !state.is(net.minecraft.tags.BlockTags.WOOL_CARPETS) && !state.is(Blocks.SHORT_GRASS)) return null;
      if(supported(l,p)) return p.immutable();
    }
    return null;
  }

  BlockState wrapped(String color) {
    return defaultBlockState().setValue(WRAP,Math.max(0,HolidayLoot.WRAPS.indexOf(color)))
        .setValue(SkullBlock.ROTATION,java.util.concurrent.ThreadLocalRandom.current().nextInt(16));
  }

  static void register() {

    box = make("gift", "gifts");
    plate = make("pudding", "festive_food");
    hanging = make("hanging_gift","gifts");
  }

  public BlockState getPolymerBlockState(BlockState state, PacketContext ctx) {
    return Blocks.BARRIER.defaultBlockState();
  }

  static String key(ServerLevel l, BlockPos pos) {
    return l.dimension().identifier() + "/" + pos.asLong();
  }

  static void placement(String mod, String name, Table block) {
    UseBlockCallback.EVENT.register(
        (player, world, hand, hit) -> {
          if (!(player instanceof ServerPlayer p) || !on(mod) || p.isSpectator())
            return InteractionResult.PASS;
          var held = p.getItemInHand(hand);
          if (held.getItem() != items.get(name)) return InteractionResult.PASS;
          var pos = hit.getBlockPos().relative(hit.getDirection());
          var l = p.level();
          if (!l.isEmptyBlock(pos)
              || !l.mayInteract(p, pos)
              || !p.mayUseItemAt(pos, hit.getDirection(), held)
              || !l.isUnobstructed(
                  block.defaultBlockState(),
                  pos,
                  net.minecraft.world.phys.shapes.CollisionContext.empty()))
            return InteractionResult.FAIL;
          var contents = held.get(parcel);
          if (block == box && (contents == null || !supported(l,pos))) return InteractionResult.FAIL;
          var data = Ledger.get(l);
          if (!l.setBlockAndUpdate(pos, block==box ? block.wrapped(contents.color()) : block.defaultBlockState())) return InteractionResult.FAIL;
          if (block == box) data.boxes.put(key(l, pos), contents);
          else data.plates.put(key(l, pos), 8);
          data.setDirty();
          held.shrink(1);
          return InteractionResult.SUCCESS;
        });
  }

  // Successful opens and admin pickups consume their entries before removing the block.
  public static void removed(ServerLevel level, BlockPos pos, BlockState old) {
    if(old.is(hanging)){Hanging.of(level).forget(pos);return;}
    var data = Ledger.get(level);
    String k = key(level, pos);
    if (old.is(box)) {
      var gift = data.boxes.remove(k);
      if (gift == null) return;
      data.setDirty();
      popResource(level, pos, gift.wrap());
    } else if (data.plates.remove(k) != null) {
      data.setDirty();
    }
  }

  void click(ServerPlayer p, ServerLevel l, BlockPos pos) {
    if (p.level() != l
        || p.isSpectator()
        || !p.isAlive()
        || p.distanceToSqr(Vec3.atCenterOf(pos)) > 25
        || l.getBlockState(pos).getBlock() != this) return;
    if(this==hanging){Hanging.of(l).open(l,pos,p);return;}
    var data = Ledger.get(l);
    var k = key(l, pos);
    if (p.isShiftKeyDown() && admin(p.createCommandSourceStack())) {
      var b = data.boxes.remove(k);
      data.plates.remove(k);
      data.setDirty();
      l.removeBlock(pos, false);
      if (b != null) give(p, b.wrap());
      return;
    }

    // The Polymer interaction entity can intercept mining. Route sneak-use through vanilla breaking.
    if (p.isShiftKeyDown() && p.mayBuild() && l.mayInteract(p, pos)) {
      p.gameMode.destroyBlock(pos);
      return;
    }
    if (!on(module)) return;
    if (this == box) {
      var b = data.boxes.get(k);
      if (b != null)
        b.open(
            p,
            pos,
            () -> {
              data.boxes.remove(k);
              data.setDirty();
              l.removeBlock(pos, false);
            });
    } else if (p.canEat(false)) {
      int left = data.plates.getOrDefault(k, 0);
      if (left <= 0) return;
      p.getFoodData().eat(4, .6f);
      if (p instanceof net.minecraft.server.level.ServerPlayer serverPlayer) Frost.warm(serverPlayer, EndgameConfig.C.warmthSeconds);
      if (left == 1) {
        data.plates.remove(k);
        l.removeBlock(pos, false);
      } else data.plates.put(k, left - 1);
      data.setDirty();
    }
  }

  public boolean tickElementHolder(ServerLevel l, BlockPos p, BlockState s) {
    return false;
  }

  public ElementHolder createElementHolder(ServerLevel l, BlockPos pos, BlockState state) {
    var holder = new ElementHolder();

    var display=new ItemDisplayElement(items.get(name));
    display.setScale(new org.joml.Vector3f(.9f));
    holder.addElement(display);
    var hit =
        new InteractionElement(
            new VirtualElement.InteractionHandler() {
              public void interact(ServerPlayer p, InteractionHand hand, Vec3 v, boolean sneaking) {
                if (hand == InteractionHand.MAIN_HAND) click(p, l, pos);
              }
            });
    hit.setWidth(1.02f);
    hit.setHeight(1.02f);
    hit.setOffset(new Vec3(0, -.5, 0));
    holder.addElement(hit);
    return holder;
  }

  protected InteractionResult useWithoutItem(
      BlockState s,
      Level l,
      BlockPos pos,
      net.minecraft.world.entity.player.Player player,
      BlockHitResult hit) {
    if (player instanceof ServerPlayer p) click(p, p.level(), pos);
    return InteractionResult.SUCCESS;
  }
}

