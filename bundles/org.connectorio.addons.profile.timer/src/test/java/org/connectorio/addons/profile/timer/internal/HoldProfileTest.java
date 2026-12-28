/*
 * Copyright (C) 2019-2021 ConnectorIO Sp. z o.o.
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

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.connectorio.addons.profile.timer.DebounceManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openhab.core.config.core.Configuration;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.library.types.OpenClosedType;
import org.openhab.core.thing.profiles.ProfileCallback;
import org.openhab.core.thing.profiles.ProfileContext;

/**
 * Test of hold (anti-flicker) profile.
 */
@ExtendWith(MockitoExtension.class)
class HoldProfileTest {

  @Mock
  ProfileCallback callback;
  @Mock
  ProfileContext context;

  private final ManualDebounceManager manager = new ManualDebounceManager();

  @Test
  void passModeForwardsMatchingValueAndHoldsOthers() throws Exception {
    HoldProfile profile = profile("PASS", "OPEN");

    profile.onStateUpdateFromHandler(OpenClosedType.OPEN);
    verify(callback).sendUpdate(OpenClosedType.OPEN);

    profile.onStateUpdateFromHandler(OpenClosedType.CLOSED);
    verifyNoMoreInteractions(callback);

    manager.fire();
    verify(callback).sendUpdate(OpenClosedType.CLOSED);
    verifyNoMoreInteractions(callback);
  }

  @Test
  void passModeRestartsPeriodOnRepeatedValue() throws Exception {
    HoldProfile profile = profile("PASS", "OPEN");

    profile.onStateUpdateFromHandler(OpenClosedType.OPEN);
    profile.onStateUpdateFromHandler(OpenClosedType.CLOSED);
    profile.onStateUpdateFromHandler(OpenClosedType.OPEN);
    profile.onStateUpdateFromHandler(OpenClosedType.CLOSED);

    // first timer was cancelled, its late execution must have no effect
    manager.fire(0);
    verify(callback, times(2)).sendUpdate(OpenClosedType.OPEN);
    verifyNoMoreInteractions(callback);

    manager.fire(1);
    verify(callback).sendUpdate(OpenClosedType.CLOSED);
    verifyNoMoreInteractions(callback);
  }

  @Test
  void passModeForwardsNonMatchingValueWhenNotHolding() {
    HoldProfile profile = profile("PASS", "OPEN");

    profile.onStateUpdateFromHandler(OpenClosedType.CLOSED);
    verify(callback).sendUpdate(OpenClosedType.CLOSED);
    verifyNoMoreInteractions(callback);
  }

  @Test
  void passModeWithoutPendingValueReleasesSilently() throws Exception {
    HoldProfile profile = profile("PASS", "ON");

    profile.onCommandFromHandler(OnOffType.ON);
    verify(callback).sendCommand(OnOffType.ON);

    manager.fire();
    verifyNoMoreInteractions(callback);
  }

  @Test
  void blockModeForwardsStableValue() throws Exception {
    HoldProfile profile = profile("BLOCK", "ON");

    profile.onStateUpdateFromHandler(OnOffType.ON);
    verifyNoInteractions(callback);

    manager.fire();
    verify(callback).sendUpdate(OnOffType.ON);
    verifyNoMoreInteractions(callback);
  }

  @Test
  void blockModeDiscardsFlickeringValue() throws Exception {
    HoldProfile profile = profile("BLOCK", "ON");

    profile.onStateUpdateFromHandler(OnOffType.ON);
    profile.onStateUpdateFromHandler(OnOffType.OFF);
    verify(callback).sendUpdate(OnOffType.OFF);

    manager.fire();
    verifyNoMoreInteractions(callback);
  }

  @Test
  void emptyValueMatchesEverything() throws Exception {
    HoldProfile profile = profile("BLOCK", "");

    profile.onStateUpdateFromHandler(OnOffType.ON);
    profile.onStateUpdateFromHandler(OnOffType.OFF);
    verifyNoInteractions(callback);

    manager.fire();
    verify(callback).sendUpdate(OnOffType.OFF);
    verifyNoMoreInteractions(callback);
  }

  @Test
  void commandsFromItemArePassedThrough() {
    HoldProfile profile = profile("BLOCK", "ON");

    profile.onCommandFromItem(OnOffType.ON);
    profile.onStateUpdateFromItem(OnOffType.OFF);
    verify(callback).handleCommand(OnOffType.ON);
    verifyNoMoreInteractions(callback);
  }

  private HoldProfile profile(String mode, String value) {
    Map<String, Object> cfgMap = new HashMap<>();
    cfgMap.put("mode", mode);
    cfgMap.put("value", value);
    cfgMap.put("delay", "5");
    cfgMap.put("unit", TimeUnit.SECONDS.name());
    when(context.getConfiguration()).thenReturn(new Configuration(cfgMap));
    return new HoldProfile(callback, context, manager);
  }

  static class ManualDebounceManager implements DebounceManager {

    private final List<Callable<?>> actions = new ArrayList<>();

    @Override
    @SuppressWarnings("unchecked")
    public <T> ScheduledFuture<T> schedule(Callable<T> action, long delay, TimeUnit unit) {
      actions.add(action);
      return mock(ScheduledFuture.class);
    }

    @Override
    public ScheduledFuture<?> scheduleFixed(Runnable action, long initialDelay, long period, TimeUnit unit) {
      throw new UnsupportedOperationException();
    }

    void fire() throws Exception {
      fire(actions.size() - 1);
    }

    void fire(int index) throws Exception {
      actions.get(index).call();
    }
  }

}
