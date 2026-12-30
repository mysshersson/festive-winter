package winter;

import static winter.Winter.*;

import eu.pb4.polymer.core.api.item.SimplePolymerItem;
import eu.pb4.sgui.api.elements.GuiElement;
import eu.pb4.sgui.api.elements.GuiElementBuilder;
import eu.pb4.sgui.api.gui.SimpleGui;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;

final class FestiveBook {
  static Item guideBook;

  static void register() {
    var key = ResourceKey.create(Registries.ITEM, id("guide_book"));
    var props = new Item.Properties().setId(key).stacksTo(1);
    guideBook =
        Registry.register(
            BuiltInRegistries.ITEM,
            key,
            new SimplePolymerItem(props, Items.BOOK, true) {
              @Override
              public void modifyBasePolymerItemStack(
                  ItemStack out, ItemStack stack, PacketContext ctx, HolderLookup.Provider lookup) {
                if (!out.has(DataComponents.CUSTOM_NAME)) {
                  applyBookPresentation(out);
                }
              }

              @Override
              public InteractionResult use(Level l, Player p, InteractionHand hand) {
                if (!l.isClientSide() && p instanceof ServerPlayer sp) {
                  l.playSound(
                      null, sp.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.9f, 1.05f);
                  openGui(sp);
                }
                return InteractionResult.SUCCESS;
              }
            });
    items.put("guide_book", guideBook);
    net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.JOIN.register(NordicPages::unlock);
  }

  static ItemStack createBookStack() {
    var stack = new ItemStack(guideBook);
    applyBookPresentation(stack);
    return stack;
  }

  static void applyBookPresentation(ItemStack stack) {
    stack.set(
        DataComponents.CUSTOM_NAME,
        Component.literal("❄ Зимняя книга праздников")
            .withStyle(s -> s.withItalic(false).withBold(true).withColor(TextColor.fromRgb(0x74C0FC))));
    stack.set(
        DataComponents.LORE,
        new ItemLore(
            List.of(
                Component.literal("Рецепты, Тайный Санта и буря Фимбульветра")
                    .withStyle(s -> s.withItalic(false).withColor(TextColor.fromRgb(0xB8D8F8))),
                Component.empty(),
                Component.literal("▸ ПКМ — открыть справочник")
                    .withStyle(s -> s.withItalic(false).withColor(ChatFormatting.YELLOW)))));
  }

  static void applyItemStyling(String name, ItemStack out) {
    if (!out.has(DataComponents.CUSTOM_NAME)) {
      Component styledName =
          switch (name) {
            case "red" -> styled("🎀 Алая обёрточная бумага", 0xFF6B6B, false);
            case "blue" -> styled("🎀 Лазурная обёрточная бумага", 0x74C0FC, false);
            case "green" -> styled("🎀 Еловая обёрточная бумага", 0x69DB7C, false);
            case "gold" -> styled("🎀 Золотая обёрточная бумага", 0xFFD43B, false);
            case "gift" -> styled("🎁 Праздничный подарок", 0xFF8787, true);
            case "mandarin" -> styled("🍊 Мандарин", 0xFFA94D, false);
            case "cocoa" -> styled("☕ Горячее какао", 0xD99B66, true);
            case "gingerbread" -> styled("🍪 Имбирный человечек", 0xE6A96E, false);
            case "candy" -> styled("🍬 Карамельная трость", 0xFF8787, false);
            case "pudding" -> styled("🍰 Праздничный пудинг", 0xF5C278, true);
            default -> null;
          };
      if (styledName != null) {
        out.set(DataComponents.CUSTOM_NAME, styledName);
      }
    }

    if (!out.has(DataComponents.LORE)) {
      List<Component> lore =
          switch (name) {
            case "red", "blue", "green", "gold" ->
                List.of(
                    styled("Возьмите в левую руку для упаковки подарка", 0xC9D6E3, false),
                    styled("▸ Команда: /festive wrap <игрок> [подпись]", 0xFFD43B, false));
            case "mandarin" ->
                List.of(
                    styled("Свежий зимний цитрус из еловой листвы", 0xC9D6E3, false),
                    styled("✦ Отлично сочетается с напитками таверны", 0x8CE99A, false));
            case "cocoa" ->
                List.of(
                    styled("🔥 Согревает в стужу (снимает замерзание)", 0xFF922B, false),
                    styled("✦ Огнестойкость (15 сек) • Регенерация (15 сек)", 0xA5D8FF, false));
            case "gingerbread" ->
                List.of(
                    styled("Хрустящая пряная выпечка", 0xC9D6E3, false),
                    styled("✦ Скорость I (10 сек)", 0xA5D8FF, false));
            case "candy" ->
                List.of(
                    styled("Сладкая мятная трость", 0xC9D6E3, false),
                    styled("✦ Спешка I (30 сек)", 0xA5D8FF, false));
            case "pudding" ->
                List.of(
                    styled("Ставится на блок как праздничное блюдо", 0xC9D6E3, false),
                    styled("✦ 8 сытных порций для компании", 0xFFD43B, false));
            default -> List.of();
          };
      if (!lore.isEmpty()) {
        out.set(DataComponents.LORE, new ItemLore(lore));
      }
    }
  }

