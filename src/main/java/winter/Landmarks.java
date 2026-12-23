package winter;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static winter.Scenery.mix;
import static winter.Scenery.roll;
import static winter.Winter.*;

import com.mojang.serialization.Codec;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.*;

final class Landmarks extends SavedData {
  private static final List<String> VISITS = List.of("cabin", "sleigh", "gingerbread", "viking");
  static final List<String> KINDS = List.of("sleigh", "gingerbread", "viking");
  static final SavedDataType<Landmarks> TYPE =
      new SavedDataType<>(
          id("landmarks"),
          () -> new Landmarks(Map.of()),
          Codec.unboundedMap(Codec.STRING, Codec.LONG.listOf())
              .xmap(Landmarks::new, Landmarks::save),
          null);
  final Map<String, Map<Long, BlockPos>> sites = new HashMap<>();

  Landmarks(Map<String, List<Long>> stored) {
    for (String kind : KINDS) {
      var index = new HashMap<Long, BlockPos>();
      for (long value : stored.getOrDefault(kind, List.of())) {
        var p = BlockPos.of(value);
        index.put(ChunkPos.pack(p.getX() >> 4, p.getZ() >> 4), p);
      }
      sites.put(kind, index);
    }
  }

  Map<String, List<Long>> save() {
    var out = new HashMap<String, List<Long>>();
    sites.forEach((k, v) -> out.put(k, v.values().stream().map(BlockPos::asLong).toList()));
    return out;
  }

  static Landmarks of(ServerLevel l) {
    return l.getDataStorage().computeIfAbsent(TYPE);
  }

  static boolean intact(LevelChunk c, BlockPos p, String kind) {
    return switch (kind) {
      case "sleigh" ->
          c.getBlockState(p.above(2)).is(Scenery.RED_CONCRETE)
              && c.getBlockState(p.offset(2, 0, 0)).is(Scenery.vanillaBlock("waxed_cut_copper"));
      case "gingerbread" ->
          c.getBlockState(p).is(Blocks.BIRCH_PLANKS)
              && c.getBlockState(p.above(10)).is(Scenery.WHITE_CONCRETE);
      case "viking" ->
          c.getBlockState(p).is(Blocks.POLISHED_DEEPSLATE)
              && c.getBlockState(p.above(9)).is(Blocks.DARK_OAK_LOG);
      default -> false;
    };
  }

  void validate(LevelChunk c) {
    long key = c.getPos().pack();
    sites.forEach(
        (kind, index) -> {
          var p = index.get(key);
          if (p != null && !intact(c, p, kind)) {
            index.remove(key);
            setDirty();
          }
        });
  }

  static void discover(ServerLevel l) {
    if (l.dimension() != Level.OVERWORLD
        || !on("decor")
        || l.getGameTime() % 10 != 0
        || l.players().isEmpty()) return;
    for (var player : l.players()) visit(l, player);
  }

  static void visit(ServerLevel l, ServerPlayer player) {
    var registry = l.getServer().getAdvancements();
    var landmarks = of(l);
    var cabins = Scenery.Cabins.of(l);
    if (player.isSpectator() || !player.isAlive()) return;
    var cp = player.chunkPosition();
    long key = cp.pack();
    for (String kind : VISITS) {
      var pos = (kind.equals("cabin") ? cabins.positions : landmarks.sites.get(kind)).get(key);
      if (pos == null || !player.blockPosition().closerThan(pos, 7)) continue;
      var adv = registry.get(id("explore/" + kind));
      var progress = player.getAdvancements();
      if (adv == null || progress.getOrStartProgress(adv).isDone()) continue;
      var chunk = l.getChunkSource().getChunkNow(cp.x(), cp.z());
      if (chunk == null
          || !(kind.equals("cabin") ? Scenery.Cabins.intact(chunk, pos) : intact(chunk, pos, kind)))
        continue;
      var root = registry.get(id("explore/root"));
      if (root != null) progress.award(root, "visit");
      progress.award(adv, "visit");
    }
  }

