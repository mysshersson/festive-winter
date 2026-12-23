package winter;

import static net.minecraft.commands.Commands.*;
import static winter.Winter.*;

import com.mojang.serialization.Codec;
import java.util.*;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.*;

final class Hanging extends SavedData {
  static final SavedDataType<Hanging> TYPE=new SavedDataType<>(id("hanging_gifts"),
      ()->new Hanging(List.of()),Codec.LONG.listOf().xmap(Hanging::new,h->List.copyOf(h.positions)),null);
  final Set<Long> positions;
  Hanging(List<Long> keys){positions=new HashSet<>(keys);}
  static Hanging of(ServerLevel level){return level.getDataStorage().computeIfAbsent(TYPE);}

  static void install(){
    CommandRegistrationCallback.EVENT.register((d,r,e)->d.register(literal("festive")
        .then(literal("hanging").requires(hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
        .executes(c->{
          var player=c.getSource().getPlayerOrException();
          var at=player.blockPosition().relative(player.getDirection(),2).above();
          if(!place(player.level(),at)){
            c.getSource().sendFailure(Component.literal("Нужна свободная площадка в двух блоках перед вами."));
            return 0;
          }
          c.getSource().sendSuccess(()->Component.literal("Подарок установлен впереди."),true);
          return 1;
        })
        .then(argument("pos",BlockPosArgument.blockPos()).executes(c->{
          var src=c.getSource();
          var p=BlockPosArgument.getLoadedBlockPos(c,"pos");
          if(!place(src.getLevel(),p)){
            src.sendFailure(Component.literal("Нужно свободное место над твёрдой опорой и активный модуль подарков."));
            return 0;
          }
          src.sendSuccess(()->Component.literal("Наземный подарок размещён."),true);
          return 1;
        })))));
  }

  // No item or generic placement path can issue a claim. Even a copied block lacks a position entry.
  static boolean place(ServerLevel l,BlockPos p) {
    if(!on("gifts")) return false;
    p=Table.landing(l,p);
    if(p==null) return false;
    var state=of(l);
    var color=HolidayLoot.WRAPS.get(l.getRandom().nextInt(4));
    if(!l.setBlock(p,Table.hanging.wrapped(color),Block.UPDATE_CLIENTS)) return false;
    state.positions.add(p.asLong());
    state.setDirty();
    return true;
  }

  boolean forget(BlockPos p){
    if(!positions.remove(p.asLong())) return false;
    setDirty();
    return true;
  }

  void open(ServerLevel level,BlockPos pos,ServerPlayer player){
    if(!on("gifts") || !level.getBlockState(pos).is(Table.hanging) || !forget(pos)) return;
    if(!level.removeBlock(pos,false)) {
      if(level.getBlockState(pos).is(Table.hanging)) positions.add(pos.asLong());
      return;
    }
    var drops=new HolidayLoot(level,new Random()).hanging();
    boolean jackpot=drops.getFirst().is(Items.NETHERITE_INGOT);
    for(var stack:drops) Block.popResource(level,pos,stack);
    level.playSound(null,pos,jackpot?SoundEvents.PLAYER_LEVELUP:SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,1f,1.15f);
    if(jackpot) {
      level.playSound(null,pos,SoundEvents.FIREWORK_ROCKET_BLAST,SoundSource.BLOCKS,1f,1f);
      if(cfg.announce_hanging_jackpot)
        level.getServer().getPlayerList().broadcastSystemMessage(
            Component.literal("★ "+player.getGameProfile().name()+" выбил незеритовый слиток из новогоднего подарка!").withColor(0xFFD43B),false);
    }
    if(PerformanceGuard.allow(player.tickCount))
      level.sendParticles(jackpot?ParticleTypes.WAX_ON:ParticleTypes.FIREWORK,
          pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,jackpot?28:5,.2,.2,.2,.04);
  }
}
