package io.github.tirededmaxer.zombies.presentation;

import io.github.tirededmaxer.zombies.core.Checks;
import io.github.tirededmaxer.zombies.definition.UiContent;
import io.github.tirededmaxer.zombies.platform.v1_8_R3.LegacyPacketSender;
import java.util.*;

/** Complete immutable cosmetic item; its identity never substitutes for a server slot registry. */
public final class ItemView {
  /** Compare authority identity without turning stale rendered ammo/level into gameplay truth. */
  public static boolean sameIdentity(ItemView expected, ItemView displayed) {
    if (expected == null || displayed == null) return expected == displayed;
    Identity a = expected.identity, b = displayed.identity;
    return a.kind == b.kind
        && a.match.equals(b.match)
        && a.owner.equals(b.owner)
        && a.instance.equals(b.instance)
        && a.generation == b.generation
        && Objects.equals(expected.weapon, displayed.weapon)
        && Objects.equals(expected.skill, displayed.skill);
  }

  public enum Kind {
    WEAPON,
    SKILL,
    PERK,
    PLACEHOLDER,
    ARMOR,
    TOOL,
    MENU,
    HEAD,
    BOOK,
    PRACTICE
  }

  public static final class Identity {
    public final UUID match, owner, instance;
    public final long generation;
    public final Kind kind;

    public Identity(LegacyPacketSender.Frame frame, Kind kind, UUID instance) {
      match = frame.match;
      owner = frame.viewer;
      generation = frame.generation;
      this.kind = Objects.requireNonNull(kind);
      this.instance = Objects.requireNonNull(instance);
    }
  }

  /** Existing player profile properties only; no remote texture resolution. */
  public static final class Skin {
    public static final class Texture {
      public final String value, signature;

      public Texture(String value, String signature) {
        this.value = Objects.requireNonNull(value);
        this.signature = signature;
        Checks.require(!value.isEmpty(), "Empty skin texture");
      }
    }

    public final UUID id;
    public final String name;
    public final List<Texture> textures;

    public Skin(UUID id, String name, Collection<Texture> textures) {
      this.id = Objects.requireNonNull(id);
      this.name = Objects.requireNonNull(name);
      Checks.require(name.length() <= 16, "Invalid existing profile name");
      this.textures = Collections.unmodifiableList(new ArrayList<>(textures));
    }
  }

  public final UiContent.Material material;
  public final int data, amount, hideFlags;
  public final boolean unbreakable;
  public final String name, weapon, skill, bookTitle, bookAuthor;
  public final int level;
  public final List<String> lore, bookPages;
  public final Map<UiContent.Enchantment, Integer> enchantments;
  public final Identity identity;
  public final Skin skin;

  public ItemView(
      UiContent.Material material,
      int data,
      int amount,
      String name,
      Collection<String> lore,
      Map<UiContent.Enchantment, Integer> enchantments,
      Identity identity,
      String weapon,
      int level,
      Skin skin,
      String bookTitle,
      String bookAuthor,
      Collection<String> bookPages) {
    this(material,data,amount,name,lore,enchantments,identity,weapon,level,skin,
        bookTitle,bookAuthor,bookPages,null);
  }

  public static ItemView skill(UiContent.Material material,int data,int amount,String name,
      Collection<String> lore,Identity identity,String skill) {
    Checks.require(identity.kind==Kind.SKILL && skill!=null,"Invalid skill item identity");
    return new ItemView(material,data,amount,name,lore,Collections.emptyMap(),identity,
        null,0,null,null,null,Collections.emptyList(),skill);
  }

  private ItemView(UiContent.Material material,int data,int amount,String name,
      Collection<String> lore,Map<UiContent.Enchantment,Integer> enchantments,Identity identity,
      String weapon,int level,Skin skin,String bookTitle,String bookAuthor,
      Collection<String> bookPages,String skill) {
    this.material = Objects.requireNonNull(material);
    Checks.require(
        material != UiContent.Material.AIR
            && data >= 0
            && data <= 32767
            && (amount >= 1 || amount == 0 && identity != null && identity.kind == Kind.WEAPON)
            && amount <= 64
            && level >= 0,
        "Invalid UI item");
    this.data = data;
    this.amount = amount;
    this.name = Objects.requireNonNull(name);
    this.lore = Collections.unmodifiableList(new ArrayList<>(lore));
    Map<UiContent.Enchantment, Integer> copy = new EnumMap<>(UiContent.Enchantment.class);
    copy.putAll(enchantments);
    this.enchantments = Collections.unmodifiableMap(copy);
    this.identity = Objects.requireNonNull(identity);
    this.weapon = weapon;
    this.skill = skill;
    this.level = level;
    this.skin = skin;
    this.bookTitle = bookTitle;
    this.bookAuthor = bookAuthor;
    this.bookPages = Collections.unmodifiableList(new ArrayList<>(bookPages));
    Checks.require(
        skin == null || material == UiContent.Material.SKULL_ITEM && data == 3,
        "Skin requires player skull");
    Checks.require(
        bookTitle == null
            ? bookAuthor == null && this.bookPages.isEmpty()
            : material == UiContent.Material.WRITTEN_BOOK
                && bookAuthor != null
                && !this.bookPages.isEmpty(),
        "Incomplete book");
    hideFlags = 63;
    unbreakable = !(identity.kind == Kind.WEAPON && data > 0
        && material.maximumDurability() > 0);
  }
}
