package io.github.tirededmaxer.zombies.definition;

public final class DefinitionException extends RuntimeException {
  public DefinitionException(String path, String message) {
    super(path + ": " + message);
  }

  public DefinitionException(String path, String message, Throwable cause) {
    super(path + ": " + message, cause);
  }
}
