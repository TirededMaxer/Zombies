package io.github.tirededmaxer.zombies.economy;

import io.github.tirededmaxer.zombies.core.*;
import java.util.*;

/** Per-arena instance, used on one owner thread. Callbacks must never publish before return. */
public final class TransactionService {
  public interface Mutation {
    ReasonCode validate();

    void commit();

    void rollback();
  }

  public static final class Receipt {
    public final UUID id;
    public final String fingerprint;
    public final ReasonCode reason;
    public final long chargedGold, balanceAfter, revision;

    Receipt(
        UUID id, String fingerprint, ReasonCode reason, long charged, long after, long revision) {
      this.id = id;
      this.fingerprint = fingerprint;
      this.reason = reason;
      chargedGold = charged;
      balanceAfter = after;
      this.revision = revision;
    }

    public boolean accepted() {
      return reason == ReasonCode.OK;
    }
  }

  private final Thread owner = Thread.currentThread();
  private final Map<UUID, Receipt> receipts = new LinkedHashMap<>();
  private final Map<UUID, Wallet> accounts = new HashMap<>();
  private long revision;

  public long revision() {
    return revision;
  }

  public Collection<Receipt> receipts() {
    return Collections.unmodifiableCollection(receipts.values());
  }

  public Receipt execute(
      UUID id, String fingerprint, Wallet wallet, long price, Mutation mutation) {
    Checks.require(Thread.currentThread() == owner, "transaction on non-owner thread");
    Objects.requireNonNull(id);
    Objects.requireNonNull(fingerprint);
    Objects.requireNonNull(wallet);
    Objects.requireNonNull(mutation);
    Checks.nonnegative(price, "price");
    Receipt old = receipts.get(id);
    if (old != null) {
      if (accounts.get(id) != wallet || !old.fingerprint.equals(fingerprint))
        return new Receipt(
            id, fingerprint, ReasonCode.STALE_SESSION, 0, wallet.balance(), revision);
      return old;
    }
    accounts.put(id, wallet);
    long nextRevision = Math.addExact(revision, 1);
    ReasonCode reason = mutation.validate();
    if (reason != ReasonCode.OK) return remember(id, fingerprint, reason, 0, wallet.balance());
    long before = wallet.balance();
    if (!wallet.debit(price))
      return remember(id, fingerprint, ReasonCode.INSUFFICIENT_GOLD, 0, before);
    try {
      mutation.commit();
      revision = nextRevision;
      return remember(id, fingerprint, ReasonCode.OK, price, wallet.balance());
    } catch (RuntimeException e) {
      wallet.rollback(before);
      try {
        mutation.rollback();
      } catch (RuntimeException rollback) {
        e.addSuppressed(rollback);
        throw new TransactionFault("effect rollback failed; arena must abort", e);
      }
      return remember(id, fingerprint, ReasonCode.TECHNICAL_ERROR, 0, before);
    }
  }

  private Receipt remember(UUID id, String fp, ReasonCode reason, long charged, long after) {
    Receipt r = new Receipt(id, fp, reason, charged, after, revision);
    receipts.put(id, r);
    return r;
  }

  public static final class TransactionFault extends RuntimeException {
    public TransactionFault(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
