/*
 * ReportDesk - Enterprise-grade player reporting and evidence system.
 * Copyright (C) 2026 William
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published
 * by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package com.reportdesk.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scheduler.BukkitWorker;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the Folia routing surfaces of {@link TaskScheduler}: region-scheduler method
 * resolution (the Runnable overload must win over the Callable one), argument construction, and
 * the offline-entity / offline-player fallback to the legacy scheduler. No live server is needed:
 * the Bukkit statics are either unbooted or probed with proxies, which keeps {@code isFolia}
 * false and routes everything through the legacy path.
 */
class TaskSchedulerTest {

  /** Exposes both Folia overloads: the Runnable and the Callable one. */
  public static final class DualOverloadRegionScheduler {

    public void runTaskForEntity(Plugin plugin, Entity entity, Callable<?> task) {}

    public void runTaskForEntity(Plugin plugin, Entity entity, Runnable task) {}
  }

  /** A hypothetical build that only offers the Callable overload. */
  public static final class CallableOnlyRegionScheduler {

    public void runTaskForEntity(Plugin plugin, Entity entity, Callable<?> task) {}
  }

  /** A legacy build that only offers the 2-argument form. */
  public static final class TwoArgRegionScheduler {

    public void runTaskForEntity(Entity entity, Runnable task) {}
  }

  /** A World-led 3-arg form, as exposed by region schedulers bound to a world. */
  public static final class WorldLedRegionScheduler {

    public void runTaskForEntity(org.bukkit.World world, Entity entity, Runnable task) {}
  }

  @Test
  void runnableOverloadWinsOverCallable() {

    Method resolved = TaskScheduler.findEntityTaskMethod(new DualOverloadRegionScheduler());

    assertNotNull(resolved);

    assertEquals(
        Runnable.class,
        resolved.getParameterTypes()[2],
        "the Runnable overload must be selected even when the Callable one is declared first");
  }

  @Test
  void callableOverloadIsAcceptedAsLooseFallback() {

    Method resolved = TaskScheduler.findEntityTaskMethod(new CallableOnlyRegionScheduler());

    assertNotNull(resolved, "builds exposing only the Callable form keep the legacy loose match");
  }

  @Test
  void twoArgFormFallsBack() {

    Method resolved = TaskScheduler.findEntityTaskMethod(new TwoArgRegionScheduler());

    assertNotNull(resolved);

    assertEquals(2, resolved.getParameterCount());

    assertEquals(Runnable.class, resolved.getParameterTypes()[1]);
  }

  @Test
  void unknownSchedulerResolvesToNull() {

    assertNull(TaskScheduler.findEntityTaskMethod(new Object()));
  }

  @Test
  void pluginLedArgsCarryThePlugin() {

    Plugin fakePlugin = proxyPlugin();

    TaskScheduler scheduler = new TaskScheduler(fakePlugin);

    Method method = TaskScheduler.findEntityTaskMethod(new DualOverloadRegionScheduler());

    Entity entity = entityProxy(false, null);

    Runnable task = () -> {};

    Object[] args = scheduler.buildRegionArgs(method, entity, task);

    assertEquals(3, args.length);

    assertSame(fakePlugin, args[0]);

    assertSame(entity, args[1]);

    assertSame(task, args[2]);
  }

  @Test
  void worldLedArgsCarryTheEntityWorld() {

    Plugin fakePlugin = proxyPlugin();

    TaskScheduler scheduler = new TaskScheduler(fakePlugin);

    Method method = TaskScheduler.findEntityTaskMethod(new WorldLedRegionScheduler());

    org.bukkit.World world = proxyWorld();

    Entity entity = entityProxy(true, world);

    Object[] args = scheduler.buildRegionArgs(method, entity, () -> {});

    assertEquals(3, args.length);

    assertSame(world, args[0]);

    assertSame(entity, args[1]);
  }

  @Test
  void twoArgArgsAreEntityAndTask() {

    TaskScheduler scheduler = new TaskScheduler(proxyPlugin());

    Method method = TaskScheduler.findEntityTaskMethod(new TwoArgRegionScheduler());

    Entity entity = entityProxy(true, null);

    Runnable task = () -> {};

    Object[] args = scheduler.buildRegionArgs(method, entity, task);

    assertEquals(2, args.length);

    assertSame(entity, args[0]);

    assertSame(task, args[1]);
  }

  @Test
  void nullOrInvalidEntityFallsBackToTheLegacyScheduler() {

    RecordingScheduler recording = new RecordingScheduler();

    installFakeServer(recording);

    TaskScheduler scheduler = new TaskScheduler(proxyPlugin());

    AtomicBoolean ran = new AtomicBoolean(false);

    // A null entity goes straight to the legacy path.
    scheduler.forEntity(null, () -> ran.set(true));

    assertTrue(recording.tookTask());

    recording.runLast();

    assertTrue(ran.get());

    recording.reset();

    ran.set(false);

    // An entity that reports isValid() == false (disconnected) is the same: no region call is
    // attempted, the legacy scheduler carries the task and its own isOnline() guard short-circuits.
    scheduler.forEntity(entityProxy(false, null), () -> ran.set(true));

    assertTrue(recording.tookTask());

    recording.runLast();

    assertTrue(ran.get());
  }