  private static Component styled(String text, int rgb, boolean bold) {
    return Component.literal(text)
        .withStyle(s -> s.withItalic(false).withBold(bold).withColor(TextColor.fromRgb(rgb)));
  }

  static void openGui(ServerPlayer player) {
    SimpleGui gui = new SimpleGui(MenuType.GENERIC_9x5, player, false);
    gui.setTitle(
        Component.literal("❄ Зимняя книга праздников")
            .withStyle(s -> s.withColor(TextColor.fromRgb(0x1B3A6B))));

    GuiElement bluePane =
        new GuiElementBuilder(Identifier.withDefaultNamespace("light_blue_stained_glass_pane"))
            .setName(Component.empty())
            .build();
    GuiElement whitePane =
        new GuiElementBuilder(Identifier.withDefaultNamespace("white_stained_glass_pane"))
            .setName(Component.empty())
            .build();

    for (int slot = 0; slot < 45; slot++) {
      int r = slot / 9;
      int c = slot % 9;
      if (r == 0 || r == 4 || c == 0 || c == 8) {
        boolean corner = (r == 0 || r == 4) && (c == 0 || c == 8);
        gui.setSlot(slot, corner ? whitePane : bluePane);
      }
    }

    // Top-center: Winter Season Overview
    gui.setSlot(
        4,
        new GuiElementBuilder(Items.SNOWBALL)
            .setName(styled("❄ Зимний сезон Festive Winter", 0x74C0FC, true))
            .addLoreLine(styled("• Ищи Санту среди льдов, пряничный дом на склоне.", 0xC9D6E3, false))
            .addLoreLine(styled("• Лонгхаусы стоят на льду озёр и скалистых берегах.", 0xC9D6E3, false))
            .addLoreLine(styled("• В сундуке ярла можно найти Рог Тора.", 0xFFD43B, false))
          .addLoreLine(styled("• Подарки в санях и у Санты может открыть любой.", 0xC9D6E3, false))
            .addLoreLine(styled("• В зимних деревнях стоят настоящие нарядные ёлки.", 0xC9D6E3, false))
            .addLoreLine(styled("• ПКМ по гигантской трости из бетона даёт леденец.", 0xFFD43B, false))
            .build());

    // Row 2: Festive Food & Treats
    gui.setSlot(
        10,
        card(
            "cocoa",
            "☕ Горячее какао",
            0xD99B66,
            List.of(
                styled("Крафт (без формы):", 0xFFD43B, false),
                styled(" • Ведро молока + Какао-бобы + Сахар", 0xFFFFFF, false),
                styled("🔥 Согревает • Огнестойкость + Регенерация (15с)", 0xFF922B, false))));

    gui.setSlot(
        11,
        card(
            "gingerbread",
            "🍪 Имбирный человечек",
            0xE6A96E,
            List.of(
                styled("Крафт (без формы):", 0xFFD43B, false),
                styled(" • Пшеница + Сахар + Коричневый гриб", 0xFFFFFF, false),
                styled("✦ Быстрый перекус • Скорость I (10 сек)", 0xA5D8FF, false))));

    gui.setSlot(
        12,
        card(
            "pudding",
            "🍰 Праздничный пудинг",
            0xF5C278,
            List.of(
                styled("Крафт (без формы):", 0xFFD43B, false),
                styled(" • Яйцо + Сладкие ягоды + Сахар + Пшеница + Молоко", 0xFFFFFF, false),
                styled("✦ Поставьте на блок — хватит на 8 порций!", 0x8CE99A, false))));

    gui.setSlot(
        14,
        card(
            "mandarin",
            "🍊 Мандарин",
            0xFFA94D,
            List.of(
                styled("Добыча:", 0xFFD43B, false),
                styled(" • Выпадает из еловой листвы (шанс 5%)", 0xFFFFFF, false),
                styled("✦ Вкусный фрукт и отличная закуска!", 0x8CE99A, false))));

    gui.setSlot(
        15,
        card(
            "candy",
            "🍬 Карамельная трость",
            0xFF8787,
            List.of(
                styled("Крафт (×2, без формы) или добыча:", 0xFFD43B, false),
                styled(" • Сахар + Сладкие ягоды + Красный краситель", 0xFFFFFF, false),
                styled(" • Либо ПКМ по гигантской трости в снегах", 0xC9D6E3, false),
                styled("✦ Спешка I (30 сек)", 0xA5D8FF, false))));

    gui.setSlot(
        16,
        card(
            "return_snowglobe",
            "🔮 Снежный шар возврата",
            0x76FFF4,
            List.of(
                styled("Крафт (верстак 3×3):", 0xFFD43B, false),
                styled(" • Углы: Синий лёд (×4)", 0xFFFFFF, false),
                styled(" • Крест: Око Эндера (×4) • Центр: Эхо-компас", 0xFFFFFF, false),
                styled("✦ Удерживайте ПКМ (3,5с) — домой за 4 Ока Эндера", 0x8CE99A, false))));

    // Row 3: Wrapping Paper, Thor Horn, 3D Gifts, Secret Santa
    gui.setSlot(
        19,
        card(
            "red",
            "🎀 Обёрточная бумага (4 цвета)",
            0xFF6B6B,
            List.of(
                styled("Крафт (×2, без формы):", 0xFFD43B, false),
                styled(" • Бумага + Нить + Краситель (красн/син/зел/жёлт)", 0xFFFFFF, false),
                styled("✦ Держите в левой руке при упаковке подарка.", 0xC9D6E3, false))));

    gui.setSlot(
        20,
        card(
            "blue",
            "🎀 Лазурная бумага",
            0x74C0FC,
            List.of(styled("Бумага + Нить + Синий краситель → ×2", 0xFFFFFF, false))));

    gui.setSlot(
        21,
        card(
            "green",
            "🎀 Еловая бумага",
            0x69DB7C,
            List.of(styled("Бумага + Нить + Зелёный краситель → ×2", 0xFFFFFF, false))));

    gui.setSlot(
        22,
        card(
            "gold",
            "🎀 Золотая бумага",
            0xFFD43B,
            List.of(styled("Бумага + Нить + Жёлтый краситель → ×2", 0xFFFFFF, false))));

    gui.setSlot(
        23,
        card(
            "thor_horn",
            "📯 Рог Тора",
            0xFFD572,
            List.of(
                styled("Добыча:", 0xFFD43B, false),
                styled(" • Редкий трофей в сундуке ярла (лонгхаус викингов)", 0xFFFFFF, false),
                styled("✦ До 9 порций зелий, какао и напитков таверны (+15%)", 0x8CE99A, false))));

    int[] giftPreview = {0};
    Runnable setGiftSlot =
        new Runnable() {
          @Override
          public void run() {
            String color = HolidayLoot.WRAPS.get(giftPreview[0]);
            ItemStack preview = new ItemStack(Items.PAPER);
            preview.set(DataComponents.ITEM_MODEL, id("present_" + color));
            gui.setSlot(
                24,
                new GuiElementBuilder(preview)
                    .setName(styled("🎁 Как упаковать подарок", 0xFF8787, true))
                    .addLoreLine(styled("1. Положите 1–3 предмета в первые слоты хотбара.", 0xC9D6E3, false))
                    .addLoreLine(styled("2. Возьмите обёрточную бумагу в левую руку.", 0xC9D6E3, false))
                    .addLoreLine(styled("3. Введите: /festive wrap <игрок> [подпись]", 0xFFD43B, false))
                    .addLoreLine(styled("4. Подарок можно поставить на блок или /festive open.", 0x8CE99A, false))
                    .addLoreLine(styled("▸ ЛКМ — сменить цвет 3D-подарка (" + color + ")", 0x74C0FC, false))
                    .setCallback(
                        () -> {
                          giftPreview[0] = (giftPreview[0] + 1) % HolidayLoot.WRAPS.size();
                          this.run();
                        })
                    .build());
          }
        };
    setGiftSlot.run();

    gui.setSlot(
        25,
        new GuiElementBuilder(Items.NETHER_STAR)
            .setName(styled("🎅 Тайный Санта (/santa)", 0xFFD43B, true))
            .addLoreLine(styled("• /santa join — участвовать в обмене", 0xFFFFFF, false))
            .addLoreLine(styled("• /santa wish <текст> — написать пожелание", 0xFFFFFF, false))
            .addLoreLine(styled("• /santa who — узнать своего получателя", 0xA5D8FF, false))
            .addLoreLine(styled("• /santa wrap <текст> и /santa submit — сдать подарок", 0x8CE99A, false))
            .addLoreLine(styled("• /santa claim — забрать подарок после дедлайна", 0xFF922B, false))
            .build());

    NordicPages.row(gui, player);
    gui.setSlot(
        40,
        new GuiElementBuilder(Items.BOOK)
            .setName(styled("📖 Справочник Festive Winter", 0x74C0FC, true))
            .addLoreLine(styled("Крафт книги: Книга + Еловый саженец", 0xC9D6E3, false))
            .addLoreLine(styled("Команды: /festive recipes • /festive book", 0xFFD43B, false))
            .build());

    gui.setSlot(
        43,
        new GuiElementBuilder(Items.BARRIER)
            .setName(styled("✖ Закрыть", 0xFF6B6B, false))
            .setCallback(() -> gui.close())
            .build());

    gui.open();
  }

  private static GuiElement card(String itemKey, String title, int rgb, List<Component> lore) {
    ItemStack stack = new ItemStack(items.get(itemKey));
    GuiElementBuilder b = new GuiElementBuilder(stack).setName(styled(title, rgb, true));
    for (Component line : lore) {
      b.addLoreLine(line);
    }
    return b.build();
  }
}

