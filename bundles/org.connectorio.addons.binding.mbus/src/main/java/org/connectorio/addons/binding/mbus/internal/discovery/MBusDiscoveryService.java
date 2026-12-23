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
package org.connectorio.addons.binding.mbus.internal.discovery;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.connectorio.addons.binding.mbus.MBusBindingConstants;
import org.connectorio.addons.binding.mbus.config.BridgeConfig;
import org.connectorio.addons.binding.mbus.config.DiscoveryMethod;
import org.connectorio.addons.binding.mbus.internal.handler.MBusBridgeHandler;
import org.connectorio.pdk.mbus.MBusAddress;
import org.connectorio.pdk.mbus.MBusHandler;
import org.connectorio.pdk.mbus.MBusResult;
import org.connectorio.pdk.mbus.decoder.MBusTelegram;
import org.connectorio.pdk.mbus.wired.MBusMaster;
import org.openhab.core.config.discovery.AbstractDiscoveryService;
import org.openhab.core.config.discovery.DiscoveryResult;
import org.openhab.core.config.discovery.DiscoveryResultBuilder;
import org.openhab.core.thing.binding.ThingHandler;
import org.openhab.core.thing.binding.ThingHandlerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MBusDiscoveryService extends AbstractDiscoveryService implements ThingHandlerService {

  private static final int SCAN_TIMEOUT = 600;
  private final Logger logger = LoggerFactory.getLogger(MBusDiscoveryService.class);
  private MBusBridgeHandler<BridgeConfig> handler;
  private long timeToLive;
  private DiscoveryMethod discoveryMethod;

  public MBusDiscoveryService() {
    super(Set.of(MBusBindingConstants.DEVICE_THING_TYPE), SCAN_TIMEOUT, true);
  }

  @Override
  public void setThingHandler(ThingHandler handler) {
    this.handler = (MBusBridgeHandler<BridgeConfig>) handler;

    this.timeToLive = this.handler.getBridgeConfig()
      .map(cfg -> cfg.discoveryTimeToLive)
      .filter(val -> val > 0)
      .map(TimeUnit.MINUTES::toSeconds)
      .orElse(DiscoveryResult.TTL_UNLIMITED);
    this.discoveryMethod = this.handler.getBridgeConfig()
      .map(cfg -> cfg.discoveryMethod)
      .orElse(DiscoveryMethod.PRIMARY);
  }

  @Override
  public boolean isBackgroundDiscoveryEnabled() {
    return true;
  }

  @Override
  protected void startScan() {
    handler.getConnection().thenAcceptAsync(master -> {
      try {
        if (discoveryMethod == DiscoveryMethod.SECONDARY) {
          master.search(telegram -> discover(0, telegram));
        } else {
          scanPrimary(master);
        }
      } catch (IOException e) {
        logger.warn("Scan of M-Bus failed", e);
      }
    }, scheduler);
  }

  private void scanPrimary(MBusMaster master) throws IOException {
    for (int address = 1; address <= 250; address++) {
      int primaryAddress = address;
      MBusResult result = master.read(primaryAddress, new MBusHandler() {
        boolean first = true;

        @Override
        public void onTelegram(MBusTelegram telegram) {
          if (first) {
            first = false;
            discover(primaryAddress, telegram);
          }
        }
      });
      logger.trace("Scan of primary address {} completed with {}", primaryAddress, result);
    }
  }

  @Override
  public ThingHandler getThingHandler() {
    return handler;
  }

  @Override
  public void activate() {
    super.activate(Collections.emptyMap());
  }

  @Override
  public void deactivate() {
    super.deactivate();
  }

  private void discover(int primaryAddress, MBusTelegram telegram) {
    DiscoveryCoordinator coordinator = handler.getDiscoveryCoordinator().toCompletableFuture().getNow(null);
    if (coordinator == null) {
      return;
    }

    DiscoveryResult result = coordinator.discover(handler.getThing().getUID(), timeToLive, telegram);
    if (result == null) {
      MBusAddress address = telegram.getAddress();
      logger.debug("Could not discover device {} at primary address {}", address, primaryAddress);
      return;
    }

    if (primaryAddress > 0) {
      // append primary address information if defined
      Map<String, Object> properties = new HashMap<>(result.getProperties());
      properties.put("address", primaryAddress);
      result = DiscoveryResultBuilder.create(result.getThingUID())
        .withTTL(result.getTimeToLive())
        .withThingType(result.getThingTypeUID())
        .withRepresentationProperty(result.getRepresentationProperty())
        .withProperties(properties)
        .withBridge(result.getBridgeUID())
        .withLabel(result.getLabel())
        .build();
    }
    thingDiscovered(result);
  }

}
