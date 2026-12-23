package winter;

import static net.minecraft.commands.Commands.*;
import static winter.Winter.*;

import com.mojang.brigadier.arguments.*;
import com.mojang.serialization.*;
import java.time.*;
import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.*;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.*;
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

class Activities {
  static void weather() {
    ServerTickEvents.END_SERVER_TICK.register(
        s -> {
          int t = s.getTickCount();
          if (t % 10 != 0
              || !on("winter_world")
              || PerformanceGuard.mode == PerformanceGuard.Mode.MINIMAL) return;
          for (var p : s.getPlayerList().getPlayers()) {
            int phase = t / 10 + p.getId();
            if (phase % 5 != 0
                || p.level() != s.overworld()
                || p.isSpectator()
                || !p.level().canSeeSky(p.blockPosition().above())
                || !p.level()
                    .getBiome(p.blockPosition())
                    .value()
                    .coldEnoughToSnow(p.blockPosition(), p.level().getSeaLevel())) continue;
            if (PerformanceGuard.allow(phase / 5)) {
              var v = p.getEyePosition().add(p.getLookAngle().scale(.32));
              p.level()
                  .sendParticles(ParticleTypes.CLOUD, v.x, v.y - .12, v.z, 1, .02, .02, .02, .008);
            }
            if (phase % 70 == 0 && PerformanceGuard.allow(phase / 70))
              p.level()
                  .playSound(
                      null,
                      p.blockPosition(),
                      SoundEvents.ELYTRA_FLYING,
                      SoundSource.AMBIENT,
                      .13f,
                      .6f);
          }
        });
  }

  static void drops(String mod, String name, java.util.function.Function<String, Float> chance) {
    net.fabricmc.fabric.api.loot.v3.LootTableEvents.MODIFY.register(
        (key, b, src, lookup) -> {
          if (!key.identifier().getNamespace().equals("minecraft")) return;
          float f = chance.apply(key.identifier().getPath());
          if (f > 0)
            b.withPool(
                LootPool.lootPool()
                    .when(() -> new Active(mod))
                    .when(LootItemRandomChanceCondition.randomChance(f))
                    .add(
                        net.minecraft.world.level.storage.loot.entries.LootItem.lootTableItem(
                            items.get(name))));
        });
  }

  static void food() {
    drops("festive_food", "mandarin", k -> k.equals("blocks/spruce_leaves") ? .05f : 0f);
    Table.placement("festive_food", "pudding", Table.plate);
  }
}
