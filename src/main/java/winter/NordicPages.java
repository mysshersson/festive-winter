package winter;

import static winter.Winter.*;
import static winter.EndgameConfig.C;
import eu.pb4.sgui.api.elements.GuiElementBuilder;
import eu.pb4.sgui.api.gui.SimpleGui;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;

final class NordicPages {
  static final List<String> RECIPES=List.of("gleipnir_sack","heimdall_lantern","hraesvelgr_rune",
      "mimir_vessel","fimbulvetr_astrolabe");
  static ResourceKey<Recipe<?>> key(String name){
    return ResourceKey.create(Registries.RECIPE,id(name));
  }
  static void unlock(ServerPlayer player){
    var book=player.getRecipeBook();
    var manager=player.level().getServer().getRecipeManager();
    var missing=RECIPES.stream().map(NordicPages::key)
        .filter(k->!book.contains(k)&&manager.byKey(k).isPresent()).toList();
    if(!missing.isEmpty())player.awardRecipesByKey(missing);
  }
  static String time(int seconds){
    if(seconds<=0)return "0 с";
    if(seconds%3600==0)return seconds/3600+" ч";
    if(seconds%60==0)return seconds/60+" мин";
    return seconds+" с";
  }
  private static GuiElementBuilder info(Item icon,String name,String... lines){
    var b=new GuiElementBuilder(icon).setName(NordicItem.line(name,0x83ECFF));
    for(var line:lines)b.addLoreLine(NordicItem.line(line,0xD4E5FB));
    return b;
  }
  static void row(SimpleGui gui,ServerPlayer p){
    for(int i=0;i<RECIPES.size();i++){
      var name=RECIPES.get(i);
      var item=(NordicItem)items.get(name);
      gui.setSlot(28+i,new GuiElementBuilder(item).setName(item.title)
          .addLoreLine(NordicItem.line("Открыть рецепт 3×3",0xFFD87C))
          .setCallback(()->recipe(p,name).open()).build());
    }
    gui.setSlot(33,info(Items.PRISMARINE_SHARD,"Осколок Биврёста",
        "Не крафтится. Ищите светящийся луч в бурю.",
        "Нажмите, чтобы узнать о падениях.")
        .setCallback(()->storm(p).open()).build());
    gui.setSlot(34,info(Items.BLUE_ICE,"❄ Фимбульветр",
        "Как вызвать бурю, выжить и найти осколки",
        "Нажмите, чтобы открыть описание.")
        .setCallback(()->storm(p).open()).build());
  }
  private static SimpleGui page(ServerPlayer p,String title){
    var gui=new SimpleGui(MenuType.GENERIC_9x5,p,false);
    gui.setTitle(NordicItem.line(title,0x1B3A6B));
    var pane=new GuiElementBuilder(Identifier.withDefaultNamespace("light_blue_stained_glass_pane"))
        .setName(Component.empty()).build();
    for(int i=0;i<45;i++)if(i<9||i>=36||i%9==0||i%9==8)gui.setSlot(i,pane);
    gui.setSlot(37,info(Items.ARROW,"Вернуться в книгу").setCallback(()->FestiveBook.openGui(p)).build());
    gui.setSlot(43,info(Items.BARRIER,"Закрыть").setCallback(()->gui.close()).build());
    return gui;
  }
  static SimpleGui recipe(ServerPlayer p,String name){
    var item=(NordicItem)items.get(name);
    var gui=page(p,item.title.getString());
    var holder=p.level().getServer().getRecipeManager().byKey(key(name));
    if(holder.isPresent()&&holder.get().value() instanceof ShapedRecipe shape
        &&shape.getHeight()==3&&shape.getWidth()==3){
      var ingredients=shape.getIngredients();
      for(int i=0;i<9;i++){
        int slot=10+i/3*9+i%3;
        ingredients.get(i).flatMap(ing->ing.items().findFirst()).ifPresent(
            h->gui.setSlot(slot,new GuiElementBuilder(h.value()).build()));
      }
      gui.setSlot(22,info(Items.CRAFTING_TABLE,"Верстак 3×3","Повторите схему слева на верстаке.").build());
      int cd=switch(name){
        case "gleipnir_sack"->C.sackSeconds;
        case "heimdall_lantern"->C.lanternSeconds;
        case "hraesvelgr_rune"->C.runeSeconds;
        case "mimir_vessel"->C.vesselSeconds;
        default->C.globalSeconds;
      };
      gui.setSlot(24,new GuiElementBuilder(item).setName(item.title)
          .addLoreLine(NordicItem.line((name.equals("fimbulvetr_astrolabe")?"Общая перезарядка ":"Перезарядка ")+time(cd),0x92F0CB)).build());
    }else gui.setSlot(22,info(Items.BARRIER,"Рецепт недоступен на сервере").build());
    gui.setSlot(40,info(Items.BLUE_ICE,"❄ О буре").setCallback(()->storm(p).open()).build());
    return gui;
  }
  static SimpleGui storm(ServerPlayer p){
    var gui=page(p,"❄ Фимбульветр");
    long left=FimbulvetrManager.remaining();
    long wait=NordicRules.remaining(now(),WinterState.of(p.level().getServer()).ready);
    String status=left>0?"До конца бури "+left+" с":wait>0?"До следующего призыва "+wait+" с":"Бурю можно призвать";
    gui.setSlot(4,info(Items.CLOCK,status,"В Верхнем мире сгущаются сумерки.",
        "Буря длится "+time(C.durationSeconds)+". В конце вернутся",
        "прежнее время суток и погода.").build());
    gui.setSlot(11,info(Items.NETHER_STAR,"Как призвать бурю",
        "Дважды нажмите ПКМ с астролябией",
        "в течение "+time(C.confirmSeconds)+". Первый клик бесплатный.",
        "Общая перезарядка "+time(C.globalSeconds)+".",
        "Нажмите, чтобы открыть рецепт.").setCallback(()->recipe(p,"fimbulvetr_astrolabe").open()).build());
    gui.setSlot(13,info(Items.END_ROD,"Падение Биврёста",
        "Выйдите под открытое небо. Каждые",
        C.fallMinSeconds+"–"+C.fallMaxSeconds+" с ищите луч в "+C.minDistance+"–"+C.maxDistance+" блоках",
        "от вашей группы. Нажмите ПКМ у основания",
        "за "+time(C.markerSeconds)+", чтобы забрать награду.").build());
    gui.setSlot(15,info(Items.PRISMARINE_SHARD,"Осколки радужного моста",
        C.shardDropMode==EndgameConfig.Mode.PER_EVENT_CAP?"На весь сервер выделяется 1–2 осколка.":"Шанс осколков за падение "+Math.round(C.shardChance*100)+"%.",
        C.shardDropMode==EndgameConfig.Mode.PER_EVENT_CAP?"Ищите их с середины бури и ближе к концу.":"Удачное падение даёт 1–2 осколка.",
        "Из мобов осколки не выпадают.",
        "Нажмите, чтобы открыть рецепт мешка.").setCallback(()->recipe(p,"gleipnir_sack").open()).build());
    gui.setSlot(29,info(Items.POWDER_SNOW_BUCKET,"Стужа Нифльхейма",
        "Каждые "+time(C.frostSeconds)+" под открытым небом",
        "стужа усиливается до трёх уровней.",
        "Сначала вы замедлитесь. На втором уровне",
        "холод иногда ранит, на третьем — регулярно.",
        "Крыша останавливает рост стужи.").build());
    gui.setSlot(31,info(Items.CAMPFIRE,"Как согреться",
        "Постойте "+time(C.heatSeconds)+" в радиусе "+C.heatRadius+" блоков",
        "от огня, лавы или горящего костра.",
        "Какао, пряник или пудинг снимут стужу",
        "и защитят на "+time(C.warmthSeconds)+". Суп снимет один уровень.",
        "Кожаная броня или Снегоход смягчат холод.").build());
    gui.setSlot(33,info(Items.WITHER_SKELETON_SKULL,"Элита Нифльхейма",
        "Узнавайте элиту по голубому имени и ❄.",
        "У неё на "+Math.round(C.eliteHealthBonus*100)+"% больше здоровья.",
        "Ближний удар на поверхности усиливает стужу.",
        "За победу дают двойной опыт и шанс на трофей.",
        C.affectNetherFortresses?"В крепостях Незера опасайтесь скелетов-иссушителей.":"Ищите элиту под открытым небом.").build());
    return gui;
  }
}
