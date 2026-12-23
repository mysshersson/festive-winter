package winter;

import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.resource.conditions.v1.*;
import net.minecraft.core.HolderGetter;

record FoodRecipes() implements ResourceCondition {
  static final ResourceConditionType<FoodRecipes> TYPE =
      ResourceConditionType.create(Winter.id("food"), MapCodec.unit(new FoodRecipes()));

  public boolean test(HolderGetter.Provider registries) {
    return Winter.enabled("festive_food");
  }

  public ResourceConditionType<?> getType() {
    return TYPE;
  }
}
