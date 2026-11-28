package io.github.tirededmaxer.zombies.definition;

import com.google.gson.*;
import java.util.*;

/** Warden parameters must be supplied explicitly; source prose never becomes a hidden default. */
public final class PrisonWardenContent {
  public final Map<String,Integer> firstTicks,cooldownTicks,windupTicks;
  public final int summonWarningInterval,lightningWarningInterval,fireballCount,fireballInterval,fireballLifetime,fireTicks;
  public final double fireballSpeed,fireballGravity,fireballDamage,fireballRadius,lightningRadius,lightningDamage;
  public final boolean lightningLos,lightningBypassesArmor;
  public final String warningSound;
  public final double warningVolume,warningPitch;
  public final Map<String,Integer> summons;
  public PrisonWardenContent(JsonObject source) {
    JsonFields.require(JsonFields.integer(source,"schemaVersion","prison/warden")==1
        && JsonFields.string(source,"profileId","prison/warden").equals("prison_v1"),
        "prison/warden","Not a Prison Warden definition");
    firstTicks=times(source,"first_ticks",Arrays.asList("normal","hard","rip"));
    cooldownTicks=times(source,"cooldown_ticks",Arrays.asList("normal","hard","rip"));
    windupTicks=times(source,"windup_ticks",Arrays.asList("summon","fireball","lightning"));
    summonWarningInterval=positive(source,"summon_warning_interval_ticks");
    lightningWarningInterval=positive(source,"lightning_warning_interval_ticks");
    JsonFields.require((long)summonWarningInterval*3<=windupTicks.get("summon"),"prison/warden","Four summon warnings do not fit windup");
    JsonObject fire=JsonFields.object(source,"fireball","prison/warden");
    fireballCount=positive(fire,"count");fireballInterval=positive(fire,"interval_ticks");
    fireballLifetime=positive(fire,"lifetime_ticks");fireTicks=JsonFields.integer(fire,"fire_ticks","warden/fireball");
    fireballSpeed=JsonFields.number(fire,"speed","warden/fireball");
    fireballGravity=JsonFields.number(fire,"gravity","warden/fireball");
    fireballDamage=JsonFields.number(fire,"damage_hp","warden/fireball");
    fireballRadius=JsonFields.number(fire,"blast_radius","warden/fireball");
    JsonObject lightning=JsonFields.object(source,"lightning","prison/warden");
    lightningRadius=JsonFields.number(lightning,"radius","warden/lightning");
    lightningDamage=JsonFields.number(lightning,"damage_hp","warden/lightning");
    lightningLos=flag(lightning,"line_of_sight");lightningBypassesArmor=flag(lightning,"bypass_armor");
    warningSound=JsonFields.string(source,"warning_sound","warden");
    warningVolume=JsonFields.number(source,"warning_volume","warden");warningPitch=JsonFields.number(source,"warning_pitch","warden");
    JsonFields.require(warningSound.matches("[a-z0-9_.]+") && warningVolume>0 && warningPitch>0,"warden","Invalid warning sound");
    JsonFields.require(fireballSpeed>0 && fireballGravity>=0 && fireballDamage>0 && fireballRadius>0
        && fireTicks>=0 && lightningRadius>0 && lightningDamage>0,"prison/warden","Invalid attack parameters");
    JsonObject quota=JsonFields.object(source,"summon_quotas","prison/warden");
    Map<String,Integer> children=new LinkedHashMap<>();
    for(String family:Arrays.asList("Guard Zombie","Drowned Wolf")) {
      int count=JsonFields.integer(quota,family,"warden/summons");
      JsonFields.require(count==6,family,"Warden summons six of each family");children.put(family,count);
    }
    JsonFields.require(quota.size()==2,"warden/summons","Unexpected summon family");summons=Collections.unmodifiableMap(children);
  }
  public String abilityName(String id,String locale) {
    if (locale.equals("zh_cn")) {
      switch(id) {
        case "summon":return "召唤仆从";
        case "fireball":return "火球狂潮";
        case "lightning":return "雷霆末日";
        default:throw new IllegalArgumentException("Unknown Warden ability");
      }
    }
    return abilityName(id);
  }
  public String abilityName(String id) {
    switch(id) {
      case "summon":return "Summon Minions";
      case "fireball":return "Fireball Mania";
      case "lightning":return "Lightning Armageddon";
      default:throw new IllegalArgumentException("Unknown Warden ability");
    }
  }
  public JsonArray feedbackEntries() {
    JsonObject row=new JsonObject();row.addProperty("key","prison.warden.warning");
    String text="&6The Warden &7is about to use &a%ability%&7!";
    row.addProperty("en_us",text);row.addProperty("zh_cn","&6典狱长&7即将使用&a%ability%&7！");
    JsonArray rows=new JsonArray();rows.add(row);return rows;
  }
  private static boolean flag(JsonObject o,String key) {
    JsonElement v=JsonFields.field(o,key,"warden");
    JsonFields.require(v.isJsonPrimitive() && v.getAsJsonPrimitive().isBoolean(),key,"Expected boolean");return v.getAsBoolean();
  }
  private static int positive(JsonObject o,String key) {
    int value=JsonFields.integer(o,key,"warden");JsonFields.require(value>0,key,"Expected positive ticks/count");return value;
  }
  private static Map<String,Integer> times(JsonObject source,String key,List<String> names) {
    JsonObject row=JsonFields.object(source,key,"warden");Map<String,Integer> result=new LinkedHashMap<>();
    for(String name:names)result.put(name,positive(row,name));return Collections.unmodifiableMap(result);
  }
}
