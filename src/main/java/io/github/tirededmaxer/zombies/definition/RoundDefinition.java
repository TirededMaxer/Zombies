package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import java.util.*;

public final class RoundDefinition {
  public final int round, scheduledCount;
  public final List<Wave> waves;

  RoundDefinition(JsonObject o, String path) {
    round = JsonFields.integer(o, "round", path);
    scheduledCount = JsonFields.integer(o, "scheduled_count_sum", path);
    List<Wave> ws = new ArrayList<>();
    int total = 0, previous = -1;
    for (JsonElement e : JsonFields.array(o, "waves", path)) {
      Wave w = new Wave(e.getAsJsonObject(), path + "/waves/" + ws.size());
      JsonFields.require(
          w.index == ws.size() + 1 && w.tick >= previous, path, "wave order invalid");
      ws.add(w);
      previous = w.tick;
      total += w.count;
    }
    waves = Collections.unmodifiableList(ws);
    JsonFields.require(total == scheduledCount && scheduledCount > 0, path, "quota sum mismatch");
  }

  public static final class Wave {
    public final int index, tick, count;
    public final Map<String, Integer> quotas;
    public final Map<String, String> variants;
    public final Map<String,Map<String,Integer>> variantQuotas;
    public final List<String> prefixes;

    Wave(JsonObject o, String path) {
      index = JsonFields.integer(o, "wave", path);
      tick = JsonFields.integer(o, "tick", path);
      count = JsonFields.integer(o, "scheduled_count", path);
      Map<String, Integer> qs = new TreeMap<>();
      int total = 0;
      JsonObject q = JsonFields.object(o, "mob_quotas", path);
      for (Map.Entry<String, JsonElement> e : q.entrySet()) {
        int n = JsonFields.integer(q, e.getKey(), path + "/mob_quotas");
        JsonFields.require(n > 0, path, "nonpositive quota");
        qs.put(e.getKey(), n);
        total += n;
      }
      quotas = Collections.unmodifiableMap(qs);
      Map<String, String> vs = new TreeMap<>();
      for (Map.Entry<String, JsonElement> e :
          JsonFields.object(o, "equipment_variants", path).entrySet())
        vs.put(e.getKey(), e.getValue().getAsString());
      variants = Collections.unmodifiableMap(vs);
      Map<String,Map<String,Integer>> mixed=new TreeMap<>();
      if(o.has("equipment_variant_quotas"))
        for(Map.Entry<String,JsonElement> family:JsonFields.object(o,"equipment_variant_quotas",path).entrySet()) {
          String mob=family.getKey();
          JsonFields.require(qs.containsKey(mob) && !vs.containsKey(mob),path,"Mixed visual family missing or also assigned a single visual");
          JsonFields.require(family.getValue().isJsonObject(),path,"Expected visual quota object");
          JsonObject rows=family.getValue().getAsJsonObject();Map<String,Integer> group=new TreeMap<>();int subtotal=0;
          for(String visual:rows.keySet()) {
            int n=JsonFields.integer(rows,visual,path);
            JsonFields.require(!visual.isEmpty() && n>0 && n<=qs.get(mob)-subtotal,path,"Invalid visual quota");
            group.put(visual,n);subtotal+=n;
          }
          JsonFields.require(subtotal==qs.get(mob),path,"Visual quotas do not cover the family quota");
          mixed.put(mob,Collections.unmodifiableMap(group));
        }
      variantQuotas=Collections.unmodifiableMap(mixed);
      List<String> ps = new ArrayList<>();
      for (JsonElement e : JsonFields.array(o, "source_prefixes", path)) ps.add(e.getAsString());
      prefixes = Collections.unmodifiableList(ps);
      JsonFields.require(total == count && tick >= 0, path, "wave count mismatch");
    }
  }
}
