/*
 * Copyright (C) 2023-2023 ConnectorIO Sp. z o.o.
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
package org.connectorio.addons.binding.wmbus.internal.dispatch;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.connectorio.addons.binding.wmbus.dispatch.WMBusMessageDispatcher;
import org.connectorio.addons.binding.wmbus.dispatch.WMBusMessageListener;
import org.connectorio.pdk.mbus.MBusAddress;
import org.connectorio.pdk.mbus.MBusResult;
import org.connectorio.pdk.mbus.decoder.MBusTelegram;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DefaultWMBusMessageDispatcher implements WMBusMessageDispatcher {

  private final Logger logger = LoggerFactory.getLogger(DefaultWMBusMessageDispatcher.class);
  private final Map<Long, List<WMBusMessageListener>> listeners = new ConcurrentHashMap<>();

  @Override
  public void dispatch(MBusTelegram telegram) {
    logger.debug("Received telegram from {}", telegram.getAddress());
    for (WMBusMessageListener listener : listeners(WMBusMessageListener.WILDCARD_ADDRESS.toLong())) {
      listener.onMessage(telegram);
    }
    for (WMBusMessageListener listener : listeners(telegram.getAddress().toLong())) {
      listener.onMessage(telegram);
    }
  }

  @Override
  public void reject(MBusResult result, MBusAddress sender) {
    logger.debug("Could not decode message from {}: {}", sender, result);
    for (WMBusMessageListener listener : listeners(WMBusMessageListener.WILDCARD_ADDRESS.toLong())) {
      listener.onRejected(result, sender);
    }
    for (WMBusMessageListener listener : listeners(sender.toLong())) {
      listener.onRejected(result, sender);
    }
  }

  @Override
  public void attach(WMBusMessageListener listener) {
    MBusAddress address = listener.getAddress();
    listeners.computeIfAbsent(address.toLong(), key -> new CopyOnWriteArrayList<>()).add(listener);
    logger.info("Registered message listener for address {}", address);
  }

  @Override
  public void detach(WMBusMessageListener listener) {
    MBusAddress address = listener.getAddress();
    List<WMBusMessageListener> registered = listeners.get(address.toLong());
    if (registered != null && registered.remove(listener)) {
      logger.info("Removed message listener for address {}", address);
      listeners.computeIfPresent(address.toLong(), (key, value) -> value.isEmpty() ? null : value);
    }
  }

  private List<WMBusMessageListener> listeners(long address) {
    return listeners.getOrDefault(address, List.of());
  }

}
