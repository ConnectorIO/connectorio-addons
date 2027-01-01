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

import java.io.IOException;
import java.util.Collection;
import java.util.Collections;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.connectorio.addons.binding.handler.GenericBridgeHandlerBase;
import org.connectorio.addons.binding.wmbus.dispatch.WMBusMessageDispatcher;
import org.connectorio.addons.binding.wmbus.internal.config.BridgeConfig;
import org.connectorio.addons.binding.wmbus.internal.discovery.DiscoveryCoordinator;
import org.connectorio.addons.binding.wmbus.internal.discovery.WMBusDiscoveryService;
import org.connectorio.addons.binding.wmbus.internal.dispatch.DefaultWMBusMessageDispatcher;
import org.connectorio.pdk.mbus.MBusAddress;
import org.connectorio.pdk.mbus.MBusHandler;
import org.connectorio.pdk.mbus.MBusResult;
import org.connectorio.pdk.mbus.decoder.MBusTelegram;
import org.connectorio.pdk.mbus.security.MBusKeyStore;
import org.connectorio.pdk.mbus.wireless.WMBusReceiver;
import org.connectorio.pdk.mbus.wireless.WMBusTransport;
import org.openhab.core.thing.Bridge;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.binding.ThingHandlerService;
import org.openhab.core.types.Command;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public abstract class WMBusBridgeBaseHandler<C extends BridgeConfig> extends GenericBridgeHandlerBase<C>
  implements WMBusBridgeHandler<C>, MBusHandler {

  private static final long RECONNECT_DELAY = 5L;

  private final Logger logger = LoggerFactory.getLogger(getClass());
  private final MBusKeyStore keyStore = new MBusKeyStore();
  private final DefaultWMBusMessageDispatcher messageDispatcher = new DefaultWMBusMessageDispatcher();
  private final CompletableFuture<WMBusMessageDispatcher> dispatcher = new CompletableFuture<>();
  protected final WMBusTransportFactory transportFactory = new WMBusTransportFactory();
  protected final DiscoveryCoordinator discoveryCoordinator;

  private volatile WMBusTransport transport;
  private volatile WMBusReceiver receiver;
  private volatile boolean disposed;

  public WMBusBridgeBaseHandler(Bridge bridge, DiscoveryCoordinator discoveryCoordinator) {
    super(bridge);
    this.discoveryCoordinator = discoveryCoordinator;
  }

  @Override
  public void initialize() {
    disposed = false;
    updateStatus(ThingStatus.UNKNOWN);
    scheduler.execute(this::connect);
  }

  private void connect() {
    if (disposed) {
      return;
    }
    WMBusTransport transport;
    try {
      transport = createTransport();
    } catch (IllegalArgumentException e) {
      updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_ERROR, e.getMessage());
      return;
    }

    WMBusReceiver receiver = new WMBusReceiver(transport, keyStore, this);
    try {
      receiver.open();
    } catch (IOException e) {
      logger.warn("Could not open receiver {}", transport, e);
      failed(receiver, e);
      return;
    }
    this.transport = transport;
    this.receiver = receiver;
    updateStatus(ThingStatus.ONLINE);
    dispatcher.complete(messageDispatcher);

    Thread thread = new Thread(() -> {
      try {
        receiver.run();
      } catch (IOException e) {
        logger.warn("Error while receiving data from {}", transport, e);
        failed(receiver, e);
      }
    }, "wmbus-receiver-" + getThing().getUID().getId());
    thread.setDaemon(true);
    thread.start();
  }

  private void failed(WMBusReceiver receiver, IOException error) {
    close(receiver);
    if (disposed) {
      return;
    }
    updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.COMMUNICATION_ERROR, "Error in receiver: " + error.getMessage());
    scheduler.schedule(this::connect, RECONNECT_DELAY, TimeUnit.SECONDS);
  }

  /**
   * Creates transport for bridge configuration.
   *
   * @throws IllegalArgumentException when configuration is not valid.
   */
  protected abstract WMBusTransport createTransport();

  @Override
  public void dispose() {
    disposed = true;
    close(receiver);
    receiver = null;
    transport = null;
  }

  private void close(WMBusReceiver receiver) {
    if (receiver == null) {
      return;
    }
    try {
      receiver.close();
    } catch (IOException e) {
      logger.debug("Failed to close receiver", e);
    }
  }

  @Override
  public void onTelegram(MBusTelegram telegram) {
    messageDispatcher.dispatch(telegram);
  }

  @Override
  public void onRejected(MBusResult result, MBusAddress sender) {
    messageDispatcher.reject(result, sender);
  }

  @Override
  public double getSignalStrength(MBusTelegram telegram) {
    WMBusTransport transport = this.transport;
    return transport == null ? Double.NaN : transport.getSignalStrength(telegram.getTrailer());
  }

  @Override
  public Collection<Class<? extends ThingHandlerService>> getServices() {
    return getBridgeConfig().filter(cfg -> cfg.discoverDevices)
      .map(cfg -> Collections.<Class<? extends ThingHandlerService>>singleton(WMBusDiscoveryService.class))
      .orElse(Collections.emptySet());
  }

  @Override
  public void handleCommand(ChannelUID channelUID, Command command) {
  }

  @Override
  public CompletableFuture<WMBusMessageDispatcher> getDispatcher() {
    return dispatcher;
  }

  @Override
  public MBusKeyStore getKeyStore() {
    return keyStore;
  }

  @Override
  public CompletableFuture<DiscoveryCoordinator> getDiscoveryCoordinator() {
    return dispatcher.thenApply(connection -> this.discoveryCoordinator);
  }

}
