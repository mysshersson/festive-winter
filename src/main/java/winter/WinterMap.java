package winter;

import static net.minecraft.world.level.biome.Biomes.*;
import static net.minecraft.world.level.biome.Climate.Parameter.*;

import com.mojang.datafixers.util.Pair;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.biome.Climate.Parameter;

/**
 * Construct the native climate index once. No callbacks during noise sampling.
 *
 * Strictly macro-climate driven (low-frequency temperature + humidity), NEVER splitting warm/cold
 * biomes on high-frequency weirdness (ridges). Weirdness is used ONLY for rivers (|w| < 0.05).
 *
 * Guaranteed multi-hundred-block progressive transitions on BOTH land and sea:
 *   Tier 0 (Deep Winter, T <= -0.15): Frozen Peaks, Snowy Slopes, Grove, inland Ice Spikes, Snowy Plains/Taiga
 *   Tier 1 (Soft Winter, -0.15..T_COLD): Snowy Slopes, Grove, Snowy Plains/Taiga, Snowy Beach, Frozen River/Ocean
 *   Tier 2 (Cool Green Buffer, T_COLD..T_WARM): Taiga, Plains, Meadow, Birch, Cherry, Forest, Dark Forest, Swamp,
 *                                               Beach, River, Cold Ocean / Deep Cold Ocean
 *   Tier 3 (Warm Buffer, T_WARM..T_HOT): Savanna / Savanna Plateau (dry), Sparse Jungle (wet),
 *                                        Beach, River, Lukewarm Ocean / Deep Lukewarm Ocean
 *   Tier 4 (Hot / Tropical, T >= T_HOT):
 *     - Dry (H < -0.12): Desert, Badlands / Wooded Badlands
 *     - Semi-Arid Buffer (-0.12..0.00): Savanna / Savanna Plateau
 *     - Moist Edge Buffer (0.00..+0.12): Sparse Jungle
 *     - Humid Tropical (H >= +0.12): Bamboo Jungle, Jungle, Mangrove Swamp
 *     - Sea: Warm Ocean / Deep Lukewarm Ocean
 */
public final class WinterMap {
  private static final Parameter ALL = span(-2f, 2f);

  // Macro-climate temperature boundaries (smooth low-frequency noise, ~1500-2500 block wavelength)
  static final float T_DEEP_END = -0.14f;
  static final float T_COLD_END = 0.23f;
  static final float T_COOL_END = 0.33f;
  static final float T_WARM_END = 0.42f;

  // Macro-climate humidity split inside warm/hot continents (separates Desert from Bamboo Jungle)
  static final float H_DRY_END = -0.12f;
  static final float H_MID_SPLIT = 0.00f;
  static final float H_WET_START = 0.12f;

  // Continentalness bands (aligned with vanilla OverworldBiomeBuilder)
  private static final Parameter DEEP_SEA = span(-2f, -0.455f);
  private static final Parameter COAST_SEA = span(-0.455f, -0.19f);
  private static final Parameter SHORE = span(-0.19f, -0.11f);
  private static final Parameter NEAR_LAND = span(-0.11f, 0.03f);
  private static final Parameter INLAND = span(0.03f, 2f);
  private static final Parameter ALL_LAND = span(-0.11f, 2f);

  // Weirdness bands: rivers ONLY at |w| < 0.05
  private static final Parameter RIVER_W = span(-0.05f, 0.05f);
  private static final Parameter[] NON_RIVER_W = {span(-2f, -0.05f), span(0.05f, 2f)};

  private final HolderGetter<Biome> lookup;
  private final List<Pair<Climate.ParameterPoint, Holder<Biome>>> rows = new ArrayList<>();

  private WinterMap(HolderGetter<Biome> lookup) {
    this.lookup = lookup;
  }

  public static Climate.ParameterList<Holder<Biome>> build(
      HolderGetter<Biome> lookup, Climate.ParameterList<Holder<Biome>> vanilla) {
    var map = new WinterMap(lookup);
    for (var row : vanilla.values()) {
      var b = row.getSecond();
      if (b.is(LUSH_CAVES)
          || b.is(DRIPSTONE_CAVES)
          || b.is(DEEP_DARK)
          || b.is(ICE_CAVES)
          || b.is(SULFUR_CAVES)) map.rows.add(row);
    }
    map.surface();
    return new Climate.ParameterList<>(map.rows);
  }