  @Test
  void offlinePlayerFallsBackToTheLegacyScheduler() {

    RecordingScheduler recording = new RecordingScheduler();

    installFakeServer(recording);

    TaskScheduler scheduler = new TaskScheduler(proxyPlugin());

    AtomicBoolean ran = new AtomicBoolean(false);

    scheduler.forPlayer(UUID.randomUUID(), () -> ran.set(true));

    assertTrue(recording.tookTask());

    recording.runLast();

    assertTrue(ran.get());
  }

  // -------------------------------------------------------------------
  // Fakes
  // -------------------------------------------------------------------

  private static Plugin proxyPlugin() {

    return (Plugin)
        Proxy.newProxyInstance(
            TaskSchedulerTest.class.getClassLoader(),
            new Class<?>[] {Plugin.class},
            (proxy, method, args) -> objectDefaults(proxy, method, args, "TaskSchedulerTest-plugin"));
  }

  private static org.bukkit.World proxyWorld() {

    return (org.bukkit.World)
        Proxy.newProxyInstance(
            TaskSchedulerTest.class.getClassLoader(),
            new Class<?>[] {org.bukkit.World.class},
            (proxy, method, args) -> objectDefaults(proxy, method, args, "TaskSchedulerTest-world"));
  }

  /**
   * A stand-in {@link Entity} backed by the {@link ArmorStand} interface (which extends
   * {@code LivingEntity} extends {@code Entity}); {@code isValid} and {@code getWorld} are
   * driven by the test, everything else returns null/defaults.
   */
  private static Entity entityProxy(boolean valid, org.bukkit.World world) {

    return (Entity)
        Proxy.newProxyInstance(
            TaskSchedulerTest.class.getClassLoader(),
            new Class<?>[] {ArmorStand.class},
            (proxy, method, args) -> {
              switch (method.getName()) {
                case "isValid":
                  return valid;
                case "getWorld":
                  return world;
                case "getUniqueId":
                  return new UUID(0L, 0L);
                default:
                  return objectDefaults(proxy, method, args, "proxy-entity");
              }
            });
  }

  // Bukkit.setServer refuses to redefine an already-installed singleton, so the fake server is
  // created once and its scheduler delegates to whatever recorder the current test installed.
  private static final AtomicReference<RecordingScheduler> ACTIVE_SCHEDULER = new AtomicReference<>();

  private static volatile boolean fakeServerInstalled;

  /** Installs a proxy {@link Server} that hands {@code getScheduler()} to {@code recording} and
   *  reports no online players. */
  private static void installFakeServer(RecordingScheduler recording) {

    ACTIVE_SCHEDULER.set(recording);

    if (fakeServerInstalled) {

      return;
    }

    Server server =
        (Server)
            Proxy.newProxyInstance(
                TaskSchedulerTest.class.getClassLoader(),
                new Class<?>[] {Server.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "getScheduler":
                      RecordingScheduler active = ACTIVE_SCHEDULER.get();
                      return active == null ? null : active;
                    case "getPlayer":
                      return null;
                    case "getOnlinePlayers":
                      return Collections.emptySet();
                    case "getConsoleSender":
                      return null;
                    // Bukkit.setServer logs through the server logger; never null.
                    case "getLogger":
                      return java.util.logging.Logger.getLogger("TaskSchedulerTest");
                    default:
                      return objectDefaults(proxy, method, args, "TaskSchedulerTest-server");
                  }
                });

    try {

      Bukkit.setServer(server);

    } catch (RuntimeException ignored) {

      // The singleton may already hold a partially installed server from a previous test; the
      // ACTIVE_SCHEDULER indirection keeps the current recorder wired in either case.
    }

