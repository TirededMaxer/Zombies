import java.lang.instrument.Instrumentation;
import java.lang.management.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Private wall-clock stack sampler. Sleeping samples are excluded from hotspot counts. */
public final class ServerSampler {
  public static void premain(String output, Instrumentation instrumentation) {
    Thread sampler = new Thread(() -> {
      ThreadMXBean threads = ManagementFactory.getThreadMXBean();
      long server = -1;
      Map<String, Long> stacks = new TreeMap<>();
      long captured = 0, runnable = 0, lastWrite = 0;
      while (true) {
        try {
          if (server < 0) {
            for (ThreadInfo thread : threads.getThreadInfo(threads.getAllThreadIds()))
              if (thread != null && thread.getThreadName().equals("Server thread")) server = thread.getThreadId();
          }
          ThreadInfo sample = server < 0 ? null : threads.getThreadInfo(server, 128);
          if (sample != null) {
            captured++;
            if (sample.getThreadState() == Thread.State.RUNNABLE) {
              runnable++;
              StringBuilder key = new StringBuilder();
              for (StackTraceElement frame : sample.getStackTrace()) key.append(frame.getClassName()).append('.').append(frame.getMethodName()).append(';');
              String stack = key.toString();
              stacks.put(stack, stacks.getOrDefault(stack, 0L) + 1);
            }
          }
          if (System.currentTimeMillis() - lastWrite > 10000) {
            StringBuilder report = new StringBuilder("captured\t" + captured + "\nrunnable\t" + runnable + "\n");
            for (Map.Entry<String, Long> entry : stacks.entrySet()) report.append(entry.getValue()).append('\t').append(entry.getKey()).append('\n');
            Files.write(Paths.get(output), report.toString().getBytes(StandardCharsets.UTF_8));
            lastWrite = System.currentTimeMillis();
          }
          Thread.sleep(5);
        } catch (Exception failure) { throw new IllegalStateException(failure); }
      }
    }, "Private CPU sampler");
    sampler.setDaemon(true);
    sampler.start();
  }
}