  private void add(
      Parameter temp,
      Parameter humid,
      Parameter cont,
      Parameter erosion,
      Parameter ridges,
      ResourceKey<Biome> biome) {
    var holder = lookup.getOrThrow(biome);
    for (float depth : new float[] {0f, 1f}) {
      rows.add(
          Pair.of(
              Climate.parameters(temp, humid, cont, erosion, point(depth), ridges, 0f), holder));
    }
  }

  private void addNonRiver(
      Parameter temp,
      Parameter humid,
      Parameter cont,
      Parameter erosion,
      ResourceKey<Biome> biome) {
    for (Parameter w : NON_RIVER_W) {
      add(temp, humid, cont, erosion, w, biome);
    }
  }

  private void surface() {
    addDeepWinter(span(-2f, T_DEEP_END));
    addSoftWinter(span(T_DEEP_END, T_COLD_END));
    addCoolGreen(span(T_COLD_END, T_COOL_END));
    addWarmBuffer(span(T_COOL_END, T_WARM_END));
    addHotTropical(span(T_WARM_END, 2f));
  }

  /**
   * Tier 0: Deep Winter. Contains Frozen Peaks and strictly inland Ice Spikes so they are always
   * deeply buffered by Soft Winter (Tier 1) before any non-snowy biome.
   */
  private void addDeepWinter(Parameter temp) {
    // Oceans & Snowy Shore
    add(temp, ALL, DEEP_SEA, ALL, ALL, DEEP_FROZEN_OCEAN);
    add(temp, ALL, COAST_SEA, ALL, ALL, FROZEN_OCEAN);
    add(temp, ALL, SHORE, ALL, RIVER_W, FROZEN_RIVER);
    addNonRiver(temp, ALL, SHORE, ALL, SNOWY_BEACH);

    // Rivers on non-peak land (E >= -0.375)
    add(temp, ALL, ALL_LAND, span(-0.375f, 2f), RIVER_W, FROZEN_RIVER);

    // High peaks (all weirdness so rivers do not slice through mountains)
    // Keep Frozen Peaks strictly inland (C >= 0.03) so coastal cliffs stay Snowy Slopes
    add(temp, ALL, NEAR_LAND, span(-2f, -0.375f), ALL, SNOWY_SLOPES);
    add(temp, ALL, INLAND, span(-2f, -0.52f), ALL, FROZEN_PEAKS);
    add(temp, ALL, INLAND, span(-0.52f, -0.375f), ALL, SNOWY_SLOPES);

    // Foothills & Slopes (non-river)
    addNonRiver(temp, ALL, ALL_LAND, span(-0.375f, -0.31f), SNOWY_SLOPES);
    addNonRiver(temp, ALL, ALL_LAND, span(-0.31f, -0.22f), GROVE);

    // Flatlands: Ice Spikes strictly inland & dry; coastal near-land stays Snowy Plains/Taiga
    Parameter flat = span(-0.22f, 2f);
    addNonRiver(temp, span(-2f, 0.02f), NEAR_LAND, flat, SNOWY_PLAINS);
    addNonRiver(temp, span(0.02f, 2f), NEAR_LAND, flat, SNOWY_TAIGA);

    addNonRiver(temp, span(-2f, -0.18f), INLAND, flat, ICE_SPIKES);
    addNonRiver(temp, span(-0.18f, 0.05f), INLAND, flat, SNOWY_PLAINS);
    addNonRiver(temp, span(0.05f, 2f), INLAND, flat, SNOWY_TAIGA);
  }

  /**
   * Tier 1: Soft Winter border zone. Pure snow biomes (NO Ice Spikes, NO Frozen Peaks) providing
   * a wide, gentle snowy-woods transition toward Cool Green biomes.
   */
  private void addSoftWinter(Parameter temp) {
    // Oceans & Snowy Shore
    add(temp, ALL, DEEP_SEA, ALL, ALL, DEEP_FROZEN_OCEAN);
    add(temp, ALL, COAST_SEA, ALL, ALL, FROZEN_OCEAN);
    add(temp, ALL, SHORE, ALL, RIVER_W, FROZEN_RIVER);
    addNonRiver(temp, ALL, SHORE, ALL, SNOWY_BEACH);

    // Rivers
    add(temp, ALL, ALL_LAND, span(-0.375f, 2f), RIVER_W, FROZEN_RIVER);

    // Mountains & Foothills (no jagged Frozen Peaks)
    add(temp, ALL, ALL_LAND, span(-2f, -0.375f), ALL, SNOWY_SLOPES);
    addNonRiver(temp, ALL, ALL_LAND, span(-0.375f, -0.22f), GROVE);

    // Flatlands
    Parameter flat = span(-0.22f, 2f);
    addNonRiver(temp, span(-2f, -0.05f), ALL_LAND, flat, SNOWY_PLAINS);
    addNonRiver(temp, span(-0.05f, 2f), ALL_LAND, flat, SNOWY_TAIGA);
  }

