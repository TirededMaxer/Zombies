// Derived from Revere Group Alley 2.2.15; CC BY-NC-SA 4.0. Original authors retained.
package dev.revere.alley.library.assemble;

import dev.revere.alley.common.logger.Logger;
import org.bukkit.ChatColor;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;
import local.practicebridge.PracticeBridge;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import java.util.Collections;
import java.util.List;

public class AssembleThread extends Thread {
    private final AssembleServiceImpl assembleServiceImpl;
    private final BukkitTask task;

    /**
     * Assemble Thread.
     *
     * @param assembleServiceImpl instance.
     */
    AssembleThread(AssembleServiceImpl assembleServiceImpl) {
        this.assembleServiceImpl = assembleServiceImpl;
        this.task = Bukkit.getScheduler().runTaskTimer(assembleServiceImpl.getPlugin(), this::tick, 1L, assembleServiceImpl.getTicks());
    }

    // The original thread changed Bukkit scoreboards asynchronously. Keep the existing
    // service lifecycle while performing scoreboard changes on the server thread.
    @Override
    public void run() { /* Updates are scheduled on the Bukkit server thread. */ }

    @Override
    public void interrupt() { task.cancel(); super.interrupt(); }

    private void tick() {
        for (Player player : this.assembleServiceImpl.getPlugin().getServer().getOnlinePlayers()) {
            try {
                if (PracticeBridge.isZombies(player)) continue;
                AssembleBoard board = this.assembleServiceImpl.getBoards().get(player.getUniqueId());
                if (board == null) continue;

                Scoreboard scoreboard = board.getScoreboard();
                Objective objective = board.getObjective();
                if (scoreboard == null || objective == null) continue;

                String title = ChatColor.translateAlternateColorCodes('&', this.assembleServiceImpl.getAdapter().getTitle(player));

                if (!objective.getDisplayName().equals(title)) {
                    objective.setDisplayName(title);
                }

                List<String> newLines = this.assembleServiceImpl.getAdapter().getLines(player);
                if (newLines == null || newLines.isEmpty()) {
                    board.getEntries().forEach(AssembleBoardEntry::remove);
                    board.getEntries().clear();
                } else {
                    if (newLines.size() > 15) {
                        newLines = newLines.subList(0, 15);
                    }

                    if (!this.assembleServiceImpl.getAssembleStyle().isDescending()) {
                        Collections.reverse(newLines);
                    }

                    if (board.getEntries().size() > newLines.size()) {
                        for (int i = newLines.size(); i < board.getEntries().size(); i++) {
                            AssembleBoardEntry entry = board.getEntryAtPosition(i);

                            if (entry != null) {
                                entry.remove();
                            }
                        }
                    }

                    int cache = this.assembleServiceImpl.getAssembleStyle().getStartNumber();
                    for (int i = 0; i < newLines.size(); i++) {
                        AssembleBoardEntry entry = board.getEntryAtPosition(i);

                        String line = ChatColor.translateAlternateColorCodes('&', newLines.get(i));
                        if (entry == null) {
                            entry = new AssembleBoardEntry(board, line, i);
                        }

                        entry.setText(line);
                        entry.setup();
                        entry.send(
                                this.assembleServiceImpl.getAssembleStyle().isDescending() ? cache-- : cache++
                        );
                    }
                }

                if (player.getScoreboard() != scoreboard && !assembleServiceImpl.isHook()) {
                    player.setScoreboard(scoreboard);
                }
            } catch (Exception exception) {
                exception.printStackTrace();
                throw new AssembleException("There was an error updating " + player.getName() + "'s scoreboard.");
            }
        }
    }
}
