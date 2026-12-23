package winter;

import static net.minecraft.commands.Commands.*;
import static winter.Winter.*;

import com.mojang.brigadier.arguments.*;
import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import eu.pb4.sgui.api.elements.GuiElementBuilder;
import eu.pb4.sgui.api.gui.SimpleGui;
import java.time.*;
import java.util.*;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.saveddata.*;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.predicates.*;

record Parcel(String from, String to, String note, long unlock, List<ItemStack> contents, String color) {
  Parcel(String from,String to,String note,long unlock,List<ItemStack> contents){
    this(from,to,note,unlock,contents,"");
  }
  static final Codec<Parcel> CODEC =
      RecordCodecBuilder.create(
          i ->
              i.group(
                      Codec.STRING.fieldOf("from").forGetter(Parcel::from),
                      Codec.STRING.fieldOf("to").forGetter(Parcel::to),
                      Codec.STRING.fieldOf("note").forGetter(Parcel::note),
                      Codec.LONG.fieldOf("unlock").forGetter(Parcel::unlock),
                      ItemStack.CODEC.listOf(1, 3).fieldOf("contents").forGetter(Parcel::contents),Codec.STRING.optionalFieldOf("color","").forGetter(Parcel::color))
                  .apply(i, Parcel::new));

  static final String PUBLIC = "festive_winter:everyone";

  boolean allows(String uuid, long time) {
    return (to.isEmpty() || PUBLIC.equals(to) || to.equals(uuid)) && time >= unlock;
  }

  ItemStack wrap() {
    var s = new ItemStack(items.get("gift"));
    s.set(parcel, this);
    var lines = new ArrayList<Component>();
    lines.add(Component.literal("От " + from));
    if(!color.isEmpty()) {
      int rgb = switch(color){case "red"->0xFF6060;case "green"->0x69DB7C;case "blue"->0x74C0FC; default->0xFFD43B;};
      var label=switch(color){case "red"->"Алая";case "green"->"Еловая";case "blue"->"Лазурная"; default->"Золотая";};
      s.set(DataComponents.CUSTOM_NAME,Component.literal("🎁 Подарок").withColor(rgb));
      lines.add(Component.literal(label+" обёртка").withColor(rgb));
    }
    if (to.isEmpty() || PUBLIC.equals(to)) lines.add(Component.literal("Для первого нашедшего"));
    if (unlock > 0) lines.add(Component.literal("Открытие " + Instant.ofEpochSecond(unlock)));
    s.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(lines));
    return s;
  }

  boolean open(ServerPlayer p, BlockPos pos, Runnable remove) {
    if (!allows(p.getStringUUID(), now())) {
      say(p, "Проверьте адресата и дату открытия.");
      return false;
    }
    remove.run();
    deliver(p,pos);
    return true;
  }

  void deliver(ServerPlayer p,BlockPos pos){
    say(p, "От " + from + " — " + note);
    contents.forEach(s -> Block.popResource(p.level(), pos, s.copy()));
    p.level().playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1, 1);
    if (PerformanceGuard.allow(p.tickCount))
      p.level()
          .sendParticles(
              ParticleTypes.FIREWORK,
              pos.getX() + .5,
              pos.getY() + .6,
              pos.getZ() + .5,
              8,
              .2,
              .2,
              .2,
              .03);
  }
}

class Gifts {
  static void santaBox(ServerLevel l, BlockPos p, long seed,HolidayLoot.Pool pool) {
    if (!on("gifts")) return;
    p=Table.landing(l,p);
    if(p==null) return;
    var ledger = Ledger.get(l);
    var key = Table.key(l,p);
    if (ledger.boxes.containsKey(key)) return;
    var present = new HolidayLoot(l,new Random(Scenery.mix(seed))).present(pool);
    if (l.setBlock(p,Table.box.wrapped(present.color()),Block.UPDATE_CLIENTS)) {
      ledger.boxes.put(key,present);
      ledger.setDirty();
    }
  }

  static Parcel consume(ItemStack held, String uuid, long time) {
    if (held.isEmpty() || !held.is(items.get("gift"))) return null;
    var b=held.get(parcel);
    if(b==null || !b.allows(uuid,time)) return null;
    held.shrink(1);
    return b;
  }