  /**
   * Tier 2: Cool & Temperate Green Buffer. 100% unfrozen oceans/rivers/shores and green forests,
   * plains, meadows, and cherry groves separating ALL winter biomes from ALL warm/savanna/jungle biomes.
   */
  private void addCoolGreen(Parameter temp) {
    // Unfrozen Temperate Oceans & Shores
    add(temp, ALL, DEEP_SEA, ALL, ALL, DEEP_OCEAN);
    add(temp, ALL, COAST_SEA, ALL, ALL, OCEAN);
    add(temp, ALL, SHORE, ALL, RIVER_W, RIVER);
    addNonRiver(temp, ALL, SHORE, span(-2f, -0.2225f), STONY_SHORE);
    addNonRiver(temp, ALL, SHORE, span(-0.2225f, 2f), BEACH);

    // Liquid Rivers
    add(temp, ALL, ALL_LAND, span(-0.375f, 2f), RIVER_W, RIVER);

    // Unfrozen Mountains (Stony Peaks — never snow-capped!)
    add(temp, ALL, ALL_LAND, span(-2f, -0.45f), ALL, STONY_PEAKS);
    add(temp, span(-2f, 0.05f), ALL_LAND, span(-0.45f, -0.375f), ALL, MEADOW);
    add(temp, span(0.05f, 0.30f), ALL_LAND, span(-0.45f, -0.375f), ALL, CHERRY_GROVE);
    add(temp, span(0.30f, 2f), ALL_LAND, span(-0.45f, -0.375f), ALL, OLD_GROWTH_SPRUCE_TAIGA);

    // Foothills (non-river)
    Parameter hills = span(-0.375f, -0.22f);
    addNonRiver(temp, span(-2f, 0.05f), ALL_LAND, hills, MEADOW);
    addNonRiver(temp, span(0.05f, 0.30f), ALL_LAND, hills, CHERRY_GROVE);
    addNonRiver(temp, span(0.30f, 2f), ALL_LAND, hills, OLD_GROWTH_SPRUCE_TAIGA);

    // Flatlands: smooth dry-to-wet progression matching both snowy and warm neighbors
    Parameter flat = span(-0.22f, 2f);
    addNonRiver(temp, span(-2f, -0.15f), ALL_LAND, flat, PLAINS);
    addNonRiver(temp, span(-0.15f, 0.04f), ALL_LAND, flat, TAIGA);
    addNonRiver(temp, span(0.04f, 0.20f), ALL_LAND, flat, BIRCH_FOREST);
    addNonRiver(temp, span(0.20f, 0.34f), ALL_LAND, flat, FOREST);
    addNonRiver(temp, span(0.34f, 0.46f), ALL_LAND, flat, DARK_FOREST);
    addNonRiver(temp, span(0.46f, 2f), ALL_LAND, span(-0.22f, 0.32f), OLD_GROWTH_PINE_TAIGA);
    addNonRiver(temp, span(0.46f, 2f), ALL_LAND, span(0.32f, 2f), SWAMP);
  }

  /**
   * Tier 3: Warm Transition Buffer. Pure Savanna (dry side, H < 0) and Sparse Jungle (wet side, H >= 0)
   * with Lukewarm Oceans, guaranteeing Desert/Badlands and Bamboo Jungle NEVER touch Cool Green OR Snow.
   */
  private void addWarmBuffer(Parameter temp) {
    // Lukewarm Oceans & Sandy Beaches
    add(temp, ALL, DEEP_SEA, ALL, ALL, DEEP_LUKEWARM_OCEAN);
    add(temp, ALL, COAST_SEA, ALL, ALL, LUKEWARM_OCEAN);
    add(temp, ALL, SHORE, ALL, RIVER_W, RIVER);
    addNonRiver(temp, ALL, SHORE, span(-2f, -0.2225f), STONY_SHORE);
    addNonRiver(temp, ALL, SHORE, span(-0.2225f, 2f), BEACH);

    // Liquid Rivers
    add(temp, ALL, ALL_LAND, span(-0.375f, 2f), RIVER_W, RIVER);

    // Dry side (H < 0.00): Savanna Plateau in highlands, Savanna in lowlands
    Parameter dry = span(-2f, H_MID_SPLIT);
    add(temp, dry, ALL_LAND, span(-2f, -0.375f), ALL, SAVANNA_PLATEAU);
    addNonRiver(temp, dry, ALL_LAND, span(-0.375f, -0.22f), SAVANNA_PLATEAU);
    addNonRiver(temp, dry, ALL_LAND, span(-0.22f, 2f), SAVANNA);

    // Wet side (H >= 0.00): Sparse Jungle throughout
    Parameter wet = span(H_MID_SPLIT, 2f);
    add(temp, wet, ALL_LAND, span(-2f, -0.375f), ALL, SPARSE_JUNGLE);
    addNonRiver(temp, wet, ALL_LAND, span(-0.375f, 2f), SPARSE_JUNGLE);
  }

