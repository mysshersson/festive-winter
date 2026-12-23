package winter;

import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.resource.conditions.v1.*;
import net.minecraft.core.HolderGetter;

record GiftRecipes() implements ResourceCondition {
  static final ResourceConditionType<GiftRecipes> TYPE =
      ResourceConditionType.create(Winter.id("gifts"), MapCodec.unit(new GiftRecipes()));

  public boolean test(HolderGetter.Provider registries) {
    return Winter.enabled("gifts");
  }

  public ResourceConditionType<?> getType() {
    return TYPE;
  }
}
