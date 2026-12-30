package winter;

import static winter.Winter.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

import com.mojang.serialization.Codec;
import java.util.*;
import java.util.concurrent.TimeUnit;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.tags.BlockTags;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.*;

/**
 * Places real vanilla-block festive structures (Nordic Alpine Winter Cabin with full interior,
 * fireplace, jukebox, supply barrel & treasure chest; Giant Candy Cane; Village Christmas Tree)
 * ONCE on newly generated Overworld chunks. Strictly single-chunk safe and 0 MSPT when idle.
 */
final class Scenery {
  private static final int PLACE_FLAGS = Block.UPDATE_CLIENTS;

  static final Block RED_WOOL = vanillaBlock("red_wool");
  static final Block YELLOW_WOOL = vanillaBlock("yellow_wool");
  static final Block LIGHT_BLUE_WOOL = vanillaBlock("light_blue_wool");
  static final Block RED_CARPET = vanillaBlock("red_carpet");
  static final Block WHITE_CARPET = vanillaBlock("white_carpet");
  static final Block RED_BED = vanillaBlock("red_bed");
  static final Block RED_CONCRETE = vanillaBlock("red_concrete");
  static final Block WHITE_CONCRETE = vanillaBlock("white_concrete");

  static final Item[] MUSIC_DISCS = {
    Items.MUSIC_DISC_FLURRY,
    Items.MUSIC_DISC_CREATOR,
    Items.MUSIC_DISC_CREATOR_MUSIC_BOX,
    Items.MUSIC_DISC_OTHERSIDE,
    Items.MUSIC_DISC_RELIC,
    Items.MUSIC_DISC_PRECIPICE,
    Items.MUSIC_DISC_PIGSTEP,
    Items.MUSIC_DISC_CAT,
    Items.MUSIC_DISC_WAIT,
    Items.MUSIC_DISC_CHIRP,
    Items.MUSIC_DISC_STAL,
    Items.MUSIC_DISC_STRAD,
    Items.MUSIC_DISC_MELLOHI
  };

