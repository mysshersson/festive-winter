package winter;

import static net.minecraft.commands.Commands.*;
import static winter.Winter.*;

import com.google.gson.GsonBuilder;
import com.mojang.brigadier.arguments.*;
import com.mojang.serialization.*;
import eu.pb4.polymer.core.api.item.SimplePolymerItem;
import eu.pb4.polymer.core.api.other.PolymerComponent;
import eu.pb4.polymer.resourcepack.api.PolymerResourcePackUtils;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.saveddata.*;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.predicates.*;

interface ModModule {
  void install();
}

class ModuleManager {
  final Map<String, ModModule> modules = new LinkedHashMap<>();

  void start() {
    modules.put("winter_world", Activities::weather);
    modules.put("gifts", Gifts::install);
    modules.put("secret_santa", Santa::install);
    modules.put("decor", Scenery::install);
    modules.put("festive_food", Activities::food);

    modules.forEach(
        (name, m) -> {
          if (enabled(name)) m.install();
        });
  }
}

class PerformanceGuard {
  enum Mode {
    NORMAL,
    REDUCED,
    MINIMAL
  }

  static Mode mode = Mode.NORMAL;

  static Mode classify(double ms) {
    return ms > 40 ? Mode.MINIMAL : ms >= 30 ? Mode.REDUCED : Mode.NORMAL;
  }

  static boolean allow(int n) {
    return mode == Mode.NORMAL || mode == Mode.REDUCED && (n & 1) == 0;
  }
}

public class Winter implements net.fabricmc.api.ModInitializer {
  static final String NS = "festive_winter";

  static class Flag {
    boolean enabled = true;
  }

  static class Calendar {
    boolean enabled = false;
    long startEpochSec = 0, endEpochSec = 4102444800L;
  }

  static class Config {
    Map<String, Flag> modules = new TreeMap<>();
    Calendar calendar = new Calendar();
    boolean winter_generation = true;
    int max_snow_layers = 2;
    int cabin_one_in = 260, candy_one_in = 24;
    int sleigh_one_in = 180, gingerbread_one_in = 64, viking_one_in = 48;
    boolean village_decor = true;
    boolean announce_hanging_jackpot = true;
    long deadline = 1798761600L;
    String fallback = "festive_winter:default_santa_loot";
  }

  static Config cfg;
  static volatile boolean season;
  static final Map<String, Item> items = new LinkedHashMap<>();
  static DataComponentType<Parcel> parcel;

  static Identifier id(String path) {
    return Identifier.fromNamespaceAndPath(NS, path);
  }

  static long now() {
    return Instant.now().getEpochSecond();
  }

  static boolean enabled(String k) {
    return cfg != null && cfg.modules.containsKey(k) && cfg.modules.get(k).enabled;
  }

  public static boolean on(String k) {
    return season && enabled(k);
  }

  public static int limit() {
    return cfg.max_snow_layers;
  }

  public static boolean winterGeneration() {
    return enabled("winter_world") && cfg.winter_generation;
  }

  static void calendar() {
    var c = cfg.calendar;
    season = !c.enabled || (now() >= c.startEpochSec && now() < c.endEpochSec);
  }

  static void say(ServerPlayer p, String s) {
    p.sendSystemMessage(Component.literal(s));
  }

  static void give(ServerPlayer p, ItemStack s) {
    if (!p.addItem(s)) Block.popResource(p.level(), p.blockPosition(), s);
  }

  static int giveAllItems(net.minecraft.commands.CommandSourceStack src, ServerPlayer target) {
    List<ItemStack> kit = new ArrayList<>();
    kit.add(FestiveBook.createBookStack());
    for (String key :
        List.of(
            "cocoa",
            "gingerbread",
            "pudding",
            "mandarin",
            "candy",
            "red",
            "blue",
            "green",
            "gold",
            "return_snowglobe",
            "thor_horn")) {
      Item item = items.get(key);
      if (item != null) kit.add(new ItemStack(item));
    }
    // Give all 4 colored 3D gift boxes as real openable/placeable parcels
    for (String color : HolidayLoot.WRAPS) {
      kit.add(
          new Parcel(
                  "Санта",
                  "",
                  "С праздником!",
                  0L,
                  List.of(new ItemStack(items.get("gingerbread"), 2)),
                  color)
              .wrap());
    }
    for (ItemStack stack : kit) {
      give(target, stack);
    }
    int total = kit.size();
    src.sendSuccess(
        () ->
            Component.literal(
                "❄ Выдано " + total + " кастомных предметов Festive Winter игроку "
                    + target.getGameProfile().name()),
        true);
    return total;
  }

  static boolean admin(net.minecraft.commands.CommandSourceStack s) {
    return s.permissions()
        .hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
  }

