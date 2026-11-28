package io.github.tirededmaxer.zombies.core;

public final class ArenaClock {
  private long serviceTick, simulationTick, roundTick, stateAge;

  public long serviceTick() {
    return serviceTick;
  }

  public long simulationTick() {
    return simulationTick;
  }

  public long roundTick() {
    return roundTick;
  }

  public long stateAge() {
    return stateAge;
  }

  public void service() {
    serviceTick = Math.addExact(serviceTick, 1);
  }

  public void finish(boolean simulated, boolean roundActive, boolean paused) {
    if (paused) return;
    stateAge++;
    if (simulated) simulationTick++;
    if (roundActive) roundTick++;
  }

  public void enterState() {
    stateAge = 0;
  }

  public void restoreStateAge(long age) {
    stateAge = Checks.nonnegative(age, "state age");
  }

  public void startRound() {
    roundTick = 0;
    stateAge = 0;
  }
}