  static void install() {
    Hanging.install();
    Table.placement("gifts", "gift", Table.box);
    CommandRegistrationCallback.EVENT.register(
        (d, r, e) ->
            d.register(
                literal("festive")
                    .then(
                        literal("open")
                            .executes(
                                c -> {
                                  var p = c.getSource().getPlayerOrException();
                                  if (!on("gifts") || p.isSpectator()) return 0;
                                  var held = p.getMainHandItem();
                                  var b=consume(held,p.getStringUUID(),now());
                                  if(b==null) {
                                    say(p,"Возьмите подарок и проверьте адресата и дату открытия.");
                                    return 0;
                                  }
                                  b.deliver(p,p.blockPosition());
                                  return 1;
                                }))));
    CommandRegistrationCallback.EVENT.register(
        (d, r, e) ->
            d.register(
                literal("festive")
                    .then(
                        literal("wrap")
                            .then(
                                argument(
                                        "player",
                                        net.minecraft.commands.arguments.EntityArgument.player())
                                    .executes(
                                        c -> {
                                          var p = c.getSource().getPlayerOrException();
                                          var target =
                                              net.minecraft.commands.arguments.EntityArgument
                                                  .getPlayer(c, "player");
                                          return menu(p, target.getStringUUID(), 0L, "С праздником!");
                                        })
                                    .then(
                                        argument(
                                                "note",
                                                net.minecraft.commands.arguments.StringArgument
                                                    .greedyString())
                                            .executes(
                                                c -> {
                                                  var p = c.getSource().getPlayerOrException();
                                                  var target =
                                                      net.minecraft.commands.arguments.EntityArgument
                                                          .getPlayer(c, "player");
                                                  var raw =
                                                      net.minecraft.commands.arguments.StringArgument
                                                          .getString(c, "note")
                                                          .trim();
                                                  long unlock = 0L;
                                                  String note = raw.isEmpty() ? "С праздником!" : raw;
                                                  int sp = raw.indexOf(' ');
                                                  if (sp > 0) {
                                                    String first = raw.substring(0, sp);
                                                    try {
                                                      long parsed = Long.parseLong(first);
                                                      if (parsed >= 0 && parsed <= 253402300799L) {
                                                        unlock = parsed;
                                                        note = raw.substring(sp + 1).trim();
                                                        if (note.isEmpty()) note = "С праздником!";
                                                      }
                                                    } catch (NumberFormatException ignored) {
                                                    }
                                                  }
                                                  return menu(
                                                      p, target.getStringUUID(), unlock, note);
                                                }))))));
  }

  static int menu(ServerPlayer p, String target, long unlock, String note) {
    if (unlock > 253402300799L || !on("gifts") || note.length() > 96 || p.isSpectator()) return 0;
    var gui = new SimpleGui(net.minecraft.world.inventory.MenuType.GENERIC_9x1, p, false);
    gui.setTitle(Component.literal("Бумага в левой руке"));
    for (int n = 1; n <= 3; n++) {
      int count = n;
      gui.setSlot(
          n * 2,
          new GuiElementBuilder(Items.CHEST)
              .setCount(n)
              .setName(Component.literal("Упаковать первые " + n + " сл. панели"))
              .setCallback(
                  (a, b, c, g) -> {
                    if (!on("gifts") || !p.isAlive() || p.isSpectator()) return;
                    var paper = p.getOffhandItem();
                    String paperColor =
                        List.of("red", "green", "blue", "gold").stream()
                            .filter(k -> items.get(k) == paper.getItem())
                            .findFirst()
                            .orElse(null);
                    if (paperColor == null) {
                      say(p, "Нужна обёрточная бумага.");
                      return;
                    }
                    List<ItemStack> list = new ArrayList<>();
                    for (int j = 0; j < count; j++) {
                      var s = p.getInventory().getItem(j);
                      if (s.isEmpty()
                          || s.getItem() == items.get("gift")
                          || s.has(DataComponents.CONTAINER)
                          || s.has(DataComponents.BUNDLE_CONTENTS)) {
                        say(p, "Проверьте слоты. Контейнеры запрещены.");
                        return;
                      }
                      list.add(s.copy());
                    }
                    var out =
                        new Parcel(
                                p.getGameProfile().name(), target, note, unlock, list, paperColor)
                            .wrap();
                    gui.close();
                    paper.shrink(1);
                    for (int j = 0; j < count; j++) p.getInventory().setItem(j, ItemStack.EMPTY);
                    give(p, out);
                  }));
    }
    gui.open();
    return 1;
  }
}

class Ledger extends SavedData {
  final Map<String, String> names, wishes, pairs;
  final Map<String, Parcel> mail, boxes;
  final Map<String, Integer> plates;
  final Set<String> claimed;
  static final Codec<Map<String, String>> STR = Codec.unboundedMap(Codec.STRING, Codec.STRING);
  static final Codec<Map<String, Parcel>> BOX = Codec.unboundedMap(Codec.STRING, Parcel.CODEC);
  static final Codec<Ledger> CODEC =
      RecordCodecBuilder.create(
          i ->
              i.group(
                      STR.fieldOf("names").forGetter(s -> s.names),
                          STR.fieldOf("wishes").forGetter(s -> s.wishes),
                      STR.fieldOf("pairs").forGetter(s -> s.pairs),
                          BOX.fieldOf("mail").forGetter(s -> s.mail),
                      BOX.fieldOf("boxes").forGetter(s -> s.boxes),
                          Codec.unboundedMap(Codec.STRING, Codec.INT)
                              .fieldOf("plates")
                              .forGetter(s -> s.plates),
                      Codec.STRING.listOf().optionalFieldOf("claimed", List.of())
                          .forGetter(s -> List.copyOf(s.claimed)))
                  .apply(i, Ledger::new));