  static void item(String name, Item base, int seconds, Holder<MobEffect> effect) {
    var key = ResourceKey.create(Registries.ITEM, id(name));
    var props = new Item.Properties().setId(key);
    if (name.equals("gift")) props.stacksTo(1);
    if (seconds >= 0) {
      var consume =
          base == Items.HONEY_BOTTLE ? Consumables.defaultDrink() : Consumables.defaultFood();
      props.food(
          new net.minecraft.world.food.FoodProperties.Builder()
              .nutrition(4)
              .saturationModifier(.4f)
              .alwaysEdible()
              .build(),
          consume.consumeSeconds(name.equals("gingerbread") ? .65f : 1.6f).build());
    }
    items.put(
        name,
        Registry.register(
            BuiltInRegistries.ITEM,
            key,
            new SimplePolymerItem(props, base, true) {
              @Override
              public void modifyBasePolymerItemStack(
                  ItemStack out,
                  ItemStack stack,
                  net.fabricmc.fabric.api.networking.v1.context.PacketContext ctx,
                  HolderLookup.Provider lookup) {
                FestiveBook.applyItemStyling(name, out);
                if (name.equals("gift")) {
                  var p = stack.get(parcel);
                  if (p != null && HolidayLoot.WRAPS.contains(p.color())) {
                    out.set(DataComponents.ITEM_MODEL, id("present_" + p.color()));
                  }
                }
              }

              @Override
              public InteractionResult use(
                  Level l, net.minecraft.world.entity.player.Player p, InteractionHand hand) {
                if (seconds >= 0 && !on("festive_food")) return InteractionResult.FAIL;
                return super.use(l, p, hand);
              }

              @Override
              public ItemStack finishUsingItem(ItemStack stack, Level l, LivingEntity e) {
                if (!on("festive_food")) return stack;
                if (base == Items.HONEY_BOTTLE) {
                  e.setTicksFrozen(0);
                  e.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 300));
                }
                if (effect != null) e.addEffect(new MobEffectInstance(effect, seconds * 20));
                return super.finishUsingItem(stack, l, e);
              }
            }));
  }

  public void onInitialize() {
    var mm = new ModuleManager();
    var file =
        net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve(NS + ".json");
    var gson = new GsonBuilder().setPrettyPrinting().create();
    try {
      cfg = Files.exists(file) ? gson.fromJson(Files.readString(file), Config.class) : new Config();
      for (String k : List.of("winter_world", "gifts", "secret_santa", "festive_food", "decor"))
        cfg.modules.putIfAbsent(k, new Flag());
      if (!Files.exists(file))
        java.util.concurrent.CompletableFuture.runAsync(
            () -> {
              try {
                Files.writeString(file, gson.toJson(cfg), StandardOpenOption.CREATE_NEW);
              } catch (Exception ex) {
                ex.printStackTrace();
              }
            });
    } catch (Exception ex) {
      throw new IllegalStateException("festive_winter.json", ex);
    }
    calendar();
    PolymerResourcePackUtils.addModAssets(NS);
    PolymerResourcePackUtils.markAsRequired();
    parcel =
        Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            id("parcel"),
            DataComponentType.<Parcel>builder().persistent(Parcel.CODEC).build());
    PolymerComponent.registerDataComponent(parcel);
    Registry.register(BuiltInRegistries.LOOT_CONDITION_TYPE, id("active"), Active.CODEC);
    for (String n :
        List.of("red", "green", "blue", "gold", "cabin", "tree", "cane", "gift", "pudding"))
      item(n, Items.PAPER, -1, null);
    item("mandarin", Items.APPLE, 0, null);
    item("cocoa", Items.HONEY_BOTTLE, 15, MobEffects.REGENERATION);
    item("gingerbread", Items.COOKIE, 10, MobEffects.SPEED);
    item("candy", Items.COOKIE, 30, MobEffects.HASTE);
    ThorHorn.register();
    NordicItem.register();
    FimbulvetrManager.install();
    ReturnGlobe.register();
    SnowStrider.register();
    FestiveBook.register();

    net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditions.register(GiftRecipes.TYPE);
    net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditions.register(FoodRecipes.TYPE);
    Table.register();
    mm.start();
    if (mm.modules.keySet().stream().noneMatch(Winter::enabled)) return;
    ServerTickEvents.END_SERVER_TICK.register(
        s -> {
          int t = s.getTickCount();
          if (t % 100 == 0)
            PerformanceGuard.mode = PerformanceGuard.classify(s.getAverageTickTimeNanos() / 1e6);
          if (cfg.calendar.enabled && t % 1200 == 0) calendar();
        });
    CommandRegistrationCallback.EVENT.register(
        (d, r, e) -> {
          d.register(
              literal("festive")
                  .then(
                      literal("recipes")
                          .executes(
                              c -> {
                                if (c.getSource().getEntity() instanceof ServerPlayer sp) {
                                  FestiveBook.openGui(sp);
                                } else {
                                  c.getSource()
                                      .sendSuccess(
                                          () -> Component.literal("Festive Winter recipes: cocoa, gingerbread, pudding, red/blue/green/gold, guide_book, " + String.join(", ", NordicPages.RECIPES)),
                                          false);
                                }
                                return 1;
                              }))
                  .then(
                      literal("book")
                          .executes(
                              c -> {
                                var sp = c.getSource().getPlayerOrException();
                                var book = FestiveBook.createBookStack();
                                var bookName = book.getHoverName().copy();
                                give(sp, book);
                                c.getSource()
                                    .sendSuccess(
                                        () -> Component.literal("❄ Получена ").append(bookName),
                                        false);
                                return 1;
                              }))
                  .then(
                      literal("give")
                          .requires(
                              hasPermission(
                                  net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
                          .then(
                              literal("all")
                                  .executes(
                                      c ->
                                          giveAllItems(
                                              c.getSource(),
                                              c.getSource().getPlayerOrException()))
                                  .then(
                                      argument(
                                              "player",
                                              net.minecraft.commands.arguments.EntityArgument
                                                  .player())
                                          .executes(
                                              c ->
                                                  giveAllItems(
                                                      c.getSource(),
                                                      net.minecraft.commands.arguments.EntityArgument
                                                          .getPlayer(c, "player"))))))
                  .then(
                      literal("giveall")
                          .requires(
                              hasPermission(
                                  net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
                          .executes(
                              c ->
                                  giveAllItems(
                                      c.getSource(), c.getSource().getPlayerOrException()))
                          .then(
                              argument(
                                      "player",
                                      net.minecraft.commands.arguments.EntityArgument.player())
                                  .executes(
                                      c ->
                                          giveAllItems(
                                              c.getSource(),
                                              net.minecraft.commands.arguments.EntityArgument
                                                  .getPlayer(c, "player")))))
                  .then(
                      literal("locate")
                          .requires(
                              hasPermission(
                                  net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
                          .executes(c -> Scenery.locateCommand(c.getSource(), "cabin"))
                          .then(
                              literal("cabin")
                                  .executes(c -> Scenery.locateCommand(c.getSource(), "cabin")))
                          .then(
                              literal("sleigh").executes(c -> Scenery.locateCommand(c.getSource(), "sleigh")))
                        .then(                              literal("gingerbread").executes(c -> Scenery.locateCommand(c.getSource(), "gingerbread")))
                        .then(                              literal("viking").executes(c -> Scenery.locateCommand(c.getSource(), "viking")))
                        .then(                              literal("cane")
                                  .executes(c -> Scenery.locateCommand(c.getSource(), "cane")))));
          d.register(
              literal("locate")
                  .requires(
                      hasPermission(
                          net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
                  .then(
                      literal("structure")
                          .then(
                              literal("festive")
                                  .executes(c -> Scenery.locateCommand(c.getSource(), "cabin"))
                                  .then(
                                      literal("cabin")
                                          .executes(
                                              c -> Scenery.locateCommand(c.getSource(), "cabin")))
                                  .then(
                                      literal("sleigh").executes(c -> Scenery.locateCommand(c.getSource(), "sleigh")))
                                .then(                                      literal("gingerbread").executes(c -> Scenery.locateCommand(c.getSource(), "gingerbread")))
                                .then(                                      literal("viking").executes(c -> Scenery.locateCommand(c.getSource(), "viking")))
                                .then(                                      literal("cane")
                                          .executes(
                                              c -> Scenery.locateCommand(c.getSource(), "cane"))))));
          for (boolean value : List.of(true, false))
            d.register(
                literal("festive")
                    .then(
                        literal(value ? "on" : "off")
                            .requires(
                                hasPermission(
                                    new net.minecraft.server.permissions.PermissionCheck.Require(
                                        net.minecraft.server.permissions.Permissions
                                            .COMMANDS_GAMEMASTER)))
                            .executes(
                                c -> {
                                  if (cfg.calendar.enabled) return 0;
                                  season = value;
                                  c.getSource()
                                      .sendSuccess(
                                          () -> Component.literal("Festive = " + value), true);
                                  return 1;
                                })));
        });
  }
}

record Active(String module) implements LootItemCondition {
  static final MapCodec<Active> CODEC =
      Codec.STRING.fieldOf("module").xmap(Active::new, Active::module);

  public MapCodec<Active> codec() {
    return CODEC;
  }

  public void validate(ValidationContext ctx) {}

  public Boolean constantValue(ConstantConditionEvaluationContext c) {
    return null;
  }

  public boolean test(LootContext c) {
    return on(module);
  }
}