    fakeServerInstalled = true;
  }

  private static Object objectDefaults(Object proxy, Method method, Object[] args, String name) {

    switch (method.getName()) {
      case "hashCode":
        return System.identityHashCode(proxy);
      case "equals":
        return proxy == args[0];
      case "toString":
        return name;
      default:
        return null;
    }
  }

  /**
   * A {@link BukkitScheduler} proxy that records the last task handed to {@code runTask(Plugin,
   * Runnable)} so the test can drive it manually. Every other method is a no-op.
   */
  private static final class RecordingScheduler implements BukkitScheduler {

    private final AtomicReference<Runnable> last = new AtomicReference<>();

    private final AtomicBoolean tookTask = new AtomicBoolean(false);

    boolean tookTask() {

      return tookTask.get();
    }

    void runLast() {

      Runnable task = last.getAndSet(null);

      tookTask.set(false);

      if (task != null) {

        task.run();
      }
    }

    void reset() {

      last.set(null);

      tookTask.set(false);
    }

    @Override
    public BukkitTask runTask(Plugin plugin, Runnable task) {

      last.set(task);

      tookTask.set(true);

      return null;
    }

    @Override
    public void runTask(Plugin plugin, java.util.function.Consumer<BukkitTask> task) {}

    @Override
    public BukkitTask runTask(Plugin plugin, org.bukkit.scheduler.BukkitRunnable task) {

      return null;
    }

    @Override
    public BukkitTask runTaskLater(Plugin plugin, Runnable task, long delay) {

      return null;
    }

    @Override
    public void runTaskLater(
        Plugin plugin, java.util.function.Consumer<BukkitTask> task, long delay) {}

    @Override
    public BukkitTask runTaskLater(Plugin plugin, org.bukkit.scheduler.BukkitRunnable task, long delay) {

      return null;
    }

    @Override
    public BukkitTask runTaskAsynchronously(Plugin plugin, Runnable task) {

      return null;
    }

    @Override
    public void runTaskAsynchronously(
        Plugin plugin, java.util.function.Consumer<BukkitTask> task) {}

    @Override
    public BukkitTask runTaskAsynchronously(
        Plugin plugin, org.bukkit.scheduler.BukkitRunnable task) {

      return null;
    }

    @Override
    public BukkitTask runTaskLaterAsynchronously(Plugin plugin, Runnable task, long delay) {

      return null;
    }

    @Override
    public void runTaskLaterAsynchronously(
        Plugin plugin, java.util.function.Consumer<BukkitTask> task, long delay) {}

    @Override
    public BukkitTask runTaskLaterAsynchronously(
        Plugin plugin, org.bukkit.scheduler.BukkitRunnable task, long delay) {

      return null;
    }

    @Override
    public BukkitTask runTaskTimer(Plugin plugin, Runnable task, long period, long delay) {

      return null;
    }

    @Override
    public void runTaskTimer(
        Plugin plugin, java.util.function.Consumer<BukkitTask> task, long period, long delay) {}

    @Override
    public BukkitTask runTaskTimer(
        Plugin plugin, org.bukkit.scheduler.BukkitRunnable task, long period, long delay) {

      return null;
    }

    @Override
    public BukkitTask runTaskTimerAsynchronously(
        Plugin plugin, Runnable task, long period, long delay) {

      return null;
    }

    @Override
    public void runTaskTimerAsynchronously(
        Plugin plugin, java.util.function.Consumer<BukkitTask> task, long period, long delay) {}

    @Override
    public BukkitTask runTaskTimerAsynchronously(
        Plugin plugin, org.bukkit.scheduler.BukkitRunnable task, long period, long delay) {

      return null;
    }

    @Override
    public int scheduleSyncDelayedTask(Plugin plugin, Runnable task, long delay) {

      return 0;
    }

    @Override
    public int scheduleSyncDelayedTask(Plugin plugin, org.bukkit.scheduler.BukkitRunnable task, long delay) {

      return 0;
    }

    @Override
    public int scheduleSyncDelayedTask(Plugin plugin, Runnable task) {

      return 0;
    }

    @Override
    public int scheduleSyncDelayedTask(Plugin plugin, org.bukkit.scheduler.BukkitRunnable task) {

      return 0;
    }

    @Override
    public int scheduleSyncRepeatingTask(
        Plugin plugin, Runnable task, long period, long delay) {

      return 0;
    }

    @Override
    public int scheduleSyncRepeatingTask(
        Plugin plugin, org.bukkit.scheduler.BukkitRunnable task, long period, long delay) {

      return 0;
    }

    @Override
    public int scheduleAsyncDelayedTask(Plugin plugin, Runnable task, long delay) {

      return 0;
    }

    @Override
    public int scheduleAsyncDelayedTask(Plugin plugin, Runnable task) {

      return 0;
    }

    @Override
    public int scheduleAsyncRepeatingTask(
        Plugin plugin, Runnable task, long period, long delay) {

      return 0;
    }

    @Override
    public <T> java.util.concurrent.Future<T> callSyncMethod(
        Plugin plugin, java.util.concurrent.Callable<T> task) {

      return null;
    }

    @Override
    public void cancelTask(int taskId) {}

    @Override
    public void cancelTasks(Plugin plugin) {}

    @Override
    public boolean isCurrentlyRunning(int taskId) {

      return false;
    }

    @Override
    public boolean isQueued(int taskId) {

      return false;
    }

    @Override
    public List<BukkitWorker> getActiveWorkers() {

      return List.of();
    }

    @Override
    public List<BukkitTask> getPendingTasks() {

      return List.of();
    }
  }
}
