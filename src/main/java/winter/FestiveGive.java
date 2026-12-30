package winter;

import static net.minecraft.commands.Commands.*;
import static net.minecraft.commands.arguments.IntegerArgument.*;
import static winter.Winter.*;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.List;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

final class FestiveGive {
  private FestiveGive() {}

  // Scenery placeholders are not inventory items. Keep the gift variants as actual parcels.
  static final List<String> SINGLE = List.of(
      "guide_book", "cocoa", "gingerbread", "pudding", "mandarin", "candy",
      "red", "blue", "green", "gold", "return_snowglobe", "thor_horn",
      "bifrost_shard", "gleipnir_sack", "heimdall_lantern", "hraesvelgr_rune",
      "mimir_vessel", "fimbulvetr_astrolabe");

  static ItemStack create(String key) {
    if (key.equals("guide_book")) return FestiveBook.createBookStack();
    if (key.startsWith("present_")) {
      return new Parcel("Санта", "", "С праздником!", 0L,
          List.of(new ItemStack(items.get("gingerbread"), 2)), key.substring(8)).wrap();
    }
    return new ItemStack(items.get(key));
  }

  private static int send(CommandSourceStack src, ServerPlayer player, String key, int count) {
    var sample = create(key);
    for (int left = count; left > 0; ) {
      int n = Math.min(left, sample.getMaxStackSize());
      give(player, sample.copyWithCount(n));
      left -= n;
    }
    src.sendSuccess(() -> NordicItem.line("❄ " + player.getGameProfile().name()
        + " получил " + key + " × " + count, 0x9DEBFF), true);
    return count;
  }

  private static LiteralArgumentBuilder<CommandSourceStack> entry(String key) {
    return literal(key)
        .executes(c -> send(c.getSource(), c.getSource().getPlayerOrException(), key, 1))
        .then(argument("count", integer(1, 64))
            .executes(c -> send(c.getSource(), c.getSource().getPlayerOrException(), key,
                getInteger(c, "count")))
            .then(argument("player", EntityArgument.player())
                .executes(c -> send(c.getSource(), EntityArgument.getPlayer(c, "player"), key,
                    getInteger(c, "count")))));
  }

  static LiteralArgumentBuilder<CommandSourceStack> all(String name) {
    return literal(name).requires(hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
        .executes(c -> giveAllItems(c.getSource(), c.getSource().getPlayerOrException()))
        .then(argument("player", EntityArgument.player())
            .executes(c -> giveAllItems(c.getSource(), EntityArgument.getPlayer(c, "player"))));
  }

  static LiteralArgumentBuilder<CommandSourceStack> command() {
    var root = literal("give").requires(hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
        .then(all("all"));
    for (String id : SINGLE) root.then(entry(id));
    for (String color : HolidayLoot.WRAPS) root.then(entry("present_" + color));
    return root;
  }
}
