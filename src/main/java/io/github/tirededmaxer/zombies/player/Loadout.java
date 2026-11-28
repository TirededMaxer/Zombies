package io.github.tirededmaxer.zombies.player;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.ShopContent;
import io.github.tirededmaxer.zombies.weapon.WeaponInstance;
import java.util.*;

public final class Loadout {
  private final WeaponInstance[] weapons = new WeaponInstance[4];
  private final String[] perks = new String[3];
  private final int[] perkLevels = new int[3];
  private int selected;
  private SkillInstance skill;
  private final ShopContent.ArmorQuality[] armor = new ShopContent.ArmorQuality[4];

  public ShopContent.ArmorQuality armor(boolean upper) {
    ShopContent.ArmorPart part = upper
        ? ShopContent.ArmorPart.UPPER_BODY : ShopContent.ArmorPart.LOWER_BODY;
    ShopContent.ArmorQuality value = null;
    boolean first = true;
    for (ShopContent.ArmorSlot slot : part.slots) {
      if (!first && value != armor(slot)) return null;
      value = armor(slot);
      first = false;
    }
    return value;
  }

  public ShopContent.ArmorQuality armor(ShopContent.ArmorSlot slot) {
    return armor[slot.ordinal()];
  }

  public double armorPoints() {
    int points = 0;
    for (ShopContent.ArmorSlot slot : ShopContent.ArmorSlot.values())
      if (armor(slot) != null) points += armor(slot).points(slot);
    return points;
  }

  public void armor(boolean upper, ShopContent.ArmorQuality quality) {
    armor(upper ? ShopContent.ArmorPart.UPPER_BODY : ShopContent.ArmorPart.LOWER_BODY, quality);
  }

  public void armor(ShopContent.ArmorPart part, ShopContent.ArmorQuality quality) {
    Objects.requireNonNull(quality);
    for (ShopContent.ArmorSlot slot : part.slots) armor[slot.ordinal()] = quality;
  }

  public ReasonCode armorPurchaseStatus(ShopContent.ArmorPart part, ShopContent.ArmorQuality quality) {
    boolean owned = true;
    for (ShopContent.ArmorSlot slot : part.slots) {
      ShopContent.ArmorQuality current = armor(slot);
      if (current != quality) owned = false;
      if (current != null && (current.points(slot) > quality.points(slot)
          || current.points(slot) == quality.points(slot) && current.ordinal() > quality.ordinal()))
        return ReasonCode.DOWNGRADE;
    }
    return owned ? ReasonCode.ALREADY_OWNED : ReasonCode.OK;
  }

  public static final class Snapshot {
    private final Loadout owner;
    private final WeaponInstance[] weapons;
    private final WeaponInstance.Snapshot[] states = new WeaponInstance.Snapshot[4];
    private final String[] perks;
    private final int[] perkLevels;
    private final int selected;
    private final SkillInstance skill;
    private final SkillInstance.Snapshot skillState;
    private final ShopContent.ArmorQuality[] armor;

    private Snapshot(Loadout loadout) {
      owner = loadout;
      weapons = loadout.weapons.clone();
      perks = loadout.perks.clone();
      perkLevels = loadout.perkLevels.clone();
      selected = loadout.selected;
      skill = loadout.skill;
      skillState = skill == null ? null : skill.snapshot();
      armor = loadout.armor.clone();
      for (int i = 0; i < 4; i++) if (weapons[i] != null) states[i] = weapons[i].snapshot();
    }
  }

  public Snapshot snapshot() {
    return new Snapshot(this);
  }

  public void undo(Snapshot before) {
    Checks.require(before != null && before.owner == this, "Foreign loadout undo");
    System.arraycopy(before.weapons, 0, weapons, 0, 4);
    System.arraycopy(before.perks, 0, perks, 0, 3);
    System.arraycopy(before.perkLevels, 0, perkLevels, 0, 3);
    for (int i = 0; i < 4; i++) if (weapons[i] != null) weapons[i].undo(before.states[i]);
    selected = before.selected;
    skill = before.skill;
    if (skill != null) skill.undo(before.skillState);
    System.arraycopy(before.armor, 0, armor, 0, armor.length);
  }

  public WeaponInstance weapon(int slot) {
    Checks.require(slot >= 0 && slot < 4, "invalid weapon slot");
    return weapons[slot];
  }

  public int selectedSlot() {
    return selected;
  }

  public WeaponInstance selectedWeapon() {
    return selected < 4 ? weapons[selected] : null;
  }

  public SkillInstance skill() {return skill;}

  public void replaceSkill(SkillInstance value) {skill=Objects.requireNonNull(value);}

  public void clearSkill() {skill=null;}

  public boolean hasPerk(String id) {
    for (String p : perks) if (id.equals(p)) return true;
    return false;
  }

  public int perkLevel(String id) {
    for (int i = 0; i < perks.length; i++) if (id.equals(perks[i])) return perkLevels[i];
    return 0;
  }

  public List<String> perks() {
    return Collections.unmodifiableList(Arrays.asList(perks.clone()));
  }

  public List<WeaponInstance> weapons() {
    List<WeaponInstance> w = new ArrayList<>();
    for (WeaponInstance a : weapons) if (a != null) w.add(a);
    return Collections.unmodifiableList(w);
  }

  public boolean unlockedGunSlot(int slot) {
    return slot == 1 || slot == 2 || slot == 3 && hasPerk("extra_weapon");
  }

  public ReasonCode select(int slot) {
    if (slot < 0 || slot > 8 || slot == 3 && !hasPerk("extra_weapon"))
      return ReasonCode.INVALID_ITEM;
    if (slot != selected) {
      selected = slot;
    }
    return ReasonCode.OK;
  }

  public void replaceWeapon(int slot, WeaponInstance weapon) {
    Checks.require(
        slot == 0 ? weapon.definition.melee() : unlockedGunSlot(slot) && !weapon.definition.melee(),
        "invalid weapon placement");
    if (weapons[slot] != null) weapons[slot].cancelActions();
    weapons[slot] = weapon;
  }

  public void setPerk(int index, String id) { setPerk(index, id, id == null ? 0 : 1); }

  public void setPerk(int index, String id, int level) {
    Checks.require(index >= 0 && index < 3, "invalid perk slot");
    Checks.require(id == null || !hasPerk(id) || id.equals(perks[index]), "duplicate perk");
    Checks.require(id == null ? level == 0 : level > 0, "Invalid perk tier");
    String old = perks[index];
    perks[index] = id;
    perkLevels[index] = level;
    if ("extra_weapon".equals(old) && !hasPerk("extra_weapon")) {
      if (weapons[3] != null) weapons[3].cancelActions();
      weapons[3] = null;
      if (selected == 3) selected = 0;
    }
  }

  public int freePerkSlot() {
    for (int i = 0; i < 3; i++) if (perks[i] == null) return i;
    return -1;
  }

  public void clearPerks() {
    for (int i = 0; i < 3; i++) setPerk(i, null);
  }

  public void cancelActions() {
    for (WeaponInstance w : weapons) if (w != null) w.cancelActions();
  }

  public void resetForMatch() {
    cancelActions();
    Arrays.fill(weapons, null);
    Arrays.fill(perks, null);
    Arrays.fill(perkLevels, 0);
    selected = 0;
    skill = null;
    Arrays.fill(armor, null);
  }

  public boolean ammoFull() {
    for (WeaponInstance w : weapons) if (w != null && !w.full()) return false;
    return true;
  }

  public void refill() {
    for (WeaponInstance w : weapons) if (w != null) w.refill();
  }
}
