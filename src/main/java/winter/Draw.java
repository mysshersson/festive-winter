package winter;

import java.util.*;

final class Draw {
  static Map<String, String> pairs(Collection<String> ids) {
    if (ids.size() < 2) throw new IllegalArgumentException();
    var order = new ArrayList<>(ids);
    Collections.shuffle(order);
    Map<String, String> out = new HashMap<>();
    for (int i = 0; i < order.size(); i++) out.put(order.get(i), order.get((i + 1) % order.size()));
    return out;
  }
}
