package io.github.tirededmaxer.zombies.economy;

import io.github.tirededmaxer.zombies.core.*;
import io.github.tirededmaxer.zombies.definition.PrisonBuildableContent;
import io.github.tirededmaxer.zombies.player.*;
import io.github.tirededmaxer.zombies.world.PrisonWorkbenchAccess;
import java.util.*;

/** One Prison match's shared parts, recipes and once-only team pickup rewards. */
public final class PrisonBuildables {
  public interface Port {
    /** Actual selected site, open region, range, world and connection validation. */
    ReasonCode collect(PlayerSession actor, PrisonBuildableContent.Part part);

    /** Actual reachable crafting table in this match's open region. */
    ReasonCode craft(PlayerSession actor, PrisonBuildableContent.Recipe recipe);

    void removePart(String id);

    void restorePart(String id);
  }

  public static final class Event {
    public final UUID actor, receipt;
    public final String kind, item, recipe;
    public final int collected, required;

    Event(UUID actor, UUID receipt, String kind, String item, String recipe, int collected, int required) {
      this.actor = actor;
      this.receipt = receipt;
      this.kind = kind;
      this.item = item;this.recipe=recipe;this.collected=collected;this.required=required;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final UUID match;
  private final PrisonBuildableContent content;
  private final LifeStateMachine life;
  private final TransactionService transactions;
  private final Port port;
  private final PrisonWorkbenchAccess workbenches;
  private final Set<String> collected = new LinkedHashSet<>(), unlocked = new LinkedHashSet<>();
  private final List<Event> events = new ArrayList<>();
  private boolean closed;

  public PrisonBuildables(UUID match, PrisonBuildableContent content, LifeStateMachine life,
      TransactionService transactions, Port port) {
    this(match,content,life,transactions,port,null);
  }

  public PrisonBuildables(UUID match, PrisonBuildableContent content, LifeStateMachine life,
      TransactionService transactions, Port port, PrisonWorkbenchAccess workbenches) {
    this.workbenches=workbenches;
    this.match = Objects.requireNonNull(match);
    this.content = Objects.requireNonNull(content);
    this.life = Objects.requireNonNull(life);
    this.transactions = Objects.requireNonNull(transactions);
    this.port = Objects.requireNonNull(port);
  }

  private void primary() {
    Checks.require(Thread.currentThread() == owner, "Prison progression off owner thread");
  }

  private ReasonCode actor(PlayerSession actor, boolean allowed) {
    if (closed || !allowed) return ReasonCode.WRONG_STATE;
    if (!life.players().contains(actor)) return ReasonCode.STALE_SESSION;
    if (!actor.connected() || actor.permanentlyLeft() || actor.life() != PlayerSession.LifeState.ALIVE)
      return ReasonCode.NOT_ALIVE;
    return ReasonCode.OK;
  }

  public UUID matchId() {primary();return match;}

  public boolean collected(String part) {
    primary();
    return collected.contains(part);
  }

  public boolean unlocked(String recipe) {
    primary();
    return unlocked.contains(recipe);
  }

  public Set<String> collectedParts() {
    primary();
    return Collections.unmodifiableSet(new LinkedHashSet<>(collected));
  }

  public TransactionService.Receipt collect(UUID receipt, PlayerSession player, String id,
      boolean allowed) {
    primary();
    PrisonBuildableContent.Part part = content.parts.get(id);
    return transactions.execute(receipt, match + "/part/" + player.id + "/" + id,
        player.wallet, 0, new TransactionService.Mutation() {
          final Map<Wallet, Long> balances = new LinkedHashMap<>();
          Set<String> oldUnlocks;
          int oldEvents;

          public ReasonCode validate() {
            ReasonCode guard = actor(player, allowed);
            if (guard != ReasonCode.OK) return guard;
            if (part == null) return ReasonCode.INVALID_TARGET;
            if (collected.contains(id)) return ReasonCode.ALREADY_OWNED;
            return port.collect(player, part);
          }

          public void commit() {
            oldUnlocks = new LinkedHashSet<>(unlocked);
            oldEvents = events.size();
            // Team progress/reward includes roster members who are downed or dead;
            // temporary disconnects retain their in-match account. Leavers are out.
            for (PlayerSession teammate : life.players())
              if (!teammate.permanentlyLeft()) {
                balances.put(teammate.wallet, teammate.wallet.balance());
                teammate.wallet.credit(content.goldPerPartPerPlayer);
              }
            port.removePart(id);
            collected.add(id);
            PrisonBuildableContent.Recipe owner=content.recipes.values().stream()
                .filter(r->r.parts.contains(id)).findFirst().get();
            int count=(int)owner.parts.stream().filter(collected::contains).count();
            events.add(new Event(player.id,receipt,"part_collected",id,owner.id,count,owner.parts.size()));
            for (PrisonBuildableContent.Recipe recipe : content.recipes.values())
              if (recipe.automatic && recipe.parts.contains(id) && collected.containsAll(recipe.parts)) {
                unlocked.add(recipe.id);
                events.add(new Event(player.id, receipt, "recipe_unlocked", recipe.id,recipe.id,recipe.parts.size(),recipe.parts.size()));
              }
          }

          public void rollback() {
            for (Map.Entry<Wallet, Long> balance : balances.entrySet())
              balance.getKey().rollback(balance.getValue());
            collected.remove(id);
            unlocked.clear();
            unlocked.addAll(oldUnlocks);
            while (events.size() > oldEvents) events.remove(events.size() - 1);
            port.restorePart(id);
          }
        });
  }

  public TransactionService.Receipt craft(UUID receipt, PlayerSession player, String id,
      boolean allowed) {
    return craft(receipt,player,id,null,allowed);
  }

  /** Bound worlds require a specific live reachable table, including at menu commit time. */
  public TransactionService.Receipt craft(UUID receipt,PlayerSession player,String id,
      String tableId,boolean allowed) {
    primary();
    PrisonBuildableContent.Recipe recipe = content.recipes.get(id);
    return transactions.execute(receipt, match + "/craft/" + player.id + "/" + id,
        player.wallet, 0, new TransactionService.Mutation() {
          int oldEvents;

          public ReasonCode validate() {
            ReasonCode guard = actor(player, allowed);
            if (guard != ReasonCode.OK) return guard;
            if (recipe == null || recipe.automatic) return ReasonCode.INVALID_TARGET;
            if (unlocked.contains(id)) return ReasonCode.ALREADY_OWNED;
            if (!collected.containsAll(recipe.parts)) return ReasonCode.NOT_READY;
            if(workbenches!=null) {
              ReasonCode access=workbenches.guard(player.feet(),tableId);
              if(access!=ReasonCode.OK) return access;
            }
            return port.craft(player, recipe);
          }

          public void commit() {
            oldEvents = events.size();
            unlocked.add(id);
            events.add(new Event(player.id, receipt, "recipe_unlocked", id,id,recipe.parts.size(),recipe.parts.size()));
          }

          public void rollback() {
            unlocked.remove(id);
            while (events.size() > oldEvents) events.remove(events.size() - 1);
          }
        });
  }

  public List<Event> drainEvents() {
    primary();
    List<Event> result = new ArrayList<>(events);
    events.clear();
    return Collections.unmodifiableList(result);
  }

  public void terminate() {
    primary();
    closed = true;
    events.clear();
    collected.clear();
    unlocked.clear();
  }
}