  /**
   * Tier 4: Hot & Tropical Continents. Desert/Badlands on dry side and Bamboo Jungle/Jungle/Mangrove
   * on wet side, separated from EACH OTHER by a wide Savanna + Sparse Jungle humidity corridor!
   */
  private void addHotTropical(Parameter temp) {
    // Warm Oceans & Beaches
    add(temp, ALL, DEEP_SEA, ALL, ALL, DEEP_LUKEWARM_OCEAN);
    add(temp, ALL, COAST_SEA, ALL, ALL, WARM_OCEAN);
    add(temp, ALL, SHORE, ALL, RIVER_W, RIVER);
    addNonRiver(temp, ALL, SHORE, span(-2f, -0.2225f), STONY_SHORE);
    addNonRiver(temp, ALL, SHORE, span(-0.2225f, 2f), BEACH);

    // Liquid Rivers
    add(temp, ALL, ALL_LAND, span(-0.375f, 2f), RIVER_W, RIVER);

    // Arid Core (H < -0.12): Badlands peaks/hills + Desert flatlands (NEVER snowy!)
    Parameter arid = span(-2f, H_DRY_END);
    add(temp, arid, ALL_LAND, span(-2f, -0.375f), ALL, BADLANDS);
    addNonRiver(temp, arid, ALL_LAND, span(-0.375f, -0.22f), WOODED_BADLANDS);
    addNonRiver(temp, arid, ALL_LAND, span(-0.22f, 2f), DESERT);

    // Semi-Arid Corridor (-0.12 .. 0.00): Savanna separating Desert from Tropical Jungle
    Parameter semiArid = span(H_DRY_END, H_MID_SPLIT);
    add(temp, semiArid, ALL_LAND, span(-2f, -0.375f), ALL, SAVANNA_PLATEAU);
    addNonRiver(temp, semiArid, ALL_LAND, span(-0.375f, -0.22f), SAVANNA_PLATEAU);
    addNonRiver(temp, semiArid, ALL_LAND, span(-0.22f, 2f), SAVANNA);

    // Tropical Edge Corridor (0.00 .. +0.12): Sparse Jungle separating Savanna from Bamboo Jungle
    Parameter tropEdge = span(H_MID_SPLIT, H_WET_START);
    add(temp, tropEdge, ALL_LAND, span(-2f, -0.375f), ALL, SPARSE_JUNGLE);
    addNonRiver(temp, tropEdge, ALL_LAND, span(-0.375f, 2f), SPARSE_JUNGLE);

    // Humid Tropical Core (H >= +0.12): Bamboo Jungle, Jungle, Mangrove Swamp
    Parameter bambooH = span(H_WET_START, 0.32f);
    add(temp, bambooH, ALL_LAND, span(-2f, -0.375f), ALL, BAMBOO_JUNGLE);
    addNonRiver(temp, bambooH, ALL_LAND, span(-0.375f, 2f), BAMBOO_JUNGLE);

    Parameter jungleH = span(0.32f, 0.48f);
    add(temp, jungleH, ALL_LAND, span(-2f, -0.375f), ALL, JUNGLE);
    addNonRiver(temp, jungleH, ALL_LAND, span(-0.375f, 2f), JUNGLE);

    Parameter mangroveH = span(0.48f, 2f);
    add(temp, mangroveH, ALL_LAND, span(-2f, -0.375f), ALL, JUNGLE);
    addNonRiver(temp, mangroveH, ALL_LAND, span(-0.375f, 0.18f), JUNGLE);
    addNonRiver(temp, mangroveH, ALL_LAND, span(0.18f, 2f), MANGROVE_SWAMP);
  }
}
