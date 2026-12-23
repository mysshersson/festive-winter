package winter.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import winter.Table;

@Mixin(LevelChunk.class)
abstract class TableRemoval {
  // /fill and /setblock can omit UPDATE_NEIGHBORS, bypassing affectNeighborsAfterRemoval.
  @ModifyReturnValue(method = "setBlockState", at = @At("RETURN"))
  private BlockState winterRemoved(BlockState old, BlockPos pos, BlockState next, int flags) {
    if (old != null && old.getBlock() instanceof Table && !old.is(next.getBlock())
        && ((LevelChunk) (Object) this).getLevel() instanceof ServerLevel level) {
      Table.removed(level, pos, old);
    }
    return old;
  }
}
