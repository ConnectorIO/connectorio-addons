/*
 * Copyright (C) 2026-2026 ConnectorIO Sp. z o.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package org.connectorio.addons.profile.timer.internal;

import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.connectorio.addons.profile.timer.DebounceManager;
import org.openhab.core.config.core.Configuration;
import org.openhab.core.thing.profiles.ProfileCallback;
import org.openhab.core.thing.profiles.ProfileContext;
import org.openhab.core.thing.profiles.ProfileTypeUID;
import org.openhab.core.thing.profiles.StateProfile;
import org.openhab.core.types.Command;
import org.openhab.core.types.State;
import org.openhab.core.types.Type;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Anti-flicker profile which holds (or blocks) a given value received from handler for configured period of time.
 *
 * When no value is configured, every value is considered a matching one. Communication from item towards handler is
 * not affected.
 */
class HoldProfile implements StateProfile {

  enum Mode {
    PASS, BLOCK
  }

  private final Logger logger = LoggerFactory.getLogger(HoldProfile.class);

  private final ProfileCallback callback;
  private final DebounceManager debounceManager;
  private final Mode mode;
  private final String value;
  private final long delay;
  private final TimeUnit unit;

  // guarded by this
  private ScheduledFuture<?> timer;
  private Runnable pending;
  private long generation;

  HoldProfile(ProfileCallback callback, ProfileContext context, DebounceManager debounceManager) {
    this.callback = callback;
    this.debounceManager = debounceManager;

    Configuration configuration = context.getConfiguration();
    this.delay = Long.parseLong(String.valueOf(configuration.get("delay")));
    this.unit = TimeUnit.valueOf(String.valueOf(configuration.get("unit")));
    Object mode = configuration.get("mode");
    this.mode = mode == null ? Mode.PASS : Mode.valueOf(mode.toString().trim().toUpperCase());
    Object value = configuration.get("value");
    this.value = value == null || value.toString().trim().isEmpty() ? null : value.toString().trim();
  }

  @Override
  public ProfileTypeUID getProfileTypeUID() {
    return TimerProfiles.HOLD;
  }

  @Override
  public void onStateUpdateFromItem(State state) {
    // same as system default profile - item state updates are not forwarded to handler
  }

  @Override
  public void onCommandFromItem(Command command) {
    callback.handleCommand(command);
  }

  @Override
  public void onCommandFromHandler(Command command) {
    receive(command, () -> callback.sendCommand(command));
  }

  @Override
  public void onStateUpdateFromHandler(State state) {
    receive(state, () -> callback.sendUpdate(state));
  }

  private synchronized void receive(Type type, Runnable forward) {
    boolean matches = matches(type);
    if (mode == Mode.PASS) {
      if (matches) {
        // forward and (re)start hold period, anything received earlier is superseded by this value
        cancel();
        pending = null;
        forward.run();
        timer = schedule();
      } else if (timer != null) {
        logger.debug("Holding back {} until hold period of {} {} elapses", type, delay, unit);
        pending = forward;
      } else {
        forward.run();
      }
      return;
    }

    // BLOCK mode
    if (matches) {
      if (timer == null) {
        timer = schedule();
      }
      // keep most recent matching value, without extending time window
      logger.debug("Blocking {} for {} {}", type, delay, unit);
      pending = forward;
    } else {
      if (timer != null) {
        logger.debug("Discarding blocked value, received {} within block period", type);
      }
      cancel();
      pending = null;
      forward.run();
    }
  }

  private ScheduledFuture<?> schedule() {
    long current = ++generation;
    return debounceManager.schedule(() -> release(current), delay, unit);
  }

  private synchronized Object release(long expected) {
    if (expected != generation) {
      // timer got cancelled or replaced while it was about to fire
      return null;
    }
    timer = null;
    Runnable action = pending;
    pending = null;
    if (action != null) {
      action.run();
    }
    return null;
  }

  private void cancel() {
    generation++;
    if (timer != null) {
      timer.cancel(false);
      timer = null;
    }
  }

  private boolean matches(Type type) {
    if (value == null) {
      return true;
    }
    return value.equals(type.toFullString()) || value.equals(type.toString());
  }

}
