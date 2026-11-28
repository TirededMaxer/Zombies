package io.github.tirededmaxer.zombies.definition;
import com.google.gson.*;
public final class PrisonSkillRuntimeContent {
  public final double healRadius,aimRange,lightningRadius,maxDamage,edgeDamage;
  public final int lightningGold;
  public final String turretTexture;
  public PrisonSkillRuntimeContent(JsonObject o) {
    String p="prison/skill-runtime";
    JsonFields.require(JsonFields.integer(o,"schemaVersion",p)==1&&JsonFields.string(o,"profileId",p).equals("prison_v1"),p,"Wrong skill runtime profile");
    healRadius=JsonFields.number(o,"heal_radius",p);aimRange=JsonFields.number(o,"lightning_aim_range",p);
    lightningRadius=JsonFields.number(o,"lightning_radius",p);maxDamage=JsonFields.number(o,"lightning_max_damage",p);edgeDamage=JsonFields.number(o,"lightning_edge_damage",p);
    lightningGold=JsonFields.integer(o,"lightning_gold",p);turretTexture=JsonFields.string(o,"turret_head_texture",p);
    JsonFields.require(healRadius>0&&aimRange>0&&aimRange<=64&&lightningRadius>0&&maxDamage==80&&edgeDamage>0&&edgeDamage<=maxDamage&&lightningGold==50&&!turretTexture.isEmpty(),p,"Invalid skill rules");
  }
}
