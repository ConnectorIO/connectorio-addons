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
package org.connectorio.addons.binding.mbus.internal.handler;

import java.io.IOException;
import java.util.Collection;
import java.util.Collections;
import java.util.concurrent.CompletableFuture;
import org.connectorio.addons.binding.handler.GenericBridgeHandlerBase;
import org.connectorio.addons.binding.mbus.config.BridgeConfig;
import org.connectorio.addons.binding.mbus.internal.discovery.DiscoveryCoordinator;
import org.connectorio.addons.binding.mbus.internal.discovery.MBusDiscoveryService;
import org.connectorio.pdk.mbus.security.MBusKeyStore;
import org.connectorio.pdk.mbus.transport.MBusTransport;
import org.connectorio.pdk.mbus.wired.MBusMaster;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.binding.ThingHandlerService;
import org.openhab.core.types.Command;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public abstract class MBusBridgeBaseHandler<C extends BridgeConfig> extends GenericBridgeHandlerBase<C>
  implements MBusBridgeHandler<C> {

  private final Logger logger = LoggerFactory.getLogger(getClass());

  private CompletableFuture<MBusMaster> connection = new CompletableFuture<>();

  protected final DiscoveryCoordinator discoveryCoordinator;

  public MBusBridgeBaseHandler(Bridge bridge, DiscoveryCoordinator discoveryCoordinator) {
    super(bridge);
    this.discoveryCoordinator = discoveryCoordinator;
  }

  @Override
  public void initialize() {
    MBusTransport transport;
    try {
      transport = createTransport();
    } catch (IllegalArgumentException e) {
      updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_ERROR, e.getMessage());
      return;
    }

    CompletableFuture<MBusMaster> connection = new CompletableFuture<>();
    this.connection = connection;
    scheduler.execute(() -> {
      MBusMaster master = new MBusMaster(transport, new MBusKeyStore());
      try {
        master.open();
        connection.complete(master);
        updateStatus(ThingStatus.ONLINE);
      } catch (IOException e) {
        logger.error("Could not open M-Bus connection {}", transport, e);
        updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.COMMUNICATION_ERROR, "Could not open connection: " + e.getMessage());
        connection.completeExceptionally(e);
      }
    });
  }

  @Override
  public void dispose() {
    MBusMaster master = connection.getNow(null);
    if (master != null) {
      try {
        master.close();
      } catch (Exception e) {
        logger.error("Failed to close M-Bus connection", e);
      }
    }
    connection.cancel(false);
  }

  /**
   * Creates transport for bridge configuration.
   *
   * @throws IllegalArgumentException when configuration is not valid.
   */
  protected abstract MBusTransport createTransport();

  @Override
  public void handleCommand(ChannelUID channelUID, Command command) {

  }

  @Override
  public CompletableFuture<MBusMaster> getConnection() {
    return connection;
  }

  public CompletableFuture<DiscoveryCoordinator> getDiscoveryCoordinator() {
    return connection.thenApply(connection -> this.discoveryCoordinator);
  }

  @Override
  public Collection<Class<? extends ThingHandlerService>> getServices() {
    return getBridgeConfig().filter(cfg -> cfg.discoveryMethod != null)
      .map(cfg -> Collections.<Class<? extends ThingHandlerService>>singleton(MBusDiscoveryService.class))
      .orElse(Collections.emptySet());
  }

}
