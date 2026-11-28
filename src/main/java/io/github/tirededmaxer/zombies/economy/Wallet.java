package io.github.tirededmaxer.zombies.economy;

import io.github.tirededmaxer.zombies.core.Checks;

public final class Wallet {
  private long balance;

  public Wallet(long initial) {
    balance = Checks.nonnegative(initial, "balance");
  }

  public long balance() {
    return balance;
  }

  public void credit(long amount) {
    Checks.nonnegative(amount, "credit");
    balance = Math.addExact(balance, amount);
  }

  boolean debit(long amount) {
    Checks.nonnegative(amount, "price");
    if (amount > balance) return false;
    balance -= amount;
    return true;
  }

  void rollback(long before) {
    balance = before;
  }
}
