package winter;

import java.util.ArrayDeque;
import java.util.HashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

// Only one plan can be in flight. Reads see earlier planned writes. All mutations,
// including loot and index updates, run in original order on the server thread.
final class BuildPlan {
  private static final ScopedValue<BuildPlan> CURRENT = ScopedValue.newInstance();
  private final ArrayDeque<Runnable> steps = new ArrayDeque<>();
  private final HashMap<BlockPos, BlockState> states = new HashMap<>();

  static BuildPlan prepare(Scenery.Spot spot) {
    var plan = new BuildPlan();
    ScopedValue.where(CURRENT, plan).run(spot::build);
    plan.states.clear();
    return plan;
  }

  static BlockState read(ServerLevel level, BlockPos pos) {
    if (CURRENT.isBound()) {
      var state = CURRENT.get().states.get(pos);
      if (state != null) return state;
    }
    return level.getBlockState(pos);
  }

  static void write(BlockPos pos, BlockState state, Runnable action) {
    if (CURRENT.isBound()) CURRENT.get().states.put(pos, state);
    submit(action);
  }

  static void submit(Runnable action) {
    if (CURRENT.isBound()) CURRENT.get().steps.addLast(action);
    else action.run();
  }

  boolean advance(long deadline, int limit) {
    while (!steps.isEmpty() && limit-- > 0 && System.nanoTime() - deadline < 0)
      steps.removeFirst().run();
    return steps.isEmpty();
  }

  void finish() {
    while (!steps.isEmpty()) steps.removeFirst().run();
  }
}