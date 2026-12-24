package winter;

import eu.pb4.polymer.core.api.item.PolymerItemUtils;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.*;

public final class SnowStrider {
  private SnowStrider() {}

  public static boolean active(ItemInstance stack) {
    var enchants = stack.get(DataComponents.ENCHANTMENTS);
    if (enchants == null) return false;
    for (var key : enchants.keySet())
      if (key.is(ReturnGlobe.STRIDER)) return true;
    return false;
  }

  private static boolean project(ItemInstance stack) {
    return !stack.is(Items.LEATHER_BOOTS) && stack.is(net.minecraft.tags.ItemTags.FOOT_ARMOR)
        && active(stack);
  }

  static void register() {
    // Vanilla predicts powder snow collision by item identity, before the server can correct it.
    PolymerItemUtils.CONTEXT_ITEM_CHECK.register((stack, ctx) -> project(stack));
    PolymerItemUtils.ITEM_MODIFICATION_EVENT.register((original, view, ctx) -> {
      if (!project(original)) return view;
      // Preserve Polymer's sanitized components and original-stack data for creative packets.
      var boots = new ItemStack(Items.LEATHER_BOOTS, view.getCount());
      boots.applyComponents(view.getComponents());
      return boots;
    });
  }
}