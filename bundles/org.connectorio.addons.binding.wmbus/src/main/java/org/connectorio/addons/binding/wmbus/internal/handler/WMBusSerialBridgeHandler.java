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

import org.connectorio.addons.binding.wmbus.internal.config.SerialBridgeConfig;
import org.connectorio.addons.binding.wmbus.internal.discovery.DiscoveryCoordinator;
import org.connectorio.addons.io.transport.mbus.OpenHABSerialTransport;
import org.connectorio.addons.io.transport.mbus.SerialSettingsMapper;
import org.connectorio.pdk.mbus.wireless.WMBusTransport;
import org.openhab.core.io.transport.serial.SerialPortManager;
import org.openhab.core.thing.Bridge;

public class WMBusSerialBridgeHandler extends WMBusBridgeBaseHandler<SerialBridgeConfig> {

  private final SerialPortManager serialPortManager;

  public WMBusSerialBridgeHandler(Bridge bridge, SerialPortManager serialPortManager, DiscoveryCoordinator discoveryCoordinator) {
    super(bridge, discoveryCoordinator);
    this.serialPortManager = serialPortManager;
  }

  @Override
  protected WMBusTransport createTransport() {
    SerialBridgeConfig config = getConfigAs(SerialBridgeConfig.class);
    if (config.serialPort == null || config.serialPort.trim().isEmpty()) {
      throw new IllegalArgumentException("Serial port must be set");
    }
    OpenHABSerialTransport port = new OpenHABSerialTransport(serialPortManager, config.serialPort.trim());
    return transportFactory.create(config, port, defaults -> SerialSettingsMapper.map(config, defaults));
  }

}