  static Block vanillaBlock(String path) {
    return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(path));
  }

  static long mix(long v) {
    v += 0x9e3779b97f4a7c15L;
    v = (v ^ (v >>> 30)) * 0xbf58476d1ce4e5b9L;
    v = (v ^ (v >>> 27)) * 0x94d049bb133111ebL;
    return v ^ (v >>> 31);
  }

  static boolean roll(long n, int denominator) {
    return denominator > 0 && Math.floorMod(n, denominator) == 0;
  }

  // At most one entry per loaded chunk. Unstarted work survives unload and restart.
  static final LinkedHashMap<Long,Spot> pending = new LinkedHashMap<>();
  static final net.fabricmc.fabric.api.attachment.v1.AttachmentType<Boolean> WAITING =
      net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry.createPersistent(id("pending_decor"),Codec.BOOL);
  private static BuildPlan activeBuild;
  private static final TicketType BUILD = new TicketType(600, TicketType.FLAG_LOADING);

  static void enqueue(LevelChunk c, Spot spot) {
    if (spot == null) return;
    if (!spot.kind.equals("repair")) c.setAttached(WAITING, true);
    pending.put(c.getPos().pack(),spot);
  }

  private static void finishBuild() {
    if (activeBuild == null) return;
    var first = pending.pollFirstEntry();
    var plan = activeBuild;
    activeBuild = null;
    try {
      plan.finish();
    } finally {
      first.getValue().level.getChunkSource().removeTicketWithRadius(BUILD,ChunkPos.unpack(first.getKey()),0);
    }
  }

  private static void buildTick() {
    if (pending.isEmpty()) return;
    if (!on("decor")) {
      finishBuild();
      return;
    }
    long deadline = System.nanoTime()+3_000_000L;
    int count = PerformanceGuard.mode==PerformanceGuard.Mode.NORMAL ? 2 : 1;
    while (count-- > 0 && !pending.isEmpty() && System.nanoTime()-deadline < 0) {
      var entry = pending.firstEntry();
      Spot spot = entry.getValue();
      if (!spot.loaded()) {
        if (activeBuild != null) return;
        pending.pollFirstEntry(); // marker remains on the unloaded chunk
        continue;
      }
      if (activeBuild == null) {
        var c = spot.level.getChunkAt(spot.pos);
        if (!spot.kind.equals("repair")) c.removeAttached(WAITING);
        if (!spot.kind.equals("cabin") && !Landmarks.KINDS.contains(spot.kind)) {
          pending.pollFirstEntry();
          spot.build();
          continue;
        }
        spot.level.getChunkSource().addTicketWithRadius(BUILD,c.getPos(),0);
        activeBuild = BuildPlan.prepare(spot);
      }
      if (!activeBuild.advance(deadline,192)) return;
      finishBuild();
    }
  }

  // Only eligible loaded chunks are tracked. Empty means the terrain rejected the cane.
  private static final Map<Long, Optional<BlockPos>> loadedCanes = new HashMap<>();

  static void install() {
    // Resolve saved-data codecs and Polymer display classes once before players explore.
    // No holder is attached and no blocks or drops are created during this warm-up.
    ServerLifecycleEvents.SERVER_STARTED.register(server -> {
      if (!on("decor") || !on("gifts")) return;
      var level=server.overworld();
      Hanging.of(level);
      Ledger.get(level);
      Cabins.of(level);
      Landmarks.of(level);
      Table.plate.createElementHolder(level,BlockPos.ZERO,Table.plate.defaultBlockState());
      new HolidayLoot(level,new Random(0)).present(HolidayLoot.Pool.CABIN).wrap();
    });
    ServerTickEvents.END_SERVER_TICK.register(server -> Landmarks.discover(server.overworld()));
    ServerChunkEvents.CHUNK_LOAD.register(
        (l, c, generated) -> {
          if (l.dimension() != Level.OVERWORLD) return;
          long key = c.getPos().pack();
          long hash = mix(key ^ l.getSeed());
          if (!roll(hash, cfg.cabin_one_in) && roll(mix(hash), cfg.candy_one_in)) {
            loadedCanes.put(key, generated ? Optional.empty() : findCane(c, hash));
          }
          if (generated || c.getAttached(WAITING) != null) {
            if (on("decor")) {
              var candidate = choose(l,c);
              if (candidate == null) c.removeAttached(WAITING);
              else enqueue(c,candidate);
            }
          } else {
            Landmarks.of(l).validate(c);
            var index = Cabins.of(l);
            index.inspect(c);
            var floor = index.positions.get(key);
            if (floor != null && on("decor") && needsCabinRepair(c, floor)) enqueue(c,new Spot(l,floor,"repair",0));
          }
        });

    ServerChunkEvents.CHUNK_UNLOAD.register((l, c) -> {
      if (l.dimension() == Level.OVERWORLD) {
        long key = c.getPos().pack();
        if (activeBuild != null && pending.firstEntry().getKey() == key) finishBuild();
        pending.remove(key);
        loadedCanes.remove(key);
        Landmarks.of(l).validate(c);
        Cabins.of(l).validate(c);
      }
    });

    ServerTickEvents.END_SERVER_TICK.register(
        s -> {
          if (probe != null) probe.tick();
          buildTick();
        });
    ServerLifecycleEvents.BEFORE_SAVE.register((server,flush,force) -> finishBuild());
    ServerLifecycleEvents.SERVER_STOPPING.register(server -> finishBuild());

    UseBlockCallback.EVENT.register(
        (player, world, hand, hit) -> {
          if (hand != InteractionHand.MAIN_HAND
              || !(world instanceof ServerLevel l)
              || !(player instanceof ServerPlayer p)
              || !on("decor")
              || !on("festive_food")
              || p.isSpectator()) {
            return InteractionResult.PASS;
          }
          BlockPos pos = hit.getBlockPos();
          if (l.dimension() != Level.OVERWORLD) return InteractionResult.PASS;
          int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
          long chunkKey = ChunkPos.pack(cx, cz);
          var entry = loadedCanes.get(chunkKey);
          if (entry == null || entry.isEmpty()) return InteractionResult.PASS;
          BlockPos base = entry.get();
          int x = pos.getX() - base.getX(), y = pos.getY() - base.getY();
          if (pos.getZ() != base.getZ() || !(x == 0 && y >= 0 && y <= 5
              || x == 1 && y == 5 || x == 2 && y == 4)) return InteractionResult.PASS;
          var chunk = l.getChunkSource().getChunkNow(cx, cz);
          if (chunk == null || !intactCane(chunk, base)) return InteractionResult.PASS;
          var harvest = l.getDataStorage().computeIfAbsent(Harvest.TYPE);
          if (!harvest.take(chunkKey, now() / 86400)) {
            say(p, "Здесь уже собрали леденец. Новый появится в полночь UTC.");
            return InteractionResult.SUCCESS;
          }
          give(p, new ItemStack(items.get("candy")));
          l.playSound(
              null, pos, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.BLOCKS, 0.9f, 1.2f);
          return InteractionResult.SUCCESS;
        });

    ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
      pending.clear();
      loadedCanes.clear();
      probe = null;
      misses.clear();
      vikingMisses.clear();
      if (search != null) search.interrupt();
      search = null;
      nextSearch = 0;
    });
  }

  private static boolean intactCane(LevelChunk c, BlockPos base) {
    for (int i = 0; i < 6; i++)
      if (!c.getBlockState(base.above(i)).is(i % 2 == 0 ? RED_CONCRETE : WHITE_CONCRETE))
        return false;
    return c.getBlockState(base.offset(1, 5, 0)).is(RED_CONCRETE)
        && c.getBlockState(base.offset(2, 4, 0)).is(WHITE_CONCRETE);
  }

  private static Optional<BlockPos> findCane(LevelChunk c, long hash) {
    for (int i = 0; i < 4; i++) {
      hash = mix(hash);
      int x = c.getPos().getMinBlockX() + 2 + Math.floorMod(hash, 12);
      int z = c.getPos().getMinBlockZ() + 2 + Math.floorMod(hash >>> 8, 12);
      int top = c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
      for (int y = top - 5; y >= top - 8; y--) {
        BlockPos base = new BlockPos(x, y, z);
        if (intactCane(c, base)) return Optional.of(base);
      }
    }
    return Optional.empty();
  }

  // A village is referenced by many chunks, but has only one start chunk.
  enum VillagePart { NONE, EDGE, START }

  static VillagePart village(ServerLevel l, LevelChunk c) {
    if (!cfg.village_decor || c.getAllReferences().isEmpty()) return VillagePart.NONE;
    var registry = l.registryAccess().lookupOrThrow(Registries.STRUCTURE);
    VillagePart part = VillagePart.NONE;
    for (var entry : c.getAllReferences().entrySet()) {
      var key = registry.getKey(entry.getKey());
      if (key == null || entry.getValue().isEmpty() || !key.getPath().startsWith("village_"))
        continue;
      if (entry.getValue().contains(c.getPos().pack())) return VillagePart.START;
      part = VillagePart.EDGE;
    }
    return part;
  }

  static boolean treeFits(LevelChunk c, BlockPos p) {
    if (!c.isInsideBuildHeight(p.above(8))) return false;
    for (int dx = -2; dx <= 2; dx++) {
      for (int dz = -2; dz <= 2; dz++) {
        BlockPos at = p.offset(dx, 0, dz);
        BlockPos soil = ground(c, at.getX(), at.getZ());
        if (soil == null || Math.abs(soil.getY() - p.getY()) > 1
            || c.getBlockState(soil.below()).is(Blocks.DIRT_PATH)) return false;
        int low = dx == 0 && dz == 0 ? 0 : 1;
        int high = low == 0 ? 8 : Math.max(Math.abs(dx), Math.abs(dz)) == 1 ? 6 : 4;
        for (int y = low; y <= high; y++) {
          var state = c.getBlockState(at.above(y));
          if (!state.isAir() && !state.is(Blocks.SNOW) && !state.is(Blocks.SHORT_GRASS))
            return false;
        }
      }
    }
    return true;
  }

  static Spot choose(ServerLevel l, LevelChunk c) {
    long h = mix(c.getPos().pack() ^ l.getSeed());
    VillagePart part = village(l, c);
    if (part == VillagePart.EDGE) return null;
    boolean town = part == VillagePart.START;
    if (!town && !roll(h,cfg.cabin_one_in)) {
      var landmark=Landmarks.choose(l,c,h);
      if(landmark!=null) return landmark;
    }
    String kind =
        town
            ? "tree"
            : roll(h, cfg.cabin_one_in) ? "cabin" : roll(mix(h), cfg.candy_one_in) ? "cane" : null;
    if (kind == null) return null;

    if (kind.equals("cabin")) {
      // Cabin spans dx in [-5..5], dz in [-6..6] -> strictly inside 16x16 chunk for x in [5..10], z in [6..9]
      int start = Math.floorMod(h, 24);
      for (int i = 0; i < 24; i++) {
        h = mix(h);
        int slot = (start + i * 7) % 24;
        int x = c.getPos().getMinBlockX() + 5 + slot % 6;
        int z = c.getPos().getMinBlockZ() + 6 + slot / 6;
        var p = ground(c, x, z, true);
        if (p == null || !c.isInsideBuildHeight(p.above(12))) continue;
        var biome =
            c.getSection(c.getSectionIndex(p.getY()))
                .getBiome((x >> 2) & 3, (p.getY() >> 2) & 3, (z >> 2) & 3);
        if (!biome.is(Biomes.FROZEN_PEAKS) && !biome.is(Biomes.ICE_SPIKES)) continue;
        if (!Landmarks.tooClose(l, "cabin", p.getX(), p.getZ(), c.getPos().pack())
            && clear(c, p, 4)
            && Details.ready(c,p,4,-6,5,5)) return new Spot(l, p, "cabin", h);
      }
      return null;
    }

    int radius = kind.equals("tree") ? 2 : 1;
    int minOffset = radius + 1;
    int span = Math.max(1, 16 - 2 * minOffset);
    for (int i = 0; i < (town ? 36 : 4); i++) {
      h = mix(h);
      int x = c.getPos().getMinBlockX() + minOffset + Math.floorMod(h, span);
      int z = c.getPos().getMinBlockZ() + minOffset + Math.floorMod(h >>> 8, span);
      var p = ground(c, x, z);
      if (p == null || !c.isInsideBuildHeight(p.above(10))) continue;
      if (town) {
        if (treeFits(c, p)) return new Spot(l, p, kind, h);
        continue;
      } else {
        var biome =
            c.getSection(c.getSectionIndex(p.getY()))
                .getBiome((x >> 2) & 3, (p.getY() >> 2) & 3, (z >> 2) & 3);
        if (!biome.value().coldEnoughToSnow(p, l.getSeaLevel())) continue;
      }
      if (clear(c, p, radius)) return new Spot(l, p, kind, h);
    }
    return null;
  }

  static BlockPos ground(LevelChunk c, int x, int z) {
    return ground(c, x, z, false);
  }

  static BlockPos ground(LevelChunk c, int x, int z, boolean cabin) {
    int y = c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    if (!c.isInsideBuildHeight(y)) return null;
    var p = new BlockPos(x, y, z);
    if (c.getBlockState(p).getBlock() == Blocks.SNOW) p = p.below();
    if (cabin && (c.getBlockState(p).is(BlockTags.LOGS)
        || c.getBlockState(p).is(BlockTags.LEAVES) || c.getBlockState(p).isAir())) {
      for (int i = 0; i < 48 && c.isInsideBuildHeight(p); i++) {
        var state = c.getBlockState(p);
        if (!state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES)
            && !state.isAir() && !state.is(Blocks.SNOW)) break;
        p = p.below();
      }
    }
    var b = c.getBlockState(p).getBlock();
    return b == Blocks.SNOW_BLOCK
            || (cabin && (b == Blocks.PACKED_ICE || b == Blocks.BLUE_ICE))
            || b == Blocks.GRASS_BLOCK
            || b == Blocks.DIRT
            || b == Blocks.PODZOL
            || b == Blocks.COARSE_DIRT
            || b == Blocks.STONE
            || b == Blocks.DIRT_PATH
        ? p.above()
        : null;
  }

  static boolean clear(LevelChunk c, BlockPos p, int r) {
    boolean cabin = r == 4;
    int depth = cabin ? 5 : r;
    for (int dx = -r; dx <= r; dx++)
      for (int dz = -depth; dz <= depth; dz++) {
        if (cabin && dz < -3 && Math.abs(dx) > 2) continue;
        var at = p.offset(dx, 0, dz);
        var g = ground(c, at.getX(), at.getZ(), cabin);
        if (g == null || Math.abs(g.getY() - p.getY()) > (cabin ? 4 : 2)) return false;
      }
    return true;
  }

  static final class Spot {
    final ServerLevel level;
    final BlockPos pos;
    final String kind;
    final long seed;

    final boolean coast;

    Spot(ServerLevel l, BlockPos p, String k, long s) {
      this(l,p,k,s,false);
    }

    Spot(ServerLevel l, BlockPos p, String k, long s, boolean coast) {
      this.coast=coast;
      level = l;
      pos = p.immutable();
      kind = k;
      seed = s;
    }

    boolean loaded() {
      return switch (kind) {
        case "gingerbread", "sleigh", "viking" -> corners(-5,-7,5,7);
        case "cabin" -> corners(-5,-6,5,6);
        case "repair" -> corners(-5, -5, 5, 6);
        case "tree" -> corners(-2, -2, 2, 2);
        case "cane" -> corners(0, 0, 2, 0);
        default -> false;
      };
    }

    private boolean corners(int x0, int z0, int x1, int z1) {
      return level.isLoaded(pos.offset(x0, 0, z0)) && level.isLoaded(pos.offset(x1, 0, z0))
          && level.isLoaded(pos.offset(x0, 0, z1)) && level.isLoaded(pos.offset(x1, 0, z1));
    }

    void build() {
      switch (kind) {
        case "gingerbread", "sleigh", "viking" -> Landmarks.build(this);
        case "repair" -> {
          if (Cabins.intact(level.getChunkAt(pos), pos)) repairCabin(level, pos);
        }
        case "cabin" -> {
          buildCabin(level, pos, seed);
          BuildPlan.submit(() -> Cabins.of(level).record(level.getChunkAt(pos), pos));
        }
        case "tree" -> {
          if (treeFits(level.getChunkAt(pos), pos)) buildTree(level, pos);
        }
        case "cane" -> {
          buildCane(level, pos);
          var chunk = level.getChunkAt(pos);
          if (intactCane(chunk, pos)) loadedCanes.put(chunk.getPos().pack(), Optional.of(pos));
        }
      }
    }
  }

  /**
   * Builds an architectural 9x9 Nordic Alpine Winter Log Cabin (+ 5x2 covered front porch,
   * steep A-frame spruce & stone-brick stair roof, snow drifts, exterior stone fireplace/chimney,
   * full cozy interior with bed, jukebox, kitchen, dining area, supply barrel & treasure chest).
   * Footprint stays strictly inside dx in [-5..5], dz in [-6..6] (11x13, single-chunk safe!).
   */
  static void buildCabin(ServerLevel l, BlockPos origin, long seed) {
    Random rng = new Random(mix(seed));
    var detail = new Details(l,origin);

    // Only clear after the entire site was accepted, never during a search.
    // Read directly from the owning LevelChunk when in-chunk to avoid thousands of ServerLevel dispatches.
    var originChunk = l.getChunkAt(origin);
    int ocx = originChunk.getPos().x(), ocz = originChunk.getPos().z();
    for (int dx = -5; dx <= 5; dx++) {
      for (int dz = -6; dz <= 6; dz++) {

        var column = origin.offset(dx, 0, dz);
        boolean inChunk = (column.getX() >> 4) == ocx && (column.getZ() >> 4) == ocz;
        int surfaceY = inChunk
            ? originChunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ())
            : l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
        int top = Math.min(origin.getY() + 48, surfaceY);
        for (int y = origin.getY() - 4; y <= Math.max(origin.getY() + 11, top); y++) {
          var at = column.atY(y);
          var state = inChunk ? originChunk.getBlockState(at) : l.getBlockState(at);
          if (state.is(BlockTags.LOGS) || (y <= origin.getY() + 11 && state.is(BlockTags.LEAVES)))
            set(l, at, Blocks.AIR.defaultBlockState());
        }
      }
    }
    detail.entrance(4,-6,-4,Blocks.COBBLESTONE);
    // Foundation spans the full allowed drop under both floor and porch.
    for (int dx = -4; dx <= 4; dx++) {
      for (int dz = -3; dz <= 5; dz++) {
        for (int dy = -1; dy >= -4; dy--) {
          BlockPos p = origin.offset(dx, dy, dz);
          if (BuildPlan.read(l,p).isSolidRender()) break;
          set(l, p, weatheredStone(rng));
        }
        boolean border = Math.abs(dx) == 4 || dz == -3 || dz == 5;
        boolean corner = Math.abs(dx) == 4 && (dz == -3 || dz == 5);
        BlockState floor =
            corner
                ? Blocks.SPRUCE_LOG.defaultBlockState()
                : border
                    ? weatheredStone(rng)
                    : Blocks.SPRUCE_PLANKS.defaultBlockState();
        set(l, origin.offset(dx, 0, dz), floor);
      }
    }

    // Porch foundation & deck (dx in [-2..2], dz in [-5..-4])
    for (int dx = -2; dx <= 2; dx++) {
      for (int dz = -5; dz <= -4; dz++) {
        for (int dy = -1; dy >= -4; dy--) {
          BlockPos p = origin.offset(dx, dy, dz);
          if (BuildPlan.read(l,p).isSolidRender()) break;
          set(l, p, weatheredStone(rng));
        }
        boolean porchCorner = Math.abs(dx) == 2 && dz == -5;
        set(
            l,
            origin.offset(dx, 0, dz),
            (porchCorner ? Blocks.STONE_BRICKS : Blocks.SPRUCE_PLANKS).defaultBlockState());
      }
    }
    // Entry step up to porch
    set(
        l,
        origin.offset(0, 0, -5),
        Blocks.SPRUCE_STAIRS
            .defaultBlockState()
            .setValue(StairBlock.FACING, Direction.SOUTH)
            .setValue(StairBlock.HALF, Half.BOTTOM));

    // --- 2. Clear interior air (y = 1..8 inside the cabin footprint) ---
    for (int dy = 1; dy <= 7; dy++) {
      for (int dx = -3; dx <= 3; dx++) {
        for (int dz = -2; dz <= 4; dz++) {
          set(l, origin.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
        }
      }
    }
    for (int dy = 1; dy <= 3; dy++) {
      for (int dx = -2; dx <= 2; dx++) {
        for (int dz = -5; dz <= -4; dz++) {
          set(l, origin.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
        }
      }
    }

    // --- 3. Walls: Stone-Brick Base (y=1) + Spruce Timber Walls (y=2..4) + Log Corners ---
    for (int dy = 1; dy <= 4; dy++) {
      for (int dx = -4; dx <= 4; dx++) {
        for (int dz = -3; dz <= 5; dz++) {
          boolean edgeX = Math.abs(dx) == 4;
          boolean edgeZ = dz == -3 || dz == 5;
          if (!edgeX && !edgeZ) continue;
          BlockPos p = origin.offset(dx, dy, dz);

          if (edgeX && edgeZ) {
            set(l, p, Blocks.SPRUCE_LOG.defaultBlockState());
          } else if (dz == -3 && dx == 0 && dy <= 2) {
            // Front door opening
            set(l, p, Blocks.AIR.defaultBlockState());
          } else if (dy == 1) {
            set(l, p, weatheredStone(rng));
          } else if (dy == 4 && (edgeX || edgeZ)) {
            set(l, p, Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState());
          } else if ((dy == 2 || dy == 3) && edgeX && (dz == 0 || dz == 1)) {
            // 2x2 side windows
            set(l, p, joined(Blocks.GLASS_PANE.defaultBlockState(), false));
          } else if ((dy == 2 || dy == 3) && dz == -3 && Math.abs(dx) == 2) {
            // Front windows flanking the door
            set(l, p, joined(Blocks.GLASS_PANE.defaultBlockState(), true));
          } else if (dy == 2 && dz == 5 && Math.abs(dx) == 2) {
            // Back windows flanking the fireplace
            set(l, p, joined(Blocks.GLASS_PANE.defaultBlockState(), true));
          } else {
            set(l, p, Blocks.SPRUCE_PLANKS.defaultBlockState());
          }
        }
      }
    }

    // Exterior window shutters (open Spruce Trapdoors) + Stone Brick upside-down window sills
    for (int side : new int[] {-1, 1}) {
      Direction outDir = side < 0 ? Direction.WEST : Direction.EAST;
      int outX = side * 5;
      // Side window sills at y=1
      set(
          l,
          origin.offset(outX, 1, 0),
          Blocks.STONE_BRICK_STAIRS
              .defaultBlockState()
              .setValue(StairBlock.FACING, outDir.getOpposite())
              .setValue(StairBlock.HALF, Half.TOP));
      set(
          l,
          origin.offset(outX, 1, 1),
          Blocks.STONE_BRICK_STAIRS
              .defaultBlockState()
              .setValue(StairBlock.FACING, outDir.getOpposite())
              .setValue(StairBlock.HALF, Half.TOP));
      // Open trapdoor shutters beside side windows (dz = -1 and dz = 2)
      for (int wy : new int[] {2, 3}) {
        set(
            l,
            origin.offset(outX, wy, -1),
            Blocks.SPRUCE_TRAPDOOR
                .defaultBlockState()
                .setValue(TrapDoorBlock.FACING, outDir)
                .setValue(TrapDoorBlock.OPEN, true));
        set(
            l,
            origin.offset(outX, wy, 2),
            Blocks.SPRUCE_TRAPDOOR
                .defaultBlockState()
                .setValue(TrapDoorBlock.FACING, outDir)
                .setValue(TrapDoorBlock.OPEN, true));
      }
    }

    // Front Door (real interactive Spruce Door)
    BlockState doorBase =
        Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
    set(l, origin.offset(0, 1, -3), doorBase.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
    set(l, origin.offset(0, 2, -3), doorBase.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));

    // --- 4. Covered Front Porch (dz = -5..-4) ---
    for (int side : new int[] {-2, 2}) {
      for (int y = 1; y <= 3; y++) {
        set(l, origin.offset(side, y, -5), Blocks.SPRUCE_FENCE.defaultBlockState());
      }
    }
    set(l, origin.offset(-1, 1, -5), Blocks.SPRUCE_FENCE.defaultBlockState());
    set(l, origin.offset(1, 1, -5), Blocks.SPRUCE_FENCE.defaultBlockState());
    // Porch roof awning (sloped Spruce Stairs + Snow dusting)
    for (int dx = -2; dx <= 2; dx++) {
      set(
          l,
          origin.offset(dx, 4, -5),
          Blocks.SPRUCE_STAIRS
              .defaultBlockState()
              .setValue(StairBlock.FACING, Direction.SOUTH)
              .setValue(StairBlock.HALF, Half.BOTTOM));
      set(l, origin.offset(dx, 4, -4), Blocks.SPRUCE_PLANKS.defaultBlockState());
      if (Math.abs(dx) != 0) {
        set(l, origin.offset(dx, 5, -4), Blocks.SNOW.defaultBlockState());
      }
    }
    // --- 5. Steep A-Frame Roof (y = 4..9) with Stone-Brick Trim & Snow ---
    // Gable triangles at dz = -3 and dz = +5
    for (int dz : new int[] {-3, 5}) {
      for (int step = 1; step <= 4; step++) {
        int y = 4 + step;
        int maxW = 4 - step;
        for (int dx = -maxW; dx <= maxW; dx++) {
          if (y == 6 && dx == 0) {
            set(l, origin.offset(dx, y, dz), joined(Blocks.GLASS_PANE.defaultBlockState(), true));
          } else {
            set(l, origin.offset(dx, y, dz), Blocks.SPRUCE_PLANKS.defaultBlockState());
          }
        }
      }
    }

    // Sloping roof stairs along Z = -4..6 (overhanging 1 block on every side!)
    for (int dz = -4; dz <= 6; dz++) {
      boolean isTrim = (dz == -4 || dz == 6);
      Block stairBlock = isTrim ? Blocks.STONE_BRICK_STAIRS : Blocks.SPRUCE_STAIRS;
      Block slabBlock = isTrim ? Blocks.STONE_BRICK_SLAB : Blocks.SPRUCE_SLAB;

      for (int step = 0; step <= 4; step++) {
        int y = 4 + step;
        int dist = 5 - step; // 5, 4, 3, 2, 1
        set(
            l,
            origin.offset(-dist, y, dz),
            stairBlock
                .defaultBlockState()
                .setValue(StairBlock.FACING, Direction.EAST)
                .setValue(StairBlock.HALF, Half.BOTTOM));
        set(
            l,
            origin.offset(dist, y, dz),
            stairBlock
                .defaultBlockState()
                .setValue(StairBlock.FACING, Direction.WEST)
                .setValue(StairBlock.HALF, Half.BOTTOM));

        // Solid backing under stairs on interior span so no light/snow gaps exist
        if (!isTrim && dist >= 2) {
          set(l, origin.offset(-(dist - 1), y, dz), Blocks.SPRUCE_PLANKS.defaultBlockState());
          set(l, origin.offset(dist - 1, y, dz), Blocks.SPRUCE_PLANKS.defaultBlockState());
        }
      }
      // Solid peak block + snow-dusted ridge slab
      set(l, origin.offset(0, 8, dz), Blocks.SPRUCE_PLANKS.defaultBlockState());
      set(
          l,
          origin.offset(0, 9, dz),
          slabBlock.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
      if (!isTrim && rng.nextInt(3) != 0) {
        set(l, origin.offset(0, 10, dz), Blocks.SNOW.defaultBlockState());
      }
    }

    // --- 6. Stone-Brick Fireplace & Tall Smoking Chimney (back center dz = 4..6) ---
    for (int dy = 1; dy <= 3; dy++) {
      set(l, origin.offset(-1, dy, 5), Blocks.STONE_BRICKS.defaultBlockState());
      set(l, origin.offset(1, dy, 5), Blocks.STONE_BRICKS.defaultBlockState());
      set(l, origin.offset(0, dy, 6), Blocks.STONE_BRICKS.defaultBlockState());
    }
    // Hearth base + real burning campfire safely recessed in stone bricks
    set(l, origin.offset(0, 0, 5), Blocks.BRICKS.defaultBlockState());
    set(
        l,
        origin.offset(0, 1, 5),
        Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
    // Fireplace iron grate + stone brick mantelpiece
    frameHearth(l, origin.offset(0, 1, 4), Blocks.IRON_BARS.defaultBlockState());
    set(
        l,
        origin.offset(0, 2, 5),
        Blocks.STONE_BRICK_STAIRS
            .defaultBlockState()
            .setValue(StairBlock.FACING, Direction.SOUTH)
            .setValue(StairBlock.HALF, Half.TOP));
    set(l, origin.offset(-1, 2, 4), Blocks.STONE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
    set(l, origin.offset(0, 2, 4), Blocks.STONE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
    set(l, origin.offset(1, 2, 4), Blocks.STONE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
    // A snow cap leaves the hearth as the only active fire.
    for (int y = 3; y <= 10; y++) {
      set(l, origin.offset(0, y, 5), (y % 2 == 0 ? Blocks.BRICKS : Blocks.STONE_BRICKS).defaultBlockState());
    }
    set(l,origin.offset(0,11,5),Blocks.SNOW.defaultBlockState());

    // --- 7. Full Cozy Interior ---
    // Woven runner with a stepped ivory diamond and dark green borders.
    String[] rug = {"GRG", "RWR", "WRW", "RWR", "GRG"};
    var green = vanillaBlock("green_carpet");
    for (int row = 0; row < rug.length; row++) {
      for (int x = -1; x <= 1; x++) {
        Block yarn = switch (rug[row].charAt(x + 1)) {
          case 'W' -> WHITE_CARPET;
          case 'G' -> green;
          default -> RED_CARPET;
        };
        set(l, origin.offset(x, 1, row - 2), yarn.defaultBlockState());
      }
    }

    // Timber cross-beams & hanging chandelier (warmly illuminates the whole cabin!)
    for (int dx = -3; dx <= 3; dx++) {
      set(l, origin.offset(dx, 5, 0), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(AXIS, Direction.Axis.X));
      set(l, origin.offset(dx, 5, 3), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(AXIS, Direction.Axis.X));
    }
    set(l, origin.offset(0, 7, 1), Blocks.IRON_CHAIN.defaultBlockState());
    set(l, origin.offset(0, 6, 1), Blocks.IRON_CHAIN.defaultBlockState());
    set(
        l,
        origin.offset(0, 5, 1),
        Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));

    // Sleeping Nook (back-left corner: real 2-block Red Bed + nightstand + lantern + bookshelves + Jukebox!)
    BlockState bedBase =
        RED_BED.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH);
    set(l, origin.offset(-3, 1, 2), bedBase.setValue(AbstractBedBlock.PART, BedPart.FOOT));
    set(l, origin.offset(-3, 1, 3), bedBase.setValue(AbstractBedBlock.PART, BedPart.HEAD));
    // Bookshelf + Jukebox next to bed (ready to play the looted music disc!)
    set(l, origin.offset(-3, 1, 4), Blocks.BOOKSHELF.defaultBlockState());
    set(l, origin.offset(-3, 2, 4), Blocks.BOOKSHELF.defaultBlockState());
    set(l, origin.offset(-2, 1, 4), Blocks.JUKEBOX.defaultBlockState());
    set(l, origin.offset(-2, 2, 4), Blocks.LANTERN.defaultBlockState());

    // Cozy Dining Corner (front-left: spruce fence table + pressure plate + 2 stair chairs)
    set(l, origin.offset(-2, 1, -1), Blocks.SPRUCE_FENCE.defaultBlockState());
    set(l, origin.offset(-2, 2, -1), Blocks.SPRUCE_PRESSURE_PLATE.defaultBlockState());
    set(
        l,
        origin.offset(-3, 1, -1),
        Blocks.SPRUCE_STAIRS
            .defaultBlockState()
            .setValue(StairBlock.FACING, Direction.WEST)
            .setValue(StairBlock.HALF, Half.BOTTOM));
    set(
        l,
        origin.offset(-2, 1, 0),
        Blocks.SPRUCE_STAIRS
            .defaultBlockState()
            .setValue(StairBlock.FACING, Direction.SOUTH)
            .setValue(StairBlock.HALF, Half.BOTTOM));

    // Kitchen & Crafting Wall (right wall dx = 3)
    set(l, origin.offset(3, 1, -2), Blocks.CRAFTING_TABLE.defaultBlockState());
    set(l, origin.offset(3, 2, -2), Blocks.POTTED_SPRUCE_SAPLING.defaultBlockState());
    set(
        l,
        origin.offset(3, 1, -1),
        Blocks.FURNACE.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.WEST));
    set(
        l,
        origin.offset(3, 1, 0),
        Blocks.SMOKER.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.WEST));
    set(
        l,
        origin.offset(3, 1, 1),
        Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));

    // Festive Supply Barrel (right-back corner)
    BlockPos barrelPos = origin.offset(3, 1, 3);
    set(l, barrelPos, Blocks.BARREL.defaultBlockState());
    BuildPlan.submit(() -> {
      if (l.getBlockEntity(barrelPos) instanceof BarrelBlockEntity barrel)
        Supplies.bind(barrel,"cabin",seed);
    });

    decorateCabin(l, origin);
    festiveFacade(l, origin);
    detail.chalet();
    BuildPlan.submit(() -> Gifts.santaBox(l, origin.offset(2, 1, -2), seed,HolidayLoot.Pool.CABIN));
    BuildPlan.submit(() -> Gifts.santaBox(l, origin.offset(-3, 1, -2), ~seed,HolidayLoot.Pool.CABIN));

    // Treasure Chest (beside fireplace at (2, 1, 4) with valuable vanilla loot + music discs!)
    BlockPos chestPos = origin.offset(2, 1, 4);
    set(
        l,
        chestPos,
        Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH));
    BuildPlan.submit(() -> {
      if (l.getBlockEntity(chestPos) instanceof ChestBlockEntity chest) {
        scatterIntoContainer(chest,cabinContents(l,rng),rng);
      }
    });
  }

  private static BlockState joined(BlockState state, boolean alongX) {
    return alongX ? state.setValue(EAST, true).setValue(WEST, true)
        : state.setValue(NORTH, true).setValue(SOUTH, true);
  }

  private static void reconnect(ServerLevel l, BlockPos p, boolean alongX) {
    BlockState pane = l.getBlockState(p);
    if (!pane.is(Blocks.GLASS_PANE)) return;
    for (Direction side : alongX ? List.of(Direction.EAST, Direction.WEST)
        : List.of(Direction.NORTH, Direction.SOUTH)) {
      var adjacent = l.getBlockState(p.relative(side));
      if (!adjacent.is(Blocks.GLASS_PANE) && !adjacent.isSolidRender()) return;
    }
    var fixed = joined(pane, alongX);
    if (pane != fixed) set(l, p, fixed);
  }

  private static boolean paneNeedsJoin(LevelChunk c, BlockPos p, boolean alongX) {
    BlockState pane = c.getBlockState(p);
    if (!pane.is(Blocks.GLASS_PANE)) return false;
    if (alongX ? (pane.getValue(EAST) && pane.getValue(WEST)) : (pane.getValue(NORTH) && pane.getValue(SOUTH))) {
      return false;
    }
    Direction d1 = alongX ? Direction.EAST : Direction.NORTH;
    Direction d2 = alongX ? Direction.WEST : Direction.SOUTH;
    var a1 = c.getBlockState(p.relative(d1));
    var a2 = c.getBlockState(p.relative(d2));
    return (a1.is(Blocks.GLASS_PANE) || a1.isSolidRender()) && (a2.is(Blocks.GLASS_PANE) || a2.isSolidRender());
  }

  // Fast single-chunk pre-check on CHUNK_LOAD so intact cabins never re-enqueue a repair Spot.
  static boolean needsCabinRepair(LevelChunk c, BlockPos o) {
    if (!Cabins.intact(c, o)) return false;
    for (int side : new int[] {-1, 1}) {
      for (int y = 2; y <= 3; y++) {
        if (paneNeedsJoin(c, o.offset(4 * side, y, 0), false)
            || paneNeedsJoin(c, o.offset(4 * side, y, 1), false)
            || paneNeedsJoin(c, o.offset(2 * side, y, -3), true)) return true;
      }
      if (paneNeedsJoin(c, o.offset(2 * side, 2, 5), true)) return true;
    }
    if (paneNeedsJoin(c, o.offset(0, 6, -3), true)) return true;
    var grate = o.offset(0, 1, 4);
    var bars = c.getBlockState(grate);
    return bars.is(Blocks.IRON_BARS)
        && !bars.getValue(EAST) && !bars.getValue(WEST) && !bars.getValue(NORTH) && !bars.getValue(SOUTH)
        && c.getBlockState(grate.south()).is(Blocks.CAMPFIRE)
        && c.getBlockState(grate.above()).is(Blocks.STONE_BRICK_SLAB)
        && c.getBlockState(grate.east()).isAir()
        && c.getBlockState(grate.west()).isAir()
        && c.getBlockState(grate.east().above()).is(Blocks.STONE_BRICK_SLAB)
        && c.getBlockState(grate.west().above()).is(Blocks.STONE_BRICK_SLAB);
  }

  // Only repair matching original fittings. Do not rebuild missing windows or refill loot.
  static void repairCabin(ServerLevel l, BlockPos o) {
    for (int side : new int[] {-1, 1}) {
      for (int y = 2; y <= 3; y++) {
        reconnect(l, o.offset(4 * side, y, 0), false);
        reconnect(l, o.offset(4 * side, y, 1), false);
        reconnect(l, o.offset(2 * side, y, -3), true);
      }
      reconnect(l, o.offset(2 * side, 2, 5), true);
    }
    reconnect(l, o.offset(0, 6, -3), true);
    var grate = o.offset(0, 1, 4);
    var bars = l.getBlockState(grate);
    if (!bars.is(Blocks.IRON_BARS) || bars.getValue(EAST) || bars.getValue(WEST)
        || bars.getValue(NORTH) || bars.getValue(SOUTH)
        || !l.getBlockState(grate.south()).is(Blocks.CAMPFIRE)
        || !l.getBlockState(grate.above()).is(Blocks.STONE_BRICK_SLAB)) return;
    for (var support : List.of(grate.east(), grate.west())) {
      if (!l.getBlockState(support).isAir()
          || !l.getBlockState(support.above()).is(Blocks.STONE_BRICK_SLAB)) return;
    }
    frameHearth(l, grate, bars);
  }

  private static void frameHearth(ServerLevel l, BlockPos grate, BlockState bars) {
    set(l, grate.west(), Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
    set(l, grate.east(), Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
    set(l, grate, joined(bars, true));
  }

  private static void festiveFacade(ServerLevel l, BlockPos o) {
    var fir = Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true);
    var beam = Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.X);
    var red = vanillaBlock("red_terracotta").defaultBlockState();
    // Snow-framed loft, projecting porch gable and striped winter awning.
    for(int s:new int[]{-1,1}) {
      for(int y=1;y<=4;y++) {
        set(l,o.offset(3*s,y,-3),Blocks.DARK_OAK_LOG.defaultBlockState());
        set(l,o.offset(s,y,-3),red);
      }
      for(int y=1;y<=3;y++) set(l,o.offset(s*2,y,-5),Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState());
      set(l,o.offset(s*3,1,-4),Blocks.STONE_BRICKS.defaultBlockState());
      set(l,o.offset(s*3,2,-4),fir);
      set(l,o.offset(s*3,3,-4),Blocks.LANTERN.defaultBlockState());
      set(l,o.offset(s,6,-3),joined(Blocks.GLASS_PANE.defaultBlockState(),true));
      set(l,o.offset(s,6,-2),Blocks.OCHRE_FROGLIGHT.defaultBlockState());
      set(l,o.offset(s,7,-3),red);
      set(l,o.offset(s*2,6,-3),Blocks.DARK_OAK_LOG.defaultBlockState());
      for(int d=1;d<=2;d++) {
        set(l,o.offset(s*d,6-d,-5),Blocks.DARK_OAK_STAIRS.defaultBlockState()
            .setValue(StairBlock.FACING,s>0?Direction.WEST:Direction.EAST));
        set(l,o.offset(s*d,5-d,-5),d==1?red:beam);
        set(l,o.offset(s*d,5,-4),fir);
      }
    }
    for(int x=-3;x<=3;x++) set(l,o.offset(x,5,-3),beam);
    set(l,o.offset(0,4,-5),Blocks.OCHRE_FROGLIGHT.defaultBlockState());
    set(l,o.offset(0,5,-5),RED_WOOL.defaultBlockState());
    set(l,o.offset(0,6,-5),Blocks.SNOW_BLOCK.defaultBlockState());
    set(l,o.offset(0,7,-3),Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
    set(l,o.offset(0,8,-4),Blocks.OCHRE_FROGLIGHT.defaultBlockState());
  }

  private static void decorateCabin(ServerLevel l, BlockPos o) {
    var fir = Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
    var lamp = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
    var candles = vanillaBlock("red_candle").defaultBlockState().setValue(LIT, true);
    // Draped greenery beneath the rear beam, with a lower light in the middle.
    for (int side : new int[] {-1, 1}) {
      set(l, o.offset(side * 3, 4, 3), fir);
      set(l, o.offset(side * 2, 4, 3), lamp);
      set(l, o.offset(side, 4, 3), fir);
      set(l, o.offset(side, 3, 4), candles.setValue(CANDLES, side < 0 ? 2 : 3));
      set(l, o.offset(side * 2, 3, -4), fir);
      set(l, o.offset(side, 3, -4), lamp);
    }
    set(l, o.offset(0, 4, 3), RED_WOOL.defaultBlockState());
    set(l, o.offset(0, 3, 3), lamp);
    set(l, o.offset(0, 3, -4), fir);
    set(l, o.offset(0, 3, 4), Blocks.CHISELED_STONE_BRICKS.defaultBlockState());

    // A cartographer's desk beside the bed, a pantry and a reading alcove.
    set(l, o.offset(-3, 1, 1), Blocks.CARTOGRAPHY_TABLE.defaultBlockState());
    set(l, o.offset(-3, 2, 1), Blocks.CANDLE.defaultBlockState()
        .setValue(CANDLES, 3).setValue(LIT, true));
    set(l, o.offset(-3, 3, 4), Blocks.POTTED_FERN.defaultBlockState());
    set(l, o.offset(3, 1, 4), Blocks.BOOKSHELF.defaultBlockState());
    set(l, o.offset(3, 2, 4), Blocks.DECORATED_POT.defaultBlockState());
    set(l, o.offset(3, 3, -1), Blocks.SPRUCE_TRAPDOOR.defaultBlockState()
        .setValue(TrapDoorBlock.HALF, Half.TOP).setValue(TrapDoorBlock.FACING, Direction.WEST));
    set(l, o.offset(3, 4, -1), Blocks.POTTED_RED_MUSHROOM.defaultBlockState());
  }

  private static BlockState weatheredStone(Random rng) {
    int r = rng.nextInt(10);
    if (r == 0) return Blocks.MOSSY_COBBLESTONE.defaultBlockState();
    if (r < 2) return Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
    if (r < 4) return Blocks.COBBLESTONE.defaultBlockState();
    return Blocks.STONE_BRICKS.defaultBlockState();
  }

  static List<ItemStack> cabinContents(ServerLevel level, Random rng) {
    List<ItemStack> loot = new ArrayList<>();

    // 1. Music Disc (60% chance — weighted toward winter Flurry & rare discs!)
    if (rng.nextDouble() < 0.60) {
      Item disc =
          rng.nextInt(4) == 0
              ? Items.MUSIC_DISC_FLURRY
              : MUSIC_DISCS[rng.nextInt(MUSIC_DISCS.length)];
      loot.add(new ItemStack(disc, 1));
    }

    // 2. Guaranteed valuable ores & gems
    loot.add(new ItemStack(Items.DIAMOND, 4 + rng.nextInt(5)));
    loot.add(new ItemStack(Items.EMERALD, 3 + rng.nextInt(7)));
    loot.add(new ItemStack(Items.GOLD_INGOT, 4 + rng.nextInt(7)));
    loot.add(new ItemStack(Items.EXPERIENCE_BOTTLE, 4 + rng.nextInt(9)));
    loot.add(new ItemStack(Items.GOLDEN_APPLE, 1 + rng.nextInt(2)));

    // 3. Useful adventure treasures
    Item[] utilityPool = {
      Items.NAME_TAG, Items.SADDLE, Items.SPYGLASS, Items.ENDER_PEARL, Items.AMETHYST_SHARD
    };
    Item chosenUtil = utilityPool[rng.nextInt(utilityPool.length)];
    int utilCount =
        (chosenUtil == Items.ENDER_PEARL)
            ? 2 + rng.nextInt(4)
            : (chosenUtil == Items.AMETHYST_SHARD ? 4 + rng.nextInt(7) : 1);
    loot.add(new ItemStack(chosenUtil, utilCount));

    if (rng.nextBoolean()) {
      loot.add(new ItemStack(Items.IRON_INGOT, 6 + rng.nextInt(9)));
    } else {
      loot.add(new ItemStack(Items.OBSIDIAN, 3 + rng.nextInt(5)));
    }

    switch(rng.nextInt(30)){
      case 0 -> loot.add(new ItemStack(Items.ANCIENT_DEBRIS,1+rng.nextInt(2)));
      case 1 -> loot.add(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
    }
    var rare = santaTreasure(rng);
    if (!rare.isEmpty()) loot.add(rare);
    // 50% chance for a Snow Strider I enchanted book in Santa's cabin chest
    if (rng.nextBoolean()) {
      var strider =
          level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(HolidayLoot.STRIDER);
      loot.add(
          net.minecraft.world.item.enchantment.EnchantmentHelper.createBook(
              new net.minecraft.world.item.enchantment.EnchantmentInstance(strider, 1)));
    }
    new HolidayLoot(level,rng).cabin(loot);
    return loot;
  }

  static ItemStack santaTreasure(Random rng) {
    if(rng.nextInt(100)<20) return new ItemStack(Items.EMERALD_BLOCK,2+rng.nextInt(2));
    return ItemStack.EMPTY;
  }

  static void scatterIntoContainer(Container container, List<ItemStack> itemsList, Random rng) {
    int size = container.getContainerSize();
    List<Integer> slots = new ArrayList<>(size);
    for (int i = 0; i < size; i++) slots.add(i);
    Collections.shuffle(slots, rng);
    int idx = 0;
    for (ItemStack stack : itemsList) {
      if (idx >= slots.size()) break;
      container.setItem(slots.get(idx++), stack);
    }
    container.setChanged();
  }

  /**
   * Builds a real 6-block tall striped Giant Candy Cane out of Red & White Concrete.
   */
  static void buildCane(ServerLevel l, BlockPos origin) {
    if (!l.getBlockState(origin.below()).isSolidRender()) {
      set(l, origin.below(), Blocks.SNOW_BLOCK.defaultBlockState());
    }
    BlockState red = RED_CONCRETE.defaultBlockState();
    BlockState white = WHITE_CONCRETE.defaultBlockState();
    set(l, origin.offset(0, 0, 0), red);
    set(l, origin.offset(0, 1, 0), white);
    set(l, origin.offset(0, 2, 0), red);
    set(l, origin.offset(0, 3, 0), white);
    set(l, origin.offset(0, 4, 0), red);
    set(l, origin.offset(0, 5, 0), white);
    set(l, origin.offset(1, 5, 0), red);
    set(l, origin.offset(2, 5, 0), red);
    set(l, origin.offset(2, 4, 0), white);
  }

  /**
   * Builds a real 8-block tall decorated Village Christmas Tree out of persistent Spruce Leaves,
   * Spruce Logs, colorful wool ornaments, warm lanterns, and a glowstone star on top!
   */
  static void buildTree(ServerLevel l, BlockPos origin) {
    new Details(l,origin).foot(0,0,Blocks.SPRUCE_LOG);
    BlockState log = Blocks.SPRUCE_LOG.defaultBlockState();
    BlockState leaves =
        Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);


    for (int y = 0; y <= 5; y++) {
      set(l, origin.offset(0, y, 0), log);
    }

    for (int dx = -2; dx <= 2; dx++) {
      for (int dz = -2; dz <= 2; dz++) {
        if ((dx == 0 && dz == 0) || (Math.abs(dx) == 2 && Math.abs(dz) == 2)) continue;
        set(l, origin.offset(dx, 2, dz), leaves);
      }
    }
    set(l, origin.offset(2, 2, 0), RED_WOOL.defaultBlockState());
    set(l, origin.offset(-2, 2, 0), YELLOW_WOOL.defaultBlockState());
    set(l, origin.offset(0, 2, 2), LIGHT_BLUE_WOOL.defaultBlockState());
    set(l, origin.offset(0, 2, -2), RED_WOOL.defaultBlockState());

    for (int y = 3; y <= 4; y++) {
      for (int dx = -1; dx <= 1; dx++) {
        for (int dz = -1; dz <= 1; dz++) {
          if (dx == 0 && dz == 0) continue;
          set(l, origin.offset(dx, y, dz), leaves);
        }
      }
    }
    set(l, origin.offset(1, 4, 1), YELLOW_WOOL.defaultBlockState());
    set(l, origin.offset(-1, 4, -1), RED_WOOL.defaultBlockState());
    set(
        l,
        origin.offset(1, 1, 1),
        Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
    set(
        l,
        origin.offset(-1, 1, -1),
        Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));

    set(l, origin.offset(1, 5, 0), leaves);
    set(l, origin.offset(-1, 5, 0), leaves);
    set(l, origin.offset(0, 5, 1), leaves);
    set(l, origin.offset(0, 5, -1), leaves);
    set(l, origin.offset(0, 6, 0), leaves);
    new Details(l,origin).tree();
    Hanging.place(l,origin.offset(-1,1,1));
  }

  private static void set(ServerLevel l, BlockPos pos, BlockState state) {
    BuildPlan.write(pos, state, () -> l.setBlock(pos, state, PLACE_FLAGS));
  }

  static final class Cabins extends SavedData {
    static final SavedDataType<Cabins> TYPE = new SavedDataType<>(
        id("cabins"), () -> new Cabins(List.of()),
        Codec.LONG.listOf().xmap(Cabins::new,
            data -> data.positions.values().stream().map(BlockPos::asLong).toList()), null);
    final Map<Long, BlockPos> positions = new HashMap<>();

    Cabins(List<Long> saved) {
      for (long value : saved) {
        BlockPos p = BlockPos.of(value);
        positions.put(ChunkPos.pack(p.getX() >> 4, p.getZ() >> 4), p);
      }
    }

    static Cabins of(ServerLevel level) {
      return level.getDataStorage().computeIfAbsent(TYPE);
    }

    static boolean intact(LevelChunk c, BlockPos p) {
      int x = p.getX() - c.getPos().getMinBlockX();
      int z = p.getZ() - c.getPos().getMinBlockZ();
      return x >= 5 && x <= 10 && z >= 5 && z <= 9
          && c.getBlockState(p).is(Blocks.SPRUCE_PLANKS)
          && c.getBlockState(p.above(5)).is(Blocks.STRIPPED_SPRUCE_LOG)
          && c.getBlockState(p.above(8)).is(Blocks.SPRUCE_PLANKS)
          && c.getBlockState(p.offset(0, 10, 5)).is(Blocks.BRICKS);
    }

    boolean record(LevelChunk c, BlockPos p) {
      if (!intact(c, p)) return false;
      if (!p.equals(positions.put(c.getPos().pack(), p.immutable()))) setDirty();
      return true;
    }

    boolean validate(LevelChunk c) {
      long key = c.getPos().pack();
      BlockPos p = positions.get(key);
      if (p == null) return false;
      if (intact(c, p)) return true;
      positions.remove(key);
      setDirty();
      return false;
    }

    void inspect(LevelChunk c) {
      if (validate(c)) return;
      // Recover 0.4.2 cabins directly by BlockEntity type without per-block getBlockState lookups.
      for (var entry : c.getBlockEntities().entrySet()) {
        var be = entry.getValue();
        if (be instanceof CampfireBlockEntity && record(c, entry.getKey().offset(0, -1, -5))) return;
        if (be instanceof JukeboxBlockEntity && record(c, entry.getKey().offset(2, -1, -4))) return;
      }
    }

  }

  // Access to the guard and loaded-world state is confined to the server thread.
  private static Thread search;
  private static long nextSearch;
  private static final int RADIUS = 140;
  private static int range(String kind) {
    return switch(kind) {
      case "cabin", "gingerbread", "viking" -> 320;
      default -> RADIUS;
    };
  }

  private static final TicketType CHECK = new TicketType(600, TicketType.FLAG_LOADING);
  private static final LinkedHashSet<Long> misses = new LinkedHashSet<>();
  private static final LinkedHashSet<Long> vikingMisses = new LinkedHashSet<>();
  private static Probe probe;

  // One temporary full chunk at a time. Only the normal new-chunk callback may build.
  private static final class Probe {
    final CommandSourceStack src;
    final BlockPos origin;
    final Queue<BlockPos> sites;
    final String kind;
    final BlockPos fallback;
    ChunkPos active;
    int ticks;

    Probe(
        CommandSourceStack src,
        BlockPos origin,
        Queue<BlockPos> sites,
        String kind,
        BlockPos fallback) {
      this.kind = kind;
      this.src = src;
      this.origin = origin;
      this.sites = sites;
      this.fallback = fallback;
    }

    void release() {
      if (active != null) src.getLevel().getChunkSource().removeTicketWithRadius(CHECK, active, 0);
      active = null;
    }

    void tick() {
      var level = src.getLevel();
      var chunks = level.getChunkSource();
      if (++ticks > 500 || !on("decor")) {
        complete(null);
        return;
      }
      if (active == null) {
        BlockPos site = sites.poll();
        if (site == null) {
          complete(null);
          return;
        }
        active = new ChunkPos(site.getX() >> 4, site.getZ() >> 4);
        chunks.addTicketWithRadius(CHECK, active, 0);
        return;
      }
      var chunk = chunks.getChunkNow(active.x(), active.z());
      if (chunk == null) return;
      if (Landmarks.KINDS.contains(kind)) {
        var landmarks = Landmarks.of(level);
        landmarks.validate(chunk);
        var floor = landmarks.sites.get(kind).get(active.pack());
        if (floor != null) {
          complete(entrance(kind,floor));
          return;
        }
      }
      var index = Cabins.of(level);
      if (kind.equals("cabin") && index.validate(chunk)) {
        BlockPos floor = index.positions.get(active.pack());
        if (Math.hypot(floor.getX() - origin.getX(), floor.getZ() - origin.getZ()) <= range(kind) * 16) {
          complete(floor.offset(0, 1, -1));
          return;
        }
      }
      var queued = pending.get(active.pack());
      if (queued != null && queued.kind.equals(kind)) return;
      if (kind.equals("viking")) vikingMisses.add(active.pack());
      else misses.add(active.pack());
      if (vikingMisses.size()>2048) vikingMisses.removeFirst();
      if (misses.size() > 2048) misses.removeFirst();
      release();
    }

    void complete(BlockPos result) {
      release();
      probe = null;
      nextSearch = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(1500);
      report(src, origin, kind, result != null ? result : fallback);
    }
  }

  private static BlockPos entrance(String kind,BlockPos floor) {
    return kind.equals("sleigh") ? floor.above(3) : floor.offset(0,1,-2);
  }

  static record Snapshot(ChunkGenerator generator, RandomState random, LevelHeightAccessor height,
      long seed, int sea, int cabinOdds, int caneOdds, BlockPos origin, String kind, int specialOdds,
      List<BlockPos> cabins, Map<Long, Optional<BlockPos>> canes) {
    BlockPos find(ArrayDeque<BlockPos> sites) {
      if (!kind.equals("cane")) {
        BlockPos result = null;
        long best = (long) range(kind) * range(kind) * 256 + 1;
        for (BlockPos p : cabins) {
          if (Thread.currentThread().isInterrupted()) return null;
          long dx = p.getX() - origin.getX(), dz = p.getZ() - origin.getZ();
          long distance = dx * dx + dz * dz;
          if (distance < best) {
            best = distance;
            result = p;
          }
        }
        int scanLimit =
            result == null
                ? range(kind)
                : Math.min(range(kind), Math.max(0, (int) (Math.sqrt(best) / 16.0)));
        if (scanLimit > 0 && (kind.equals("cabin") ? cabinOdds : specialOdds) > 0) {
          scan(generator, random, height, seed, sea, origin, true, scanLimit,
              cabinOdds, caneOdds, canes, sites, kind, specialOdds);
          long bestSq = best;
          long minSepSq = (long) Landmarks.MIN_SPACING * Landmarks.MIN_SPACING;
          sites.removeIf(
              s -> {
                long dx = s.getX() - origin.getX(), dz = s.getZ() - origin.getZ();
                if (dx * dx + dz * dz >= bestSq) return true;
                for (BlockPos existing : cabins) {
                  long edx = s.getX() - existing.getX(), edz = s.getZ() - existing.getZ();
                  if (edx * edx + edz * edz < minSepSq) return true;
                }
                return false;
              });
        }
        return result;
      }
      return scan(generator, random, height, seed, sea, origin, false, RADIUS,
          cabinOdds, caneOdds, canes, null,kind,0);
    }
  }

  static int locateCommand(CommandSourceStack src, String kind) {
    ServerLevel level = src.getLevel();
    if (level.dimension() != Level.OVERWORLD) {
      src.sendFailure(Component.literal("Праздничные постройки генерируются только в Обычном мире (Overworld)."));
      return 0;
    }
    if (!enabled("decor")) {
      src.sendFailure(Component.literal("Модуль decor отключён в конфиге festive_winter.json."));
      return 0;
    }
    if (probe != null || search != null || (nextSearch != 0 && System.nanoTime() - nextSearch < 0)) {
      src.sendFailure(Component.literal("Поиск уже идёт или недавно завершился. Попробуйте чуть позже."));
      return 0;
    }
    BlockPos origin = BlockPos.containing(src.getPosition());
    boolean cabin = kind.equals("cabin");
    boolean special = Landmarks.KINDS.contains(kind);
    List<BlockPos> knownSites =
        special
            ? List.copyOf(Landmarks.of(level).sites.get(kind).values())
            : cabin ? List.copyOf(Cabins.of(level).positions.values()) : List.of();
    var chunks = level.getChunkSource();
    Map<Long, Optional<BlockPos>> skipped = new HashMap<>();
    if (!kind.equals("cane")) {
      for (long key : kind.equals("viking") ? vikingMisses : misses) skipped.put(key, Optional.empty());
      for (BlockPos existing : knownSites) {
        skipped.put(ChunkPos.pack(existing.getX() >> 4, existing.getZ() >> 4), Optional.empty());
      }
    }
    var snapshot = new Snapshot(chunks.getGenerator(), chunks.randomState(),
        LevelHeightAccessor.create(level.getMinY(), level.getHeight()), level.getSeed(),
        level.getSeaLevel(), cfg.cabin_one_in, cfg.candy_one_in, origin, kind, kind.equals("viking") ? cfg.viking_one_in : kind.equals("sleigh") ? cfg.sleigh_one_in : cfg.gingerbread_one_in,
        knownSites,
        Map.copyOf(cabin || special ? skipped : loadedCanes));
    var server = level.getServer();
    search = Thread.ofPlatform().daemon().name("festive-locate").start(() -> {
      Thread current = Thread.currentThread();
      var sites = new ArrayDeque<BlockPos>();
      BlockPos result;
      try {
        result = snapshot.find(sites);
      } catch (Throwable failure) {
        server.execute(() -> finish(current, src, origin, kind, null, failure, sites));
        return;
      }
      if (!current.isInterrupted())
        server.execute(() -> finish(current, src, origin, kind, result, null, sites));
    });
    return 1;
  }

  private static void finish(Thread current, CommandSourceStack src, BlockPos origin,
      String kind, BlockPos result, Throwable error, Queue<BlockPos> sites) {
    var level = src.getLevel();
    var chunks = level.getChunkSource();
    boolean cabin = kind.equals("cabin");
    if (search != current) return;
    search = null;
    nextSearch = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(500);
    if (error != null) {
      com.mojang.logging.LogUtils.getLogger().warn("Festive locate failed", error);
      src.sendFailure(Component.literal("Ошибка поиска праздничной постройки."));
      return;
    }
    BlockPos target = result;
    if (result != null) {
      int cx = result.getX() >> 4, cz = result.getZ() >> 4;
      long key = ChunkPos.pack(cx, cz);
      var chunk = chunks.getChunkNow(cx, cz);
      if (Landmarks.KINDS.contains(kind)) {
        var index=Landmarks.of(level);
        if(chunk!=null) index.validate(chunk);
        target = result.equals(index.sites.get(kind).get(key))
            ? entrance(kind,result) : null;
      } else if (cabin) {
        var index = Cabins.of(level);
        target = result.equals(index.positions.get(key)) && (chunk == null || index.validate(chunk))
            ? result.offset(0, 1, -1) : null;
      } else if (chunk != null) {
        var base = loadedCanes.getOrDefault(key, Optional.empty()).orElse(null);
        target = base != null && intactCane(chunk, base) ? base : null;
        if (target == null) loadedCanes.replace(key, Optional.empty());
      }
    }
    if (!sites.isEmpty() && on("decor")) {
      probe = new Probe(src, origin, sites, kind, target);
      src.sendSuccess(() -> Component.literal("Проверяю ближайшие площадки для постройки. Поиск займёт до 25 секунд при 20 TPS."), false);
      return;
    }
    report(src, origin, kind, target);
  }

  private static void report(CommandSourceStack src, BlockPos origin, String kind, BlockPos found) {
    if (found == null) {
      src.sendFailure(
          Component.literal("В радиусе " + range(kind)*16 + " блоков нет подтверждённой постройки festive:" + kind + (kind.equals("viking") ? ". Ищите у скалистых берегов океана и замёрзших озёр." : ". Исследуйте снежные биомы и повторите поиск.")));
      return;
    }
    int dist =
        (int)
            Math.round(
                Math.hypot(found.getX() - origin.getX(), found.getZ() - origin.getZ()));
    String label = switch(kind) {
      case "sleigh" -> "Сани Санты";
      case "gingerbread" -> "Пряничный домик";
      case "viking" -> "Дом викинга";
      case "cane" -> "Праздничный леденец";
      default -> "Хижина Санты";
    } + " (festive:" + kind + ")";
    String tpCmd = "/tp @s " + found.getX() + " " + found.getY() + " " + found.getZ();
    Component coords =
        ComponentUtils.wrapInSquareBrackets(
                Component.translatable("chat.coordinates", found.getX(), found.getY(), found.getZ()))
            .withStyle(
                s ->
                    s.withColor(ChatFormatting.GREEN)
                        .withClickEvent(new ClickEvent.SuggestCommand(tpCmd))
                        .withHoverEvent(
                            new HoverEvent.ShowText(
                                Component.translatable("chat.coordinates.tooltip"))));
    src.sendSuccess(
        () ->
            Component.literal("❄ " + label + (kind.equals("sleigh") ? " находятся на " : " находится на "))
                .append(coords)
                .append(Component.literal(" (" + dist + " бл. от вас)")),
        false);
  }

  static BlockPos checkUnloadedCandidate(
      net.minecraft.world.level.chunk.ChunkGenerator generator,
      net.minecraft.world.level.levelgen.RandomState randomState,
      net.minecraft.world.level.biome.NoiseBiomeResolver biomeResolver,
      LevelHeightAccessor level,
      int seaLevel,
      int x,
      int z,
      int flatRadius) {
    int y =
        generator.getFirstOccupiedHeight(
            x, z, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, level, randomState);
    if (y <= seaLevel || !level.isInsideBuildHeight(y + 12)) return null;

    var biome = biomeResolver.getNoiseBiome(x >> 2, (y + 1) >> 2, z >> 2);
    if (flatRadius == 4 && !biome.is(Biomes.FROZEN_PEAKS) && !biome.is(Biomes.ICE_SPIKES)) return null;
    if (biome.is(Biomes.FROZEN_OCEAN)
        || biome.is(Biomes.DEEP_FROZEN_OCEAN)
        || biome.is(Biomes.FROZEN_RIVER)
        || biome.is(Biomes.SNOWY_BEACH)
        || !biome.value().coldEnoughToSnow(new BlockPos(x, y + 1, z), seaLevel)) {
      return null;
    }

    int[][] checks = {
      {-flatRadius, -flatRadius},
      {flatRadius, -flatRadius},
      {-flatRadius, flatRadius},
      {flatRadius, flatRadius},
      {0, -flatRadius},
      {0, flatRadius},
      {-flatRadius, 0},
      {flatRadius, 0}
    };
    for (int[] off : checks) {
      int hy =
          generator.getFirstOccupiedHeight(
              x + off[0],
              z + off[1],
              Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
              level,
              randomState);
      if (hy <= seaLevel || Math.abs(hy - y) > (flatRadius >= 4 ? 4 : flatRadius==3?1:4)) {
        return null;
      }
    }
    // For cabins, floor is placed at y+1 so interior air starts at y+2; for canes, ground is y+1.
    return new BlockPos(x, flatRadius == 4 ? y + 2 : y + 1, z);
  }

  static BlockPos locateUnloadedOnGenerator(
      net.minecraft.world.level.chunk.ChunkGenerator generator,
      net.minecraft.world.level.levelgen.RandomState randomState,
      LevelHeightAccessor level,
      long seed,
      int seaLevel,
      BlockPos origin,
      String kind,
      int maxChunkRadius) {
    if (kind.equals("viking")) {
      var sites = new ArrayDeque<BlockPos>();
      scan(generator,randomState,level,seed,seaLevel,origin,true,maxChunkRadius,
          cfg.cabin_one_in,cfg.candy_one_in,Map.of(),sites,kind,cfg.viking_one_in);
      return sites.peek();
    }
    return scan(generator, randomState, level, seed, seaLevel, origin, kind.equals("cabin"),
        maxChunkRadius, cfg.cabin_one_in, cfg.candy_one_in, Map.of(), null,kind,0);
  }

  private static BlockPos scan(ChunkGenerator generator, RandomState randomState,
      LevelHeightAccessor level, long seed, int seaLevel, BlockPos origin, boolean isCabin,
      int maxChunkRadius, int cabinOdds, int caneOdds, Map<Long, Optional<BlockPos>> canes, ArrayDeque<BlockPos> sites, String kind,int specialOdds) {
    if (!isCabin && caneOdds <= 0) return null;
    int budget = 2400;
    int ocx = origin.getX() >> 4;
    int ocz = origin.getZ() >> 4;
    var biomeResolver = generator.getBiomeSource().createUncachedResolver(randomState);
    int flatRadius = isCabin ? 4 : 1;

    for (int r = 0; r <= maxChunkRadius; r++) {
      for (int dx = -r; dx <= r; dx++) {
        if (Thread.currentThread().isInterrupted()) return null;
        int step = Math.abs(dx) == r ? 1 : 2 * r;
        for (int dz = -r; dz <= r; dz += step) {
          int cx = ocx + dx;
          int cz = ocz + dz;
          long key = ChunkPos.pack(cx, cz);
          long h = mix(key ^ seed);
          boolean hitCabin = roll(h, cabinOdds);
          if (kind.equals("viking")) {
            if (hitCabin || !roll(mix(~mix(h ^ 0x593ADD37L)),specialOdds) || canes.containsKey(key)) continue;
            int x=(cx<<4)+8,z=(cz<<4)+8;
            if (Math.hypot(x-origin.getX(),z-origin.getZ())>maxChunkRadius*16) continue;
            var b=biomeResolver.getNoiseBiome(x>>2,seaLevel>>2,z>>2);
            if (Landmarks.shore(b)) {
              if (!Landmarks.nearOcean(biomeResolver,x,z,seaLevel)) continue;
              if (!b.is(Biomes.STONY_SHORE)) {
                // Very steep snowy beaches can expose stone. Reserve most probes for known shores.
                if (sites.size()>=2 || --budget<0 ||
                    generator.getFirstOccupiedHeight(x,z,Heightmap.Types.OCEAN_FLOOR_WG,level,randomState)<seaLevel+7) continue;
              }
              sites.add(new BlockPos(x,seaLevel,z));
            } else {
              if (!Landmarks.inland(b) || !b.value().coldEnoughToSnow(new BlockPos(x,seaLevel,z),seaLevel)) continue;
              if (--budget < 0) continue;
              if (generator.getFirstOccupiedHeight(x,z,Heightmap.Types.OCEAN_FLOOR_WG,level,randomState)>seaLevel-3) continue;
              boolean wet=true;
              for(int i:new int[]{-3,3}) for(int j:new int[]{-5,5})
                if(generator.getFirstOccupiedHeight(x+i,z+j,Heightmap.Types.OCEAN_FLOOR_WG,level,randomState)>=seaLevel-1) wet=false;
              if (!wet) continue;
              sites.add(new BlockPos(x,seaLevel,z));
            }
            if (sites.size()>=8) return null;
            continue;
          }
          if (kind.equals("gingerbread") || kind.equals("sleigh")) {
            long rollSeed = mix(h ^ 0x593ADD37L);
            boolean cookie = kind.equals("gingerbread");
            if (hitCabin || !roll(cookie ? mix(rollSeed) : rollSeed,specialOdds)
                || canes.containsKey(key)) continue;
            int x=(cx<<4)+8,z=(cz<<4)+8;
            var b=biomeResolver.getNoiseBiome(x>>2,25,z>>2);
            if (cookie ? !b.is(Biomes.SNOWY_SLOPES)
                : (!Landmarks.inland(b) || !b.value().coldEnoughToSnow(new BlockPos(x,90,z),seaLevel))) continue;
            if (--budget<0) return null;
            var spot=checkUnloadedCandidate(generator,randomState,biomeResolver,level,seaLevel,x,z,cookie?5:3);
            if(spot!=null && (!cookie || spot.getY()>=90)
                && Math.hypot(x-origin.getX(),z-origin.getZ())<=maxChunkRadius*16) {
              sites.add(spot);
              if(sites.size()>=8) return null;
            }
            continue;
          }
          if (isCabin ? !hitCabin : (hitCabin || !roll(mix(h), caneOdds))) continue;
          var loaded = canes.get(key);
          if (loaded != null) {
            if (loaded.isPresent()) return loaded.get();
            continue;
          }

          var surface=biomeResolver.getNoiseBiome(cx*4+2,25,cz*4+2);
          if(isCabin) {
            if(!surface.is(Biomes.FROZEN_PEAKS) && !surface.is(Biomes.ICE_SPIKES)) continue;
          } else if(!Landmarks.inland(surface) || !surface.value().coldEnoughToSnow(
              new BlockPos((cx<<4)+8, 160, (cz<<4)+8),seaLevel)) continue;
          int first = Math.floorMod(h,24);
          long tryHash = h;
          for (int i = 0; i < 4; i++) {
            tryHash = mix(tryHash);
            int slot=(first+i*7)%24;
            int x =
                isCabin
                    ? (cx << 4) + 5 + slot%6
                    : (cx << 4) + 2 + Math.floorMod(tryHash, 12);
            int z =
                isCabin
                    ? (cz << 4) + 6 + slot/6
                    : (cz << 4) + 2 + Math.floorMod(tryHash >>> 8, 12);
            if (--budget<0) return null;
            BlockPos candidate =
                checkUnloadedCandidate(
                    generator, randomState, biomeResolver, level, seaLevel, x, z, flatRadius);
            if (candidate != null) {
              if (sites == null) return candidate;
              if (Math.hypot(x - origin.getX(), z - origin.getZ()) <= maxChunkRadius * 16) {
                sites.add(candidate);
                if (sites.size() >= 8) return null;
              }
              break;
            }
          }
        }
      }
    }
    return null;
  }

  static final class Harvest extends SavedData {
    static final SavedDataType<Harvest> TYPE =
        new SavedDataType<>(
            id("candy_days"),
            () -> new Harvest(Map.of()),
            Codec.unboundedMap(Codec.STRING, Codec.LONG).xmap(Harvest::new, s -> s.days),
            null);
    final Map<String, Long> days;

    private long prunedDay = Long.MIN_VALUE;

    Harvest(Map<String, Long> values) {
      days = new HashMap<>(values);
      prune(now() / 86400);
    }

    void prune(long day) {
      if (day == prunedDay) return;
      prunedDay = day;
      if (days.values().removeIf(value -> value < day - 1 || value > day)) setDirty();
    }

    boolean take(long key, long day) {
      prune(day);
      String k = Long.toString(key);
      if (days.getOrDefault(k, -1L) >= day) return false;
      days.put(k, day);
      setDirty();
      return true;
    }
  }
}
