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
package org.connectorio.addons.binding.wmbus.internal.handler;

import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import org.connectorio.addons.binding.wmbus.internal.config.TcpBridgeConfig;
import org.connectorio.addons.binding.wmbus.internal.discovery.DiscoveryCoordinator;
import org.connectorio.addons.io.transport.mbus.TcpTransport;
import org.connectorio.pdk.mbus.wireless.WMBusTransport;
import org.openhab.core.thing.Bridge;

public class WMBusTcpBridgeHandler extends WMBusBridgeBaseHandler<TcpBridgeConfig> {

  public WMBusTcpBridgeHandler(Bridge bridge, DiscoveryCoordinator discoveryCoordinator) {
    super(bridge, discoveryCoordinator);
  }

  @Override
  protected WMBusTransport createTransport() {
    TcpBridgeConfig config = getConfigAs(TcpBridgeConfig.class);
    if (config.hostAddress == null || config.hostAddress.trim().isEmpty()) {
      throw new IllegalArgumentException("Missing host address");
    }
    if (config.port <= 0) {
      throw new IllegalArgumentException("Missing port number");
    }
    int timeout = (int) TimeUnit.SECONDS.toMillis(config.connectionTimeout > 0 ? config.connectionTimeout : 10);
    TcpTransport port = new TcpTransport(config.hostAddress.trim(), config.port, timeout);
    return transportFactory.create(config, port, Function.identity());
  }

}