  Ledger(
      Map<String, String> n,
      Map<String, String> w,
      Map<String, String> p,
      Map<String, Parcel> m,
      Map<String, Parcel> b,
      Map<String, Integer> f, List<String> claims) {
    names = new HashMap<>(n);
    claimed = new HashSet<>(claims);
    wishes = new HashMap<>();
    w.forEach((key, value) -> {
      if (key.startsWith("claimed/")) claimed.add(key.substring("claimed/".length()));
      else wishes.put(key, value);
    });
    if (wishes.size() != w.size()) setDirty();
    pairs = new HashMap<>(p);
    mail = new HashMap<>(m);
    boxes = new HashMap<>(b);
    plates = new HashMap<>(f);
  }

  static final SavedDataType<Ledger> TYPE =
      new SavedDataType<>(
          id("ledger"),
          () -> new Ledger(Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), List.of()),
          CODEC,
          null);

  static Ledger get(ServerLevel l) {
    return l.getServer().overworld().getDataStorage().computeIfAbsent(TYPE);
  }
}

class Santa {
  static void install() {
    CommandRegistrationCallback.EVENT.register(
        (d, r, e) -> {
          var root = literal("santa");
          for (String op : List.of("join", "draw", "who", "submit", "claim", "wish", "wrap")) {
            var node = literal(op);
            if (op.equals("draw"))
              node.requires(
                  hasPermission(
                      new net.minecraft.server.permissions.PermissionCheck.Require(
                          net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)));
            if (op.equals("wish") || op.equals("wrap"))
              node.then(
                  argument("text", net.minecraft.commands.arguments.StringArgument.greedyString())
                      .executes(
                          c ->
                              run(
                                  c.getSource().getPlayerOrException(),
                                  op,
                                  net.minecraft.commands.arguments.StringArgument.getString(
                                      c, "text"))));
            else node.executes(c -> run(c.getSource().getPlayerOrException(), op, ""));
            root.then(node);
          }
          d.register(root);
        });
  }

  static int run(ServerPlayer p, String op, String text) {
    if (!on("secret_santa") || p.isSpectator() || text.length() > 96) return 0;
    var s = Ledger.get(p.level());
    String u = p.getStringUUID(), v = s.pairs.get(u);
    boolean late = now() >= cfg.deadline;
    switch (op) {
      case "join" -> {
        if (late || !s.pairs.isEmpty()) return 0;
        s.names.put(u, p.getGameProfile().name());
      }
      case "wish" -> {
        if (late || !s.names.containsKey(u)) return 0;
        s.wishes.put(u, text);
      }
      case "draw" -> {
        if (late || s.names.size() < 2 || !s.pairs.isEmpty()) return 0;
        s.pairs.putAll(Draw.pairs(s.names.keySet()));
      }
      case "who" -> {
        if (v == null) return 0;
        say(p, s.names.get(v) + " — " + s.wishes.getOrDefault(v, ""));
        return 1;
      }
      case "wrap" -> {
        if (v == null || late || !on("gifts")) return 0;
        return Gifts.menu(p, v, cfg.deadline, text);
      }
      case "submit" -> {
        var held = p.getMainHandItem();
        var box = held.get(parcel);
        if (!on("gifts")
            || late
            || box == null
            || !box.to().equals(v)
            || box.unlock() > cfg.deadline
            || s.mail.containsKey(v)) return 0;
        s.mail.put(
            v, new Parcel("Тайный Санта", v, box.note(), cfg.deadline, box.contents(), box.color()));
        held.shrink(1);
      }
      case "claim" -> {
        if (!late || v == null || s.claimed.contains(u) || !on("gifts")) return 0;
        var box = s.mail.get(u);
        if (box == null && (cfg.fallback.equals("minecraft:chests/simple_dungeon") ||
            cfg.fallback.equals("festive_winter:default_santa_loot"))) {
          box = new HolidayLoot(p.level(),new Random()).present(HolidayLoot.Pool.RESERVE);
        }
        if (box == null) {
          var key = ResourceKey.create(Registries.LOOT_TABLE, Identifier.parse(cfg.fallback));
          var loot = p.level().getServer().reloadableRegistries().getLootTable(key);
          var params =
              new LootParams.Builder(p.level())
                  .withParameter(
                      net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN,
                      p.position())
                  .create(
                      net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.CHEST);
          var list =
              loot.getRandomItems(params).stream().filter(a -> !a.isEmpty()).limit(3).toList();
          box =
              new Parcel(
                  "Санта",
                  u,
                  "С праздником!",
                  0,
                  list.isEmpty() ? List.of(new ItemStack(Items.DIAMOND)) : list);
        }
        s.claimed.add(u);
        s.mail.remove(u);
        s.setDirty();
        give(p, box.wrap());
      }
    }
    s.setDirty();
    say(p, "Готово");
    return 1;
  }
}
