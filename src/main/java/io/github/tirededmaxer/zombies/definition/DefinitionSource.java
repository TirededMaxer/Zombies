package io.github.tirededmaxer.zombies.definition;

import java.io.*;

public interface DefinitionSource {
  InputStream open(String resourcePath) throws IOException;

  static DefinitionSource classpath(ClassLoader loader) {
    return path -> {
      InputStream in = loader.getResourceAsStream(path);
      if (in == null) throw new FileNotFoundException(path);
      return in;
    };
  }
}