  static Scenery.Spot choose(ServerLevel l, LevelChunk c, long h) {
    long seed = mix(h ^ 0x593ADD37L);
    boolean sleigh = roll(seed, cfg.sleigh_one_in);
    boolean cookie = roll(mix(seed), cfg.gingerbread_one_in);
    boolean hall = roll(mix(~seed), cfg.viking_one_in);
    if (!sleigh && !cookie && !hall) return null;
    int x = c.getPos().getMinBlockX() + 8, z = c.getPos().getMinBlockZ() + 8;
    var top = new BlockPos(x, c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    if (!c.isInsideBuildHeight(top) || !c.isInsideBuildHeight(top.above(14))) return null;
    if (c.getBlockState(top).is(Blocks.SNOW)) top = top.below();
    var p = top.above();
    var biome = c.getSection(c.getSectionIndex(p.getY())).getBiome(2, (p.getY() >> 2) & 3, 2);
    if (hall && c.getBlockState(top).is(Blocks.ICE) && inland(biome))
      return new Scenery.Spot(l, p, "viking", seed);
    if (!biome.value().coldEnoughToSnow(p, l.getSeaLevel()) || !inland(biome)) return null;
    if (cookie && biome.is(Biomes.SNOWY_SLOPES) && p.getY() >= 90 && fits(c, p, 5, 5, 4))
      return new Scenery.Spot(l, p, "gingerbread", seed);
    if (sleigh && fits(c, p, 3, 5, 1)) return new Scenery.Spot(l, p, "sleigh", seed);
    return null;
  }

  static boolean inland(Holder<net.minecraft.world.level.biome.Biome> b) {
    return !b.is(BiomeTags.IS_OCEAN) && !b.is(BiomeTags.IS_RIVER) && !b.is(BiomeTags.IS_BEACH);
  }

  static boolean fits(LevelChunk c, BlockPos p, int w, int d, int tolerance) {
    for (int x = -w; x <= w; x++)
      for (int z = -d; z <= d; z++) {
        var g = Scenery.ground(c, p.getX() + x, p.getZ() + z);
        if (g == null || Math.abs(g.getY() - p.getY()) > tolerance) return false;
      }
    return true;
  }

  // Verify a closed inland shoreline at ice level using only already loaded chunks.
  static boolean lake(ServerLevel l, BlockPos p) {
    var water = new ArrayDeque<BlockPos>();
    var seen = new HashSet<BlockPos>();
    for (int x = -3; x <= 3; x++)
      for (int z = -5; z <= 5; z++) {
        var ice = p.offset(x, -1, z);
        if (!l.getBlockState(ice).is(Blocks.ICE) || !l.getBlockState(ice.below()).is(Blocks.WATER))
          return false;
      }
    water.add(p.below());
    while (!water.isEmpty()) {
      var q = water.remove();
      if (!seen.add(q)) continue;
      if (seen.size() > 2048) return false;
      int x = q.getX(), z = q.getZ();
      var c = l.getChunkSource().getChunkNow(x >> 4, z >> 4);
      if (c == null) return false;
      var state = c.getBlockState(q);
      if (!state.is(Blocks.ICE) && !state.is(Blocks.WATER)) {
        if (!state.isSolidRender()) return false;
        continue;
      }
      if (!inland(
          c.getSection(c.getSectionIndex(q.getY()))
              .getBiome((x >> 2) & 3, (q.getY() >> 2) & 3, (z >> 2) & 3))) return false;
      for (var dir : Direction.Plane.HORIZONTAL) water.add(q.relative(dir));
    }
    return true;
  }

  static void build(Scenery.Spot spot) {
    var l = spot.level;
    var c = l.getChunkAt(spot.pos);
    var b = new Builder(l, spot.pos);
    if (spot.kind.equals("viking") && !lake(l, spot.pos)) return;
    if (c.getBlockEntities().keySet().stream()
        .anyMatch(p -> p.getY() >= spot.pos.getY() - 4 && p.getY() <= spot.pos.getY() + 12)) return;
    switch (spot.kind) {
      case "sleigh" -> b.sleigh();
      case "gingerbread" -> b.ginger();
      case "viking" -> b.hall();
      default -> throw new IllegalArgumentException(spot.kind);
    }
    b.loot(spot.kind, new Random(spot.seed));
    if (spot.kind.equals("sleigh")) {
      Gifts.santaBox(l, spot.pos.offset(-1, 4, 3), spot.seed);
      Gifts.santaBox(l, spot.pos.offset(1, 4, 3), ~spot.seed);
    }
    if (intact(c, spot.pos, spot.kind)) {
      var index = of(l);
      index.sites.get(spot.kind).put(c.getPos().pack(), spot.pos);
      index.setDirty();
    }
  }

  static ItemStack vikingTreasure(ServerLevel l, Random rng) {
    if (rng.nextInt(100) >= 30) return ItemStack.EMPTY;
    Item[] armor = {
      Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS
    };
    boolean sword = rng.nextBoolean();
    var stack = new ItemStack(sword ? Items.DIAMOND_SWORD : armor[rng.nextInt(armor.length)]);
    var ench = l.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
    if (sword) {
      // Draw two different entries without replacement. All six pairs are equally likely.
      var pool = new ArrayList<>(List.of(Enchantments.SHARPNESS, Enchantments.FIRE_ASPECT,
          Enchantments.UNBREAKING, Enchantments.SWEEPING_EDGE));
      for (int i = 0; i < 2; i++) {
        var key = pool.remove(rng.nextInt(pool.size()));
        int level = key.equals(Enchantments.SHARPNESS) ? 3 + rng.nextInt(2)
            : 1 + rng.nextInt(key.equals(Enchantments.FIRE_ASPECT) ? 2 : 3);
        stack.enchant(ench.getOrThrow(key), level);
      }
    } else {
      stack.enchant(ench.getOrThrow(Enchantments.PROTECTION), 4);
      stack.enchant(ench.getOrThrow(Enchantments.UNBREAKING), 3);
    }
    return stack;
  }

  static final class Builder {
    private static final Block RED = Scenery.RED_CONCRETE, WHITE = Scenery.WHITE_CONCRETE;
    private static final Block GOLD = Blocks.HONEYCOMB_BLOCK;
    private static final Block[] SWEETS = {
      RED,
      Scenery.vanillaBlock("lime_concrete"),
      Scenery.vanillaBlock("yellow_concrete"),
      Scenery.vanillaBlock("pink_concrete")
    };
    private final ServerLevel level;
    private final BlockPos base;

    Builder(ServerLevel l, BlockPos p) {
      level = l;
      base = p;
    }

    void put(int x, int y, int z, Block block) {
      put(x, y, z, block.defaultBlockState());
    }

    void put(int x, int y, int z, BlockState state) {
      level.setBlock(base.offset(x, y, z), state, Block.UPDATE_CLIENTS);
    }

    void lamp(int x, int y, int z) {
      put(x, y, z, Blocks.LANTERN.defaultBlockState().setValue(HANGING, true));
    }

    void door(int z, Block wood) {
      var state = wood.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
      put(0, 1, z, state.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
      put(0, 2, z, state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    void platform(int w, int d, Block floor, Block foundation) {
      for (int x = -w; x <= w; x++)
        for (int z = -d; z <= d; z++) {
          for (int y = -1; y >= -4; y--) {
            if (level.getBlockState(base.offset(x, y, z)).isSolidRender()) break;
            put(x, y, z, foundation);
          }
          put(x, 0, z, floor);
          for (int y = 1; y <= 4; y++) put(x, y, z, Blocks.AIR);
        }
    }

    // Grab3D sleigh: curled runners, berry body, green seat and ribboned parcels.
    void sleigh() {
      Block copper = Scenery.vanillaBlock("waxed_cut_copper");
      for (int z = -5; z <= 5; z++) {
        for (int s : new int[] {-1, 1}) {
          int x = s * 2;
          if (z >= -4) {
            if (!level.getBlockState(base.offset(x, -1, z)).isSolidRender())
              put(x, -1, z, Blocks.SNOW_BLOCK);
            put(x, 0, z, copper);
          }
          if (z == -5 || z == -4 || z == 5 || z == 0) put(x, 1, z, GOLD);
          if (z == -5) {
            put(x, 2, z, copper);
            put(x, 3, z, GOLD);
          }
          if (z >= -3) {
            int rim = z == 5 ? 6 : z >= 3 ? 5 : z <= -2 ? 4 : 3;
            for (int y = 2; y < rim; y++) put(x, y, z, RED);
            put(x, rim, z, GOLD);
          }
        }
        if (z >= -3)
          for (int x = -1; x <= 1; x++) {
            put(x, 2, z, RED);
            if (z == -3 || z == 5) put(x, 3, z, RED);
            if (z == 1 || z == 2) put(x, 3, z, Scenery.vanillaBlock("green_wool"));
            if (z == 2) put(x, 4, z, Scenery.vanillaBlock("green_wool"));
          }
      }
      for (int side : new int[] {-1, 1}) {
        put(side * 2, 5, -3, Blocks.LANTERN);
        put(side * 3, 3, 3, Scenery.vanillaBlock("waxed_chiseled_copper"));
        put(side, 3, 4, side < 0 ? SWEETS[1] : SWEETS[3]);
        put(side, 4, 4, WHITE);
        put(side, 5, 4, side < 0 ? RED : SWEETS[1]);
        put(side, 3, 3, SWEETS[2]);
      }
      // Raised backrest and front lip.
      for (int x = -1; x <= 1; x++) {
        put(x, 4, 5, RED);
        put(x, 5, 5, GOLD);
        put(x, 3, -3, RED);
      }
      put(0, 3, -3, GOLD);
      put(0, 6, 5, RED);
      // Snow steps to the open side of the seat.
      put(-4, 0, -1, Blocks.SNOW_BLOCK);
      put(-3, 0, -1, Blocks.SNOW_BLOCK);
      put(-3, 1, -1, Blocks.SNOW_BLOCK);
      put(-2, 3, -1, Blocks.AIR);
      put(
          -2,
          2,
          -1,
          Blocks.RED_SANDSTONE_STAIRS
              .defaultBlockState()
              .setValue(StairBlock.FACING, Direction.EAST));
    }

    // Cross section taken from the CC0 gingerbread GLB. The two outer gumdrops sit at ground level.
    static final int[] ICING = {1, 5, 6, 8, 9, 10, 9, 8, 6, 5, 1};

    void ginger() {
      platform(5, 5, WHITE, Blocks.PACKED_MUD);
      for (int x = -4; x <= 4; x++) {
        int h = ICING[x + 5];
        for (int z = -4; z <= 4; z++) {
          put(x, 0, z, Blocks.BIRCH_PLANKS);
          if (Math.abs(x) == 4 || Math.abs(z) == 4)
            for (int y = 1; y < h; y++) {
              boolean corner = Math.abs(x) == 4 && Math.abs(z) == 4;
              boolean window =
                  y >= 2 && y <= 3 && (Math.abs(x) == 4 ? Math.abs(z) == 1 : Math.abs(x) == 2);
              put(
                  x,
                  y,
                  z,
                  corner
                      ? (y % 2 == 0 ? RED : WHITE)
                      : window
                          ? Scenery.vanillaBlock("orange_stained_glass")
                          : y == 4 ? WHITE : Blocks.STRIPPED_JUNGLE_WOOD);
            }
        }
        for (int z = -5; z <= 5; z++) {
          boolean edge = Math.abs(z) == 5 || Math.abs(x) == 4 || x == 0;
          put(x, h, z, edge ? WHITE : Blocks.BRICKS);
          if (Math.abs(x) == 2) put(x, h - 1, z, edge ? WHITE : Blocks.BRICKS);
          if (!edge && (x + z) % 2 == 0) put(x, h + 1, z, SWEETS[Math.floorMod(x + 2 * z, 4)]);
          if (Math.abs(z) == 5 && x % 2 == 0) put(x, h - 1, z, WHITE);
        }
      }
      for (int s : new int[] {-1, 1}) {
        for (int z = -4; z <= 4; z += 2) put(s * 5, 1, z, SWEETS[Math.floorMod(z / 2 + s, 4)]);
        for (int y = 1; y <= 4; y++) put(s * 3, y, -5, y % 2 == 0 ? RED : WHITE);
        put(s * 2, 4, -5, RED);
        lamp(s * 2, 3, -5);
        put(s * 2, 4, 0, Blocks.SPRUCE_PLANKS);
        lamp(s * 2, 3, 0);
        put(s * 3, 1, 3, Blocks.BOOKSHELF);
        put(s * 3, 2, 3, Blocks.POTTED_RED_TULIP);
      }
      for (int x = -3; x <= 3; x++)
        put(
            x,
            4,
            0,
            Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(AXIS, Direction.Axis.X));
      door(-4, Blocks.SPRUCE_DOOR);
      put(0, 6, -4, Blocks.GLOWSTONE);
      put(-3, 1, -2, Blocks.SMOKER);
      put(-3, 1, -1, Blocks.CRAFTING_TABLE);
      put(-3, 1, 0, Blocks.CAKE);
      put(3, 1, -2, Blocks.BARREL);
      put(3, 2, -2, Blocks.LANTERN);
      for (int z = -3; z <= 2; z++)
        put(0, 1, z, z % 2 == 0 ? Scenery.WHITE_CARPET : Scenery.RED_CARPET);
      for (int y = 7; y <= 11; y++) put(2, y, 2, Blocks.BRICKS);
      put(2, 12, 2, WHITE);
      put(0, 1, -5, Scenery.RED_CARPET);
    }

    // Nordic hall: steep ridge with crossed finials, painted shields and a central hearth.
    static final int[] RIDGE = {6, 6, 7, 8, 9, 8, 7, 6, 6};

    void hall() {
      platform(3, 5, Blocks.DARK_OAK_PLANKS, Blocks.DEEPSLATE_BRICKS);
      for (int x = -3; x <= 3; x++) for (int z = -5; z <= 5; z++) put(x, -1, z, Blocks.PACKED_ICE);
      for (int x = -4; x <= 4; x++) {
        int h = RIDGE[x + 4];
        for (int z = -6; z <= 6; z++) {
          boolean trim = Math.abs(z) == 6 || Math.abs(x) == 4 || x == 0;
          put(x, h, z, trim ? Blocks.DARK_OAK_LOG : Blocks.HAY_BLOCK);
          if (!trim) put(x, h + 1, z, Blocks.SNOW);
          if (Math.abs(x) > 3 || Math.abs(z) > 5) continue;
          if (Math.abs(x) == 3 || Math.abs(z) == 5)
            for (int y = 1; y < h; y++) {
              boolean post = Math.abs(x) == 3 && z % 2 != 0;
              put(
                  x,
                  y,
                  z,
                  post
                      ? Blocks.STRIPPED_DARK_OAK_LOG
                      : y == 1
                          ? Blocks.DEEPSLATE_BRICKS
                          : y == 3 && Math.abs(z) == 2 ? Blocks.GLASS : Blocks.SPRUCE_PLANKS);
            }
        }
      }
      for (int side : new int[] {-1, 1}) {
        for (int x : new int[] {-1, 1}) {
          put(x, 10, side * 6, Blocks.DARK_OAK_LOG);
          put(x * 2, 11, side * 6, Blocks.DARK_OAK_LOG);
          put(x * 2, 12, side * 6, Blocks.CHISELED_STONE_BRICKS);
          put(x * 2, 4, side * 6, Blocks.DARK_OAK_PLANKS);
          lamp(x * 2, 3, side * 6);
        }
        for (int z = -3; z <= 3; z += 3) {
          put(side * 4, 2, z, z == 0 ? RED : Scenery.vanillaBlock("blue_concrete"));
          put(
              side * 5,
              2,
              z,
              Blocks.POLISHED_BLACKSTONE_BUTTON
                  .defaultBlockState()
                  .setValue(
                      HorizontalDirectionalBlock.FACING,
                      side > 0 ? Direction.EAST : Direction.WEST));
        }
        for (int z = -3; z <= 2; z++) put(side * 2, 1, z, Blocks.SPRUCE_SLAB);
        for (int x = -2; x <= 2; x++)
          put(
              x,
              5,
              side * 3,
              Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(AXIS, Direction.Axis.X));
        lamp(0, 4, side * 3);
      }
      door(-5, Blocks.DARK_OAK_DOOR);
      put(0, 0, 0, Blocks.POLISHED_DEEPSLATE);
      put(0, 1, 0, Blocks.CAMPFIRE);
      for (int z : new int[] {-1, 1}) put(0, 1, z, Blocks.POLISHED_DEEPSLATE_SLAB);
      put(-2, 1, 4, Blocks.SMITHING_TABLE);
      put(2, 1, 4, Blocks.GRINDSTONE);
      put(0, 3, 5, Blocks.CHISELED_DEEPSLATE);
    }

    void loot(String kind, Random rng) {
      var contents = new ArrayList<ItemStack>();
      int y = 1, z = 3;
      switch (kind) {
        case "sleigh" -> {
          y = 3;
          z = -2;
          contents.add(new ItemStack(Items.GOLDEN_APPLE));
          contents.add(new ItemStack(Items.EMERALD, 1 + rng.nextInt(4)));
          contents.add(new ItemStack(Items.SADDLE));
          contents.add(new ItemStack(Items.CARROT, 3 + rng.nextInt(8)));
          if (rng.nextInt(4) == 0) contents.add(new ItemStack(Items.GOLDEN_HORSE_ARMOR));
        }
        case "gingerbread" -> {
          contents.add(new ItemStack(Items.COOKIE, 5 + rng.nextInt(10)));
          contents.add(new ItemStack(Items.HONEY_BOTTLE, 1 + rng.nextInt(3)));
          contents.add(new ItemStack(Items.PUMPKIN_PIE, 2 + rng.nextInt(4)));
          contents.add(new ItemStack(Items.COCOA_BEANS, 3 + rng.nextInt(5)));
          contents.add(new ItemStack(Items.CAKE));
          if (on("festive_food"))
            contents.add(new ItemStack(items.get("gingerbread"), 3 + rng.nextInt(5)));
        }
        case "viking" -> {
          z = 4;
          var rare = vikingTreasure(level, rng);
          if (!rare.isEmpty()) contents.add(rare);
          var axe = new ItemStack(Items.IRON_AXE);
          axe.set(DataComponents.CUSTOM_NAME, Component.literal("Секира ярла"));
          axe.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
              .getOrThrow(Enchantments.SHARPNESS), 4);
          contents.add(axe);
          contents.add(new ItemStack(Items.IRON_INGOT, 5 + rng.nextInt(8)));
          contents.add(new ItemStack(rng.nextBoolean() ? Items.COOKED_SALMON : Items.COOKED_COD,
              4 + rng.nextInt(5)));
          contents.add(new ItemStack(Items.LEATHER, 2 + rng.nextInt(4)));
          if (rng.nextBoolean()) contents.add(new ItemStack(Items.FISHING_ROD));
          contents.add(new ItemStack(Items.SHIELD));
          contents.add(new ItemStack(Items.IRON_SPEAR));
          contents.add(new ItemStack(Items.CHAINMAIL_HELMET));
          contents.add(new ItemStack(Items.SPRUCE_BOAT));
          contents.add(new ItemStack(Items.GOLD_INGOT, 2 + rng.nextInt(5)));
          if (rng.nextInt(5) == 0) contents.add(new ItemStack(Items.TRIDENT));
        }
      }
      contents.add(new ItemStack(Items.IRON_NUGGET, 3 + rng.nextInt(8)));
      put(
          0,
          y,
          z,
          Blocks.CHEST
              .defaultBlockState()
              .setValue(
                  ChestBlock.FACING, kind.equals("sleigh") ? Direction.SOUTH : Direction.NORTH));
      if (level.getBlockEntity(base.offset(0, y, z)) instanceof ChestBlockEntity chest)
        Scenery.scatterIntoContainer(chest, contents, rng);
    }
  }
}
